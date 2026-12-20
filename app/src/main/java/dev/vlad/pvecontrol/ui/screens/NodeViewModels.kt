package dev.vlad.pvecontrol.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.model.Guest
import dev.vlad.pvecontrol.data.model.GuestStatus
import dev.vlad.pvecontrol.data.model.PveNode
import dev.vlad.pvecontrol.data.model.PveTask
import dev.vlad.pvecontrol.data.model.Snapshot
import dev.vlad.pvecontrol.data.model.Storage
import dev.vlad.pvecontrol.data.net.ProxmoxApi
import dev.vlad.pvecontrol.data.net.readableMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class NodeUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val node: PveNode? = null,
    val qemu: List<Guest> = emptyList(),
    val lxc: List<Guest> = emptyList(),
    val tasks: List<PveTask> = emptyList(),
    val storages: List<Storage> = emptyList(),
    val powerBusy: Boolean = false
)

class NodeViewModel(
    private val session: SessionManager,
    private val nodeName: String
) : ViewModel() {

    private val _state = MutableStateFlow(NodeUiState())
    val state: StateFlow<NodeUiState> = _state

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events

    private var loadJob: Job? = null
    private val loadMutex = Mutex()

    init {
        load(initial = true)
    }

    /** Shuts down or reboots the node. */
    fun nodeCommand(action: NodePowerAction) {
        if (_state.value.powerBusy) return
        viewModelScope.launch {
            _state.update { it.copy(powerBusy = true) }
            try {
                session.api.nodeStatus(nodeName, action.command)
                if (action == NodePowerAction.Shutdown) {
                    delay(1_200)
                    _state.update { current ->
                        current.copy(
                            node = current.node?.copy(status = "offline", uptime = 0L)
                        )
                    }
                    _events.emit("Команда выключения узла $nodeName отправлена")
                } else {
                    _events.emit("Команда перезагрузки узла $nodeName отправлена")
                    delay(2_500)
                    load(initial = false)
                }
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось отправить команду узлу"))
            } finally {
                _state.update { it.copy(powerBusy = false) }
            }
        }
    }

    fun refresh() = load(initial = false)

    /** Silent state polling without loading indicators, used for auto-refresh. */
    fun poll() = load(initial = false, silent = true)

    private fun load(initial: Boolean, silent: Boolean = false) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            if (!silent) {
                _state.update {
                    it.copy(
                        loading = initial && it.node == null,
                        refreshing = !initial,
                        error = null
                    )
                }
            }
            loadMutex.withLock {
                try {
                    val api: ProxmoxApi = session.api
                    val (nodes, qemu, lxc, tasks, storages) = coroutineScope {
                        val nodes = async { api.nodes() }
                        val qemu = async { api.guests(nodeName, "qemu") }
                        val lxc = async { api.guests(nodeName, "lxc") }
                        val tasks = async {
                            runCatching { api.tasks(nodeName) }.getOrDefault(emptyList())
                        }
                        val storages = async {
                            runCatching { api.storages(nodeName) }.getOrDefault(emptyList())
                        }
                        listOf(
                            nodes.await(),
                            qemu.await(),
                            lxc.await(),
                            tasks.await(),
                            storages.await()
                        )
                    }
                    @Suppress("UNCHECKED_CAST")
                    _state.update {
                        it.copy(
                            loading = false,
                            refreshing = false,
                            error = null,
                            node = (nodes as List<PveNode>).firstOrNull { n -> n.node == nodeName },
                            qemu = qemu as List<Guest>,
                            lxc = lxc as List<Guest>,
                            tasks = tasks as List<PveTask>,
                            storages = storages as List<Storage>
                        )
                    }
                } catch (e: Exception) {
                    val message = e.readableMessage("Ошибка загрузки")
                    _state.update { current ->
                        if (silent) {
                            current.copy(
                                loading = false,
                                refreshing = false,
                                error = if (current.node == null) message else current.error
                            )
                        } else {
                            current.copy(
                                loading = false,
                                refreshing = false,
                                error = message
                            )
                        }
                    }
                }
            }
        }
    }
}

data class GuestUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val status: GuestStatus? = null,
    val config: Map<String, String> = emptyMap(),
    val snapshots: List<Snapshot> = emptyList(),
    val busyAction: String? = null,
    val snapshotBusy: Boolean = false
)

