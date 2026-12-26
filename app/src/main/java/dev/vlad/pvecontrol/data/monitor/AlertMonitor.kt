package dev.vlad.pvecontrol.data.monitor

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.vlad.pvecontrol.MainActivity
import dev.vlad.pvecontrol.R
import dev.vlad.pvecontrol.data.ProfileStore
import dev.vlad.pvecontrol.data.SettingsStore
import dev.vlad.pvecontrol.data.ShutdownStore
import dev.vlad.pvecontrol.data.shutdown.ShutdownScheduler
import dev.vlad.pvecontrol.data.model.ClusterResource
import dev.vlad.pvecontrol.data.model.PveNode
import dev.vlad.pvecontrol.data.model.ServerProfile
import dev.vlad.pvecontrol.data.net.ClientConfig
import dev.vlad.pvecontrol.data.net.ProxmoxApi
import dev.vlad.pvecontrol.data.net.ProxmoxClient
import dev.vlad.pvecontrol.ui.formatBytes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.roundToInt

private const val CHANNEL_ID = "pve_alerts"
private const val PREFS = "pve_monitor_state"
private const val DISK_ALERT_PERCENT = 90
private const val DISK_RESET_PERCENT = 85

object AlertMonitorScheduler {

    const val INTERVAL_MS = 15 * 60 * 1000L

    fun schedule(context: Context) {
        val settings = SettingsStore(context).settings.value
        if (!settings.notificationsEnabled) {
            cancel(context)
            return
        }
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = System.currentTimeMillis() + INTERVAL_MS
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent(context))
        }
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(context))
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            1001,
            Intent(context, MonitorReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}

class MonitorReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                AlertMonitor.check(context.applicationContext)
            } catch (_: Throwable) {
                // Silently ignore transient network errors during monitoring.
            } finally {
                AlertMonitorScheduler.schedule(context.applicationContext)
                pending.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val appContext = context.applicationContext
        AlertMonitorScheduler.schedule(appContext)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching {
                    ShutdownScheduler.restore(appContext, ShutdownStore(appContext))
                }
            } finally {
                pending.finish()
            }
        }
    }
}

object AlertMonitor {

