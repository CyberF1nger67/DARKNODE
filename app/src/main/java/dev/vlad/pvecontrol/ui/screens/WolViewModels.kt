package dev.vlad.pvecontrol.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vlad.pvecontrol.data.ProfileStore
import dev.vlad.pvecontrol.data.WolStore
import dev.vlad.pvecontrol.data.model.ServerProfile
import dev.vlad.pvecontrol.data.model.WolTarget
import dev.vlad.pvecontrol.data.net.WakeOnLan
import dev.vlad.pvecontrol.data.net.readableMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class WolUiState(
    val targets: List<WolTarget> = emptyList(),
    val profiles: List<ServerProfile> = emptyList(),
    val sendingId: String? = null
)

class WolViewModel(
    private val store: WolStore,
    profileStore: ProfileStore
) : ViewModel() {

    private val _state = MutableStateFlow(WolUiState())
    val state: StateFlow<WolUiState> = _state

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events

    init {
        viewModelScope.launch {
            store.targets.collect { targets ->
                _state.update { it.copy(targets = targets) }
            }
        }
        viewModelScope.launch {
            profileStore.profiles.collect { profiles ->
                _state.update { it.copy(profiles = profiles) }
            }
        }
    }

    fun add(name: String, mac: String, broadcast: String, port: Int) {
        val normalized = WakeOnLan.normalizeMac(mac) ?: return
        val target = WolTarget(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { normalized },
            mac = normalized,
            broadcast = broadcast.trim().ifBlank { "255.255.255.255" },
            port = port
        )
        viewModelScope.launch {
            store.upsert(target)
            _events.emit("Сохранено: ${target.name}")
        }
    }

    fun delete(target: WolTarget) {
        viewModelScope.launch {
            store.delete(target.id)
            _events.emit("Удалено: ${target.name}")
        }
    }

    fun wake(target: WolTarget) {
        if (_state.value.sendingId != null) return
        _state.update { it.copy(sendingId = target.id) }
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    WakeOnLan.send(target.broadcast, target.port, target.mac)
                }
            }
            _state.update { it.copy(sendingId = null) }
            result.fold(
                onSuccess = { count ->
                    _events.emit("Magic-пакет отправлен: ${target.endpoint} (пакетов: $count)")
                },
                onFailure = { error ->
                    _events.emit(error.readableMessage("Не удалось отправить magic-пакет"))
                }
            )
        }
    }
}