class GuestViewModel(
    private val session: SessionManager,
    val node: String,
    val type: String,
    val vmid: Int
) : ViewModel() {

    private val _state = MutableStateFlow(GuestUiState())
    val state: StateFlow<GuestUiState> = _state

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events

    private var loadJob: Job? = null
    private val loadMutex = Mutex()

    val consoleAvailable: Boolean get() = session.ticket != null

    init {
        load(initial = true)
    }

    fun refresh() = load(initial = false)

    /** Silent state polling for automatic screen refresh. */
    fun poll() {
        if (_state.value.busyAction != null) return
        load(initial = false, silent = true)
    }

    private fun load(initial: Boolean, silent: Boolean = false) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            if (!silent) {
                _state.update {
                    it.copy(
                        loading = initial && it.status == null,
                        refreshing = !initial,
                        error = null
                    )
                }
            }
            fetch(silent)
        }
    }

    /** Full load of state, configuration, and snapshots. */
    private suspend fun fetch(silent: Boolean): Boolean = loadMutex.withLock {
        try {
            val api: ProxmoxApi = session.api
            val (status, config, snapshots) = coroutineScope {
                val status = async { api.guestStatus(node, type, vmid) }
                val config = async {
                    runCatching { api.guestConfig(node, type, vmid) }.getOrDefault(emptyMap())
                }
                val snapshots = async {
                    runCatching { api.snapshots(node, type, vmid) }.getOrDefault(emptyList())
                }
                Triple(status.await(), config.await(), snapshots.await())
            }
            _state.update {
                it.copy(
                    loading = false,
                    refreshing = false,
                    error = null,
                    status = status,
                    config = config,
                    snapshots = snapshots
                )
            }
            true
        } catch (e: Exception) {
            _state.update {
                if (silent) {
                    it.copy(loading = false, refreshing = false)
                } else {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        error = e.readableMessage("Ошибка загрузки")
                    )
                }
            }
            false
        }
    }

    /** Lightweight status-only polling used while waiting for a power state change. */
    private suspend fun fetchStatusOnly(): Boolean = loadMutex.withLock {
        try {
            val status = session.api.guestStatus(node, type, vmid)
            _state.update {
                it.copy(
                    loading = false,
                    refreshing = false,
                    error = null,
                    status = status
                )
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun action(action: String, title: String) {
        if (_state.value.busyAction != null) return
        viewModelScope.launch {
            _state.update { it.copy(busyAction = action) }
            try {
                session.api.guestAction(node, type, vmid, action)
                val expectedRunning = when (action) {
                    "start" -> true
                    "shutdown", "stop" -> false
                    else -> null
                }
                var done = true
                if (expectedRunning != null) {
                    // Wait for an actual state change so the power buttons
                    // switch immediately without a manual screen refresh.
                    delay(1_200)
                    val deadline = System.currentTimeMillis() + 60_000L
                    done = false
                    while (System.currentTimeMillis() < deadline) {
                        fetchStatusOnly()
                        if (_state.value.status?.running == expectedRunning) {
                            done = true
                            break
                        }
                        delay(1_500)
                    }
                    fetch(silent = true)
                } else {
                    delay(2_000)
                    fetch(silent = true)
                }
                _state.update { it.copy(busyAction = null) }
                _events.emit(if (done) "$title: готово" else "$title: команда отправлена")
            } catch (e: Exception) {
                _state.update { it.copy(busyAction = null) }
                _events.emit(e.readableMessage("Не удалось выполнить действие"))
            }
        }
    }

    fun createSnapshot(name: String, description: String, withRam: Boolean) {
        if (_state.value.snapshotBusy) return
        viewModelScope.launch {
            _state.update { it.copy(snapshotBusy = true) }
            try {
                session.api.createSnapshot(node, type, vmid, name, description, withRam)
                delay(1_500)
                fetch(silent = true)
                _events.emit("Снимок «$name» создаётся")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось создать снимок"))
            } finally {
                _state.update { it.copy(snapshotBusy = false) }
            }
        }
    }

    fun rollbackSnapshot(name: String) {
        if (_state.value.snapshotBusy) return
        viewModelScope.launch {
            _state.update { it.copy(snapshotBusy = true) }
            try {
                session.api.rollbackSnapshot(node, type, vmid, name)
                delay(2_500)
                fetch(silent = true)
                _events.emit("Откат к снимку «$name» запущен")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось выполнить откат"))
            } finally {
                _state.update { it.copy(snapshotBusy = false) }
            }
        }
    }

    fun deleteSnapshot(name: String) {
        if (_state.value.snapshotBusy) return
        viewModelScope.launch {
            _state.update { it.copy(snapshotBusy = true) }
            try {
                session.api.deleteSnapshot(node, type, vmid, name)
                delay(1_200)
                fetch(silent = true)
                _events.emit("Снимок «$name» удалён")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось удалить снимок"))
            } finally {
                _state.update { it.copy(snapshotBusy = false) }
            }
        }
    }
}