    private const val CHANNEL_NAME = "Оповещения о состоянии сервера"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Падение узла или гостя, заполнение диска"
                }
            )
        }
    }

    /** Performs a single check of the most recently used server. Returns a UI summary. */
    suspend fun check(context: Context): String {
        val settings = SettingsStore(context).settings.value
        if (!settings.notificationsEnabled) return "Уведомления выключены"

        val profiles = ProfileStore(context).profiles.first()
        val profile = profiles.maxByOrNull { it.lastUsed } ?: return "Нет сохранённого сервера"

        val config = clientConfigOf(profile) ?: return "В профиле не сохранены данные входа"
        val client = ProxmoxClient(config)
        try {
            client.login()
            val api = ProxmoxApi(client)
            val nodes = api.nodes()
            val resources = runCatching { api.clusterResources() }.getOrNull()
            val storages = mutableListOf<StorageUsage>()
            nodes.filter { it.online }.forEach { node ->
                runCatching { api.storages(node.node) }.getOrDefault(emptyList()).forEach { s ->
                    if (s.active && s.total > 0) {
                        storages.add(StorageUsage(node.node, s.storage, s.used, s.total))
                    }
                }
            }
            evaluate(context, profile.id, nodes, resources, storages)
            val online = nodes.count { it.online }
            return "Проверено: узлов онлайн $online из ${nodes.size}"
        } finally {
            client.close()
        }
    }

    private fun clientConfigOf(profile: ServerProfile): ClientConfig? {
        val password = profile.password()
        val tokenSecret = profile.tokenSecret()
        if (profile.authType == dev.vlad.pvecontrol.data.model.AuthType.PASSWORD &&
            password.isNullOrEmpty()
        ) return null
        if (profile.authType == dev.vlad.pvecontrol.data.model.AuthType.TOKEN &&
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

    private data class StorageUsage(
        val node: String,
        val storage: String,
        val used: Long,
        val total: Long
    )

    private fun evaluate(
        context: Context,
        profileId: String,
        nodes: List<PveNode>,
        resources: List<ClusterResource>?,
        storages: List<StorageUsage>
    ) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "state_$profileId"
        val previous = prefs.getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }

        val newNodes = JSONObject()
        nodes.forEach { newNodes.put(it.node, it.status) }

        val newGuests = JSONObject()
        val guestNames = mutableMapOf<String, String>()
        val guestTypes = mutableMapOf<String, String>()
        if (resources != null) {
            resources.filter { it.type == "qemu" || it.type == "lxc" }.forEach { r ->
                val vmid = r.vmid ?: return@forEach
                val guestKey = "${r.node}/${r.type}/$vmid"
                newGuests.put(guestKey, r.status ?: "unknown")
                guestNames[guestKey] = r.name ?: "$vmid"
                guestTypes[guestKey] = r.type
            }
        }

        val newDisks = JSONObject()
        val disks = buildList {
            nodes.forEach { n ->
                if (n.online && n.maxDisk > 0) {
                    add(DiskInfo("node:${n.node}", "Диск узла ${n.node}", n.disk, n.maxDisk))
                }
            }
            storages.forEach { s ->
                add(
                    DiskInfo(
                        "storage:${s.node}:${s.storage}",
                        "Хранилище ${s.storage} (${s.node})",
                        s.used,
                        s.total
                    )
                )
            }
        }

        // On the very first run, only remember the state without sending notifications.
        val firstRun = previous == null
        val prevNodes = previous?.optJSONObject("nodes") ?: JSONObject()
        val prevGuests = previous?.optJSONObject("guests") ?: JSONObject()
        val prevDisks = previous?.optJSONObject("disks") ?: JSONObject()

        nodes.forEach { node ->
            val wasOnline = prevNodes.optString(node.node) == "online"
            if (!firstRun && wasOnline && !node.online) {
                notify(
                    context,
                    tag = "node:${node.node}",
                    title = "Узел ${node.node} недоступен",
                    text = "Сервер Proxmox перестал отвечать. Проверьте питание и сеть."
                )
            }
        }

        if (!firstRun && resources != null) {
            val onlineNodeSet = nodes.filter { it.online }.map { it.node }.toSet()
            val newGuestKeys = buildSet {
                val it = newGuests.keys()
                while (it.hasNext()) add(it.next())
            }
            newGuestKeys.forEach { guestKey ->
                val parts = guestKey.split("/")
                val node = parts.getOrNull(0)
                if (node !in onlineNodeSet) return@forEach
                val wasRunning = prevGuests.optString(guestKey) == "running"
                val status = newGuests.optString(guestKey)
                if (wasRunning && status != "running") {
                    val type = guestTypes[guestKey]
                    val kind = if (type == "qemu") "ВМ" else "Контейнер"
                    val name = guestNames[guestKey] ?: guestKey
                    notify(
                        context,
                        tag = "guest:$guestKey",
                        title = "$kind $name остановлен",
                        text = "Гость больше не работает на узле $node (статус: $status)."
                    )
                }
            }
        }

        disks.forEach { disk ->
            val prevAlert = prevDisks.optBoolean(disk.key, false)
            val percent = if (disk.total > 0) (disk.used * 100.0 / disk.total) else 0.0
            val high = percent >= DISK_ALERT_PERCENT
            val low = percent < DISK_RESET_PERCENT
            val stillAlert = when {
                high -> {
                    if (!firstRun && !prevAlert) {
                        notify(
                            context,
                            tag = "disk:${disk.key}",
                            title = "Диск заполнен: ${disk.title}",
                            text = "Занято ${percent.roundToInt()}% — " +
                                "${formatBytes(disk.used)} из ${formatBytes(disk.total)}."
                        )
                    }
                    true
                }
                low -> false
                else -> prevAlert
            }
            newDisks.put(disk.key, stillAlert)
        }

        saveState(prefs, key, newNodes, newGuests, newDisks)
    }

    private data class DiskInfo(
        val key: String,
        val title: String,
        val used: Long,
        val total: Long
    )

    private fun saveState(
        prefs: android.content.SharedPreferences,
        key: String,
        nodes: JSONObject,
        guests: JSONObject,
        disks: JSONObject
    ) {
        val state = JSONObject().apply {
            put("nodes", nodes)
            put("guests", guests)
            put("disks", disks)
        }
        prefs.edit().putString(key, state.toString()).apply()
    }

    private fun notify(context: Context, tag: String, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)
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
        NotificationManagerCompat.from(context).notify(tag, 1001, notification)
    }
}
