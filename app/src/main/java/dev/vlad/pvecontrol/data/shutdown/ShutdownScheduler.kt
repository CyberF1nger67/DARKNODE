package dev.vlad.pvecontrol.data.shutdown

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.vlad.pvecontrol.MainActivity
import dev.vlad.pvecontrol.R
import dev.vlad.pvecontrol.data.ProfileStore
import dev.vlad.pvecontrol.data.ShutdownStore
import dev.vlad.pvecontrol.data.model.AuthType
import dev.vlad.pvecontrol.data.model.ScheduledShutdown
import dev.vlad.pvecontrol.data.model.ServerProfile
import dev.vlad.pvecontrol.data.net.ClientConfig
import dev.vlad.pvecontrol.data.net.ProxmoxApi
import dev.vlad.pvecontrol.data.net.ProxmoxClient
import dev.vlad.pvecontrol.data.net.readableMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * Schedules node shutdowns with Android's AlarmManager and executes them
 * from a broadcast receiver. Everything happens on the phone; no helper
 * utilities or files are installed on the Proxmox server.
 */
object ShutdownScheduler {

    const val ACTION_SHUTDOWN = "dev.vlad.pvecontrol.action.SCHEDULED_SHUTDOWN"
    private const val EXTRA_SCHEDULE_ID = "schedule_id"
    private const val CHANNEL_ID = "pve_shutdown"
    private const val CHANNEL_NAME = "Плановое выключение сервера"
    private const val MAX_ATTEMPTS = 3
    private const val RETRY_DELAY_MS = 60_000L
    private const val API_CALL_TIMEOUT_SEC = 8L
    private const val DUE_GRACE_MS = 15 * 60 * 1000L

    private val restoreMutex = Mutex()
    private val executionMutex = Mutex()

