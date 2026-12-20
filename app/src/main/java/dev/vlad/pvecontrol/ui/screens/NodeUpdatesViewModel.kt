package dev.vlad.pvecontrol.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.model.AptUpdate
import dev.vlad.pvecontrol.data.net.readableMessage
import dev.vlad.pvecontrol.data.upgrade.NodeUpgradeState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NodeUpdatesUiState(
    val loading: Boolean = true,
    val checking: Boolean = false,
    val error: String? = null,
    val pveVersion: String? = null,
    val kernelVersion: String? = null,
    val updates: List<AptUpdate> = emptyList(),
    val checkedAt: Long? = null,
    val upgrade: NodeUpgradeState = NodeUpgradeState()
) {
    val count: Int get() = updates.size
}

/** State of the Proxmox node package updates screen. */
class NodeUpdatesViewModel(
    private val session: SessionManager,
    private val node: String
) : ViewModel() {

    private val _state = MutableStateFlow(NodeUpdatesUiState())
    val state: StateFlow<NodeUpdatesUiState> = _state

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events

    private val upgrades = session.upgrades

    init {
        observeUpgrade()
        load(initial = true)
    }

    /** Reloads the package cache without contacting repositories. */
    fun refresh() = load(initial = false)

    /** Starts an automatic node upgrade without opening a console. */
    fun startUpgrade() {
        if (_state.value.checking || _state.value.upgrade.running) return
        val started = try {
            session.upgrades.start(node)
        } catch (e: Exception) {
            viewModelScope.launch {
                _events.emit(e.readableMessage("Не удалось запустить обновление"))
            }
            return
        }
        if (!started) {
            viewModelScope.launch { _events.emit("Обновление уже выполняется") }
        }
    }

    private fun observeUpgrade() {
        viewModelScope.launch {
            upgrades.state.collect { upgrade ->
                val previous = _state.value.upgrade
                val relevant = if (upgrade.node == null || upgrade.node == node) {
                    upgrade
                } else {
                    NodeUpgradeState()
                }
                _state.update { it.copy(upgrade = relevant) }
                if (previous.running && !upgrade.running && upgrade.node == node) {
                    if (upgrade.success == true) {
                        load(initial = false)
                        _events.emit(upgrade.message ?: "Система обновлена")
                    } else {
                        _events.emit(upgrade.message ?: "Не удалось обновить систему")
                    }
                }
            }
        }
    }

    /** Runs apt-get update and then reloads the package list. */
    fun checkUpdates() {
        if (_state.value.checking || _state.value.upgrade.running) return
        viewModelScope.launch {
            _state.update { it.copy(checking = true, error = null) }
            try {
                val upid = session.api.aptRefresh(node)
                if (!upid.isNullOrBlank()) {
                    session.api.awaitTask(node, upid)
                }
                val info = session.api.nodeStatusInfo(node)
                val updates = session.api.aptUpdates(node)
                _state.update {
                    it.copy(
                        checking = false,
                        error = null,
                        pveVersion = info.pveVersion,
                        kernelVersion = info.kernelVersion,
                        updates = updates,
                        checkedAt = System.currentTimeMillis()
                    )
                }
                _events.emit(
                    if (updates.isEmpty()) {
                        "Обновлений нет — система актуальна"
                    } else {
                        "Найдено обновлений: ${updates.size}"
                    }
                )
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        checking = false,
                        error = e.readableMessage("Не удалось проверить обновления")
                    )
                }
            }
        }
    }

    private fun load(initial: Boolean) {
        if (_state.value.checking) return
        viewModelScope.launch {
            _state.update {
                it.copy(
                    loading = initial && it.pveVersion == null && it.updates.isEmpty(),
                    error = null
                )
            }
            try {
                val info = session.api.nodeStatusInfo(node)
                val updates = session.api.aptUpdates(node)
                _state.update {
                    it.copy(
                        loading = false,
                        error = null,
                        pveVersion = info.pveVersion,
                        kernelVersion = info.kernelVersion,
                        updates = updates
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        error = e.readableMessage("Ошибка загрузки обновлений")
                    )
                }
            }
        }
    }
}
