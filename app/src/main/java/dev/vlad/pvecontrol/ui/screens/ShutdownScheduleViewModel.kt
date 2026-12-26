package dev.vlad.pvecontrol.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.ShutdownStore
import dev.vlad.pvecontrol.data.model.ScheduledShutdown
import dev.vlad.pvecontrol.data.net.readableMessage
import dev.vlad.pvecontrol.data.shutdown.ServerShutdownTimer
import dev.vlad.pvecontrol.data.shutdown.ShutdownScheduler
import dev.vlad.pvecontrol.ui.formatDate
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class ShutdownScheduleUiState(
    val schedules: List<ScheduledShutdown> = emptyList(),
    val busyNodes: Set<String> = emptySet()
)

/** Returns the nearest future shutdown scheduled for a node of the active server. */
fun ShutdownScheduleUiState.activeFor(
    profileId: String?,
    node: String,
    now: Long = System.currentTimeMillis()
): ScheduledShutdown? {
    if (profileId == null) return null
    return schedules
        .filter { it.profileId == profileId && it.node == node && it.fireAt > now }
        .minByOrNull { it.fireAt }
}

/**
 * Creates, cancels and refreshes the shutdown timer stored on the Proxmox
 * server. The local store only caches the server state for the UI.
 */
class ShutdownScheduleViewModel(
    application: Application,
    private val session: SessionManager,
    private val store: ShutdownStore
) : AndroidViewModel(application) {

    private val busyNodes = MutableStateFlow<Set<String>>(emptySet())

    val state: StateFlow<ShutdownScheduleUiState> = combine(
        store.schedules,
        busyNodes
    ) { schedules, busy ->
        ShutdownScheduleUiState(schedules = schedules, busyNodes = busy)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ShutdownScheduleUiState()
    )

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events

    fun schedule(node: String, triggerAt: Long) {
        val profile = session.profile
        if (profile == null) {
            viewModelScope.launch { _events.emit("Нет активного подключения к серверу") }
            return
        }
        if (node in busyNodes.value) return
        if (triggerAt <= System.currentTimeMillis() + 1_000L) {
            viewModelScope.launch { _events.emit("Выберите время в будущем") }
            return
        }
        viewModelScope.launch {
            busyNodes.update { it + node }
            try {
                val epoch = ShutdownScheduler.schedule(profile, node, triggerAt)
                val existing = store.schedules.first()
                    .firstOrNull { it.profileId == profile.id && it.node == node }
                store.upsert(
                    ScheduledShutdown(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        profileId = profile.id,
                        node = node,
                        plannedAt = epoch,
                        fireAt = epoch
                    )
                )
                _events.emit(
                    "Таймер выключения установлен на сервере: ${formatDate(epoch)}"
                )
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось установить таймер на сервере"))
            } finally {
                busyNodes.update { it - node }
            }
        }
    }

    fun cancel(schedule: ScheduledShutdown) {
        val profile = session.profile
        if (profile == null) {
            viewModelScope.launch { _events.emit("Нет активного подключения к серверу") }
            return
        }
        if (schedule.node in busyNodes.value) return
        viewModelScope.launch {
            busyNodes.update { it + schedule.node }
            try {
                ShutdownScheduler.cancel(profile, schedule.node)
                store.removeFor(profile.id, schedule.node)
                _events.emit("Таймер выключения на сервере удалён")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось удалить таймер на сервере"))
            } finally {
                busyNodes.update { it - schedule.node }
            }
        }
    }

    /** Synchronizes the dialog with the timer actually present on the server. */
    fun refresh(node: String) {
        val profile = session.profile ?: return
        if (node in busyNodes.value) return
        viewModelScope.launch {
            busyNodes.update { it + node }
            try {
                val existing = store.schedules.first()
                    .firstOrNull { it.profileId == profile.id && it.node == node }
                when (val serverTimer = ShutdownScheduler.query(profile, node)) {
                    is ServerShutdownTimer.Active -> {
                        if (serverTimer.epoch > System.currentTimeMillis() + 1_000L) {
                            if (existing?.fireAt != serverTimer.epoch) {
                                store.upsert(
                                    ScheduledShutdown(
                                        id = existing?.id ?: UUID.randomUUID().toString(),
                                        profileId = profile.id,
                                        node = node,
                                        plannedAt = serverTimer.epoch,
                                        fireAt = serverTimer.epoch
                                    )
                                )
                            }
                        } else {
                            runCatching { ShutdownScheduler.cancel(profile, node) }
                            store.removeFor(profile.id, node)
                        }
                    }
                    is ServerShutdownTimer.Stale -> {
                        // The timer has already fired or stopped; clean up stale units.
                        runCatching { ShutdownScheduler.cancel(profile, node) }
                        store.removeFor(profile.id, node)
                    }
                    ServerShutdownTimer.None -> {
                        store.removeFor(profile.id, node)
                    }
                }
            } catch (_: Exception) {
                // Keep the cached state when the server is temporarily unreachable.
            } finally {
                busyNodes.update { it - node }
            }
        }
    }
}
