package dev.vlad.pvecontrol.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.ShutdownStore
import dev.vlad.pvecontrol.data.model.ScheduledShutdown
import dev.vlad.pvecontrol.data.net.readableMessage
import dev.vlad.pvecontrol.data.shutdown.ShutdownScheduler
import dev.vlad.pvecontrol.ui.formatDate
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

/** Creates and cancels scheduled node shutdowns stored on the phone. */
class ShutdownScheduleViewModel(
    application: Application,
    private val session: SessionManager,
    private val store: ShutdownStore
) : AndroidViewModel(application) {

    private val appContext: Application
        get() = getApplication()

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
        val profileId = session.profile?.id
        if (profileId == null) {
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
                val schedule = ShutdownScheduler.schedule(
                    context = appContext,
                    store = store,
                    profileId = profileId,
                    node = node,
                    triggerAt = triggerAt
                )
                _events.emit(
                    "Выключение узла $node запланировано на ${formatDate(schedule.plannedAt)}"
                )
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось запланировать выключение"))
            } finally {
                busyNodes.update { it - node }
            }
        }
    }

    fun cancel(schedule: ScheduledShutdown) {
        if (schedule.node in busyNodes.value) return
        viewModelScope.launch {
            busyNodes.update { it + schedule.node }
            try {
                ShutdownScheduler.cancel(appContext, store, schedule.id)
                _events.emit("Плановое выключение отменено")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось отменить выключение"))
            } finally {
                busyNodes.update { it - schedule.node }
            }
        }
    }
}