    fun exactAlarmAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    fun exactAlarmSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.parse("package:${context.packageName}")
        )
    }

    /** Saves a new schedule (replacing the previous one for this node) and sets an alarm. */
    suspend fun schedule(
        context: Context,
        store: ShutdownStore,
        profileId: String,
        node: String,
        triggerAt: Long
    ): ScheduledShutdown {
        require(triggerAt > System.currentTimeMillis()) { "Время выключения уже прошло" }
        val appContext = context.applicationContext
        val schedule = ScheduledShutdown(
            id = UUID.randomUUID().toString(),
            profileId = profileId,
            node = node,
            plannedAt = triggerAt,
            fireAt = triggerAt
        )
        val replaced = store.upsert(schedule)
        if (replaced != null) cancelAlarm(appContext, replaced)
        scheduleAlarm(appContext, schedule)
        return schedule
    }

    suspend fun cancel(context: Context, store: ShutdownStore, scheduleId: String) {
        val appContext = context.applicationContext
        val removed = store.remove(scheduleId)
        if (removed != null) cancelAlarm(appContext, removed)
    }

    /**
     * Restores alarms after a reboot, app update or process start. Schedules
     * that became due recently (for example, an imprecise alarm delivered while
     * the process was starting) are executed; older missed ones are dropped
     * with a notification.
     */
    suspend fun restore(context: Context, store: ShutdownStore) {
        val appContext = context.applicationContext
        val due = restoreMutex.withLock {
            val now = System.currentTimeMillis()
            val dueNow = mutableListOf<ScheduledShutdown>()
            store.schedules.first().forEach { schedule ->
                if (schedule.fireAt > now) {
                    scheduleAlarm(appContext, schedule)
                } else if (now - schedule.fireAt <= DUE_GRACE_MS) {
                    dueNow += schedule
                } else if (store.remove(schedule.id) != null) {
                    notifyResult(
                        appContext,
                        schedule.id,
                        "Выключение пропущено",
                        "Время выключения узла ${schedule.node} прошло, пока телефон был выключен."
                    )
                }
            }
            dueNow
        }
        due.forEach { onAlarm(appContext, it.id) }
    }

    /**
     * Fires the scheduled shutdown through the regular Proxmox VE API.
     * Serialized and re-reads the store so a simultaneous delivery or restore
     * never sends the same command twice.
     */
    suspend fun onAlarm(context: Context, scheduleId: String) {
        val appContext = context.applicationContext
        val store = ShutdownStore(appContext)
        executionMutex.withLock {
            val schedule = store.schedules.first().firstOrNull { it.id == scheduleId }
                ?: return@withLock
            val now = System.currentTimeMillis()
            if (schedule.fireAt > now + 15_000L) {
                scheduleAlarm(appContext, schedule)
                return@withLock
            }

            val profiles = ProfileStore(appContext).profiles.first()
            val profile = profiles.firstOrNull { it.id == schedule.profileId }
            if (profile == null) {
                store.remove(schedule.id)
                notifyResult(
                    appContext,
                    schedule.id,
                    "Выключение не выполнено",
                    "Сохранённый сервер для узла ${schedule.node} не найден."
                )
                return@withLock
            }

            val config = clientConfigOf(profile)
            if (config == null) {
                store.remove(schedule.id)
                notifyResult(
                    appContext,
                    schedule.id,
                    "Выключение не выполнено",
                    "В профиле сервера не сохранены данные входа."
                )
                return@withLock
            }

            val client = ProxmoxClient(config, callTimeoutSeconds = API_CALL_TIMEOUT_SEC)
            try {
                client.login()
                ProxmoxApi(client).nodeStatus(schedule.node, "shutdown")
                store.remove(schedule.id)
                notifyResult(
                    appContext,
                    schedule.id,
                    "Сервер ${schedule.node} выключается",
                    "Команда планового выключения отправлена."
                )
            } catch (e: Exception) {
                val attempts = schedule.attempts + 1
                if (attempts < MAX_ATTEMPTS) {
                    val retry = schedule.copy(
                        fireAt = System.currentTimeMillis() + RETRY_DELAY_MS,
                        attempts = attempts
                    )
                    store.upsert(retry)
                    scheduleAlarm(appContext, retry)
                } else {
                    store.remove(schedule.id)
                    notifyResult(
                        appContext,
                        schedule.id,
                        "Не удалось выключить ${schedule.node}",
                        e.readableMessage("Ошибка сети")
                    )
                }
            } finally {
                client.close()
            }
        }
    }

    private fun clientConfigOf(profile: ServerProfile): ClientConfig? {
        val password = profile.password()
        val tokenSecret = profile.tokenSecret()
        if (profile.authType == AuthType.PASSWORD && password.isNullOrEmpty()) return null
        if (profile.authType == AuthType.TOKEN &&
            (profile.tokenId.isNullOrBlank() || tokenSecret.isNullOrBlank())
        ) return null
        return ClientConfig(
            host = profile.host,
            port = profile.port,
            user = profile.username,
            realm = profile.realm,
            authType = profile.authType,
            password = password,
            tokenId = profile.tokenId,
            tokenSecret = tokenSecret,
            allowInsecure = profile.allowInsecure
        )
    }

    private fun scheduleAlarm(context: Context, schedule: ScheduledShutdown) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pendingIntent(context, schedule, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        if (exactAlarmAllowed(context)) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, schedule.fireAt, pi)
                return
            } catch (_: SecurityException) {
                // Exact alarms were revoked after scheduling; fall through to an inexact alarm.
            }
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, schedule.fireAt, pi)
    }

    private fun cancelAlarm(context: Context, schedule: ScheduledShutdown) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pendingIntent(context, schedule, PendingIntent.FLAG_NO_CREATE) ?: return
        am.cancel(pi)
        pi.cancel()
    }

    private fun pendingIntent(
        context: Context,
        schedule: ScheduledShutdown,
        extraFlags: Int
    ): PendingIntent? {
        val intent = Intent(context, ShutdownReceiver::class.java).apply {
            action = ACTION_SHUTDOWN
            putExtra(EXTRA_SCHEDULE_ID, schedule.id)
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or extraFlags
        return PendingIntent.getBroadcast(context, requestCode(schedule.id), intent, flags)
    }

    private fun requestCode(id: String): Int = id.hashCode() and 0x7fffffff

    private fun notifyResult(context: Context, scheduleId: String, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Результат планового выключения узла Proxmox"
                }
            )
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        NotificationManagerCompat.from(context).notify(scheduleId, 1002, notification)
    }
}

class ShutdownReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ShutdownScheduler.ACTION_SHUTDOWN) return
        val scheduleId = intent.getStringExtra("schedule_id") ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                ShutdownScheduler.onAlarm(context.applicationContext, scheduleId)
            } catch (_: Throwable) {
                // The schedule remains stored and can be retried on the next run.
            } finally {
                pending.finish()
            }
        }
    }
}
