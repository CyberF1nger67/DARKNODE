package dev.vlad.pvecontrol.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.ksm.KsmRepository
import dev.vlad.pvecontrol.data.model.KsmConfig
import dev.vlad.pvecontrol.data.model.KsmData
import dev.vlad.pvecontrol.data.net.readableMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class KsmUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val saving: Boolean = false,
    val busyAction: String? = null,
    val error: String? = null,
    val data: KsmData? = null,
    val canShell: Boolean = false
)

/** State of the KSM tab on the node screen. */
class KsmViewModel(
    private val session: SessionManager,
    val nodeName: String
) : ViewModel() {

    private val _state = MutableStateFlow(KsmUiState(canShell = canUseShell()))
    val state: StateFlow<KsmUiState> = _state

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events

    private val repo = KsmRepository(session.api)
    private var loadJob: Job? = null
    private val mutex = Mutex()

    private fun canUseShell(): Boolean =
        session.ticket != null && session.profile?.fullUser == "root@pam"

    fun refresh() = load(showProgress = true)

    fun poll() {
        if (_state.value.saving || _state.value.busyAction != null) return
        load(showProgress = false)
    }

    private fun load(showProgress: Boolean) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            val canShell = canUseShell()
            if (!canShell) {
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        canShell = false,
                        error = null
                    )
                }
                return@launch
            }
            _state.update {
                it.copy(
                    loading = showProgress && it.data == null,
                    refreshing = showProgress && it.data != null,
                    canShell = true,
                    error = if (showProgress) null else it.error
                )
            }
            try {
                val data = mutex.withLock { repo.load(nodeName) }
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        error = null,
                        data = data
                    )
                }
            } catch (e: Exception) {
                val message = e.readableMessage("Не удалось загрузить настройки KSM")
                _state.update {
                    if (showProgress) {
                        it.copy(loading = false, refreshing = false, error = message)
                    } else {
                        it.copy(loading = false, refreshing = false)
                    }
                }
            }
        }
    }

    fun saveConfig(config: KsmConfig) {
        val current = _state.value
        val data = current.data ?: return
        if (current.saving || current.busyAction != null) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            try {
                mutex.withLock { repo.saveConfig(nodeName, data, config) }
                delay(300)
                val updated = mutex.withLock { repo.load(nodeName) }
                _state.update { it.copy(saving = false, error = null, data = updated) }
                _events.emit("Настройки KSM сохранены, служба перезапущена")
            } catch (e: Exception) {
                _state.update { it.copy(saving = false) }
                _events.emit(e.readableMessage("Не удалось сохранить настройки KSM"))
            }
        }
    }

    fun serviceAction(action: String, title: String) {
        val current = _state.value
        if (current.busyAction != null || current.saving) return
        viewModelScope.launch {
            _state.update { it.copy(busyAction = action) }
            try {
                val upid = session.api.nodeServiceAction(nodeName, "ksmtuned", action)
                if (!upid.isNullOrBlank()) {
                    session.api.awaitTask(nodeName, upid, timeoutMs = 20_000L)
                }
                delay(800)
                val updated = mutex.withLock { repo.load(nodeName) }
                _state.update { it.copy(busyAction = null, error = null, data = updated) }
                _events.emit("$title: готово")
            } catch (e: Exception) {
                _state.update { it.copy(busyAction = null) }
                _events.emit(
                    e.readableMessage("Не удалось выполнить действие со службой KSM")
                )
            }
        }
    }
}
