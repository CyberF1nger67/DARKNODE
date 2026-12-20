package dev.vlad.pvecontrol.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.model.GuestDisk
import dev.vlad.pvecontrol.data.model.GuestStatus
import dev.vlad.pvecontrol.data.model.Storage
import dev.vlad.pvecontrol.data.model.StorageContent
import dev.vlad.pvecontrol.data.net.ProxmoxApi
import dev.vlad.pvecontrol.data.net.readableMessage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Guest configuration fields available for editing. */
data class GuestConfigDraft(
    val name: String = "",
    val description: String = "",
    val tags: String = "",
    val cores: String = "1",
    val sockets: String = "1",
    val memory: String = "512",
    val swap: String = "512",
    val onboot: Boolean = false,
    val protection: Boolean = false,
    val agent: Boolean = false
) {
    companion object {
        fun from(config: Map<String, String>, fallbackName: String): GuestConfigDraft {
            val agentRaw = config["agent"].orEmpty()
            return GuestConfigDraft(
                name = config["name"] ?: config["hostname"] ?: fallbackName,
                description = config["description"].orEmpty(),
                tags = config["tags"].orEmpty(),
                cores = config["cores"] ?: config["cpus"] ?: "1",
                sockets = config["sockets"] ?: "1",
                memory = config["memory"] ?: "512",
                swap = config["swap"] ?: "512",
                onboot = config["onboot"] == "1",
                protection = config["protection"] == "1",
                agent = agentRaw.startsWith("1") || agentRaw.contains("enabled=1")
            )
        }
    }
}

/** Keys edited in the main form and hidden from the full editor. */
fun basicConfigKeys(isQemu: Boolean): Set<String> = if (isQemu) {
    setOf("name", "description", "tags", "cores", "sockets", "memory", "onboot", "protection", "agent")
} else {
    setOf("hostname", "description", "tags", "cores", "memory", "swap", "onboot", "protection")
}

data class GuestEditUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val status: GuestStatus? = null,
    val config: Map<String, String> = emptyMap(),
    val draft: Map<String, String> = emptyMap(),
    val disks: List<GuestDisk> = emptyList(),
    val nodes: List<String> = emptyList(),
    val storages: List<Storage> = emptyList(),
    val isos: List<StorageContent> = emptyList(),
    val backupStorages: List<Storage> = emptyList(),
    val nextId: Int? = null,
    val busy: String? = null,
    val deleted: Boolean = false
)

class GuestEditViewModel(
    private val session: SessionManager,
    val node: String,
    val type: String,
    val vmid: Int
) : ViewModel() {

    val isQemu: Boolean get() = type == "qemu"

    private val _state = MutableStateFlow(GuestEditUiState())
    val state: StateFlow<GuestEditUiState> = _state

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.status == null, error = null) }
            try {
                val api: ProxmoxApi = session.api
                coroutineScope {
                    val status = async { api.guestStatus(node, type, vmid) }
                    val config = async { api.guestConfigRaw(node, type, vmid) }
                    val storages = async {
                        runCatching { api.storages(node) }.getOrDefault(emptyList())
                    }
                    val nodes = async {
                        runCatching { api.nodes() }.getOrDefault(emptyList())
                    }
                    val nextId = async {
                        runCatching { api.nextId() }.getOrNull()
                    }
                    val resources = async {
                        runCatching { api.clusterResources() }.getOrDefault(emptyList())
                    }

                    val statusValue = status.await()
                    val configValue = config.await()
                    val storageValue = storages.await()
                    val nodeValue = nodes.await()
                    val nextIdValue = nextId.await()
                    val fallbackId = resources.await()
                        .mapNotNull { it.vmid }
                        .maxOrNull()
                        ?.plus(1)

                    val isoValue = coroutineScope {
                        storageValue
                            .filter { it.active && it.hasContent("iso") }
                            .map { storage ->
                                async {
                                    runCatching {
                                        api.storageContent(node, storage.storage, "iso")
                                    }.getOrDefault(emptyList())
                                }
                            }
                            .awaitAll()
                            .flatten()
                    }

                    _state.update {
                        it.copy(
                            loading = false,
                            error = null,
                            status = statusValue,
                            config = configValue,
                            draft = configValue,
                            disks = parseDisks(configValue),
                            nodes = nodeValue.map { n -> n.node },
                            storages = storageValue.filter { s -> s.active },
                            isos = isoValue,
                            backupStorages = storageValue.filter { s ->
                                s.active && s.content.split(',').any { c ->
                                    c.trim().equals("backup", ignoreCase = true)
                                }
                            },
                            nextId = nextIdValue ?: fallbackId
                        )
                    }
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        error = e.readableMessage("Не удалось загрузить параметры")
                    )
                }
            }
        }
    }

    private fun parseDisks(config: Map<String, String>): List<GuestDisk> {
        val keyPattern = if (isQemu) {
            Regex("^(scsi|virtio|sata|ide)\\d+$")
        } else {
            Regex("^(rootfs|mp\\d+)$")
        }
        val sizePattern = Regex("(?:^|,)size=([^,]+)")
        return config.entries
            .filter { keyPattern.matches(it.key) }
            .filterNot { it.value.contains("media=cdrom", ignoreCase = true) }
            .mapNotNull { (key, value) ->
                val size = sizePattern.find(value)?.groupValues?.get(1)?.trim()
                    ?: return@mapNotNull null
                GuestDisk(
                    key = key,
                    size = size,
                    storage = value.substringBefore(':').takeIf { it.isNotBlank() }
                )
            }
            .sortedBy { it.key }
    }

    fun save(draft: GuestConfigDraft) {
        if (_state.value.busy != null) return
        viewModelScope.launch {
            _state.update { it.copy(busy = "save") }
            try {
                val form = mutableMapOf(
                    (if (isQemu) "name" else "hostname") to draft.name.trim(),
                    "description" to draft.description.trim(),
                    "tags" to draft.tags.trim(),
                    "cores" to draft.cores.trim(),
                    "memory" to draft.memory.trim(),
                    "onboot" to if (draft.onboot) "1" else "0",
                    "protection" to if (draft.protection) "1" else "0"
                )
                if (isQemu) {
                    form["sockets"] = draft.sockets.trim()
                    form["agent"] = if (draft.agent) "1" else "0"
                } else {
                    form["swap"] = draft.swap.trim()
                }
                session.api.updateGuestConfig(node, type, vmid, form)
                delay(700)
                load()
                _events.emit("Параметры сохранены")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось сохранить параметры"))
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    /** Updates an arbitrary parameter in the draft. */
    fun updateParam(key: String, value: String) {
        if (basicConfigKeys(isQemu).contains(key)) return
        _state.update { it.copy(draft = it.draft + (key to value)) }
    }

    /** Removes a parameter from the draft (applied via delete=...). */
    fun removeParam(key: String) {
        if (basicConfigKeys(isQemu).contains(key)) return
        _state.update { it.copy(draft = it.draft - key) }
    }

    fun resetDraft() {
        _state.update { it.copy(draft = it.config) }
    }

    /** Applies all full-editor changes: PUT for new values, delete for removed ones. */
    fun saveConfig() {
        if (_state.value.busy != null) return
        val original = _state.value.config
        val draft = _state.value.draft
        val changed = draft.filter { (key, value) -> value.isNotBlank() && original[key] != value }
        val cleared = draft.filterValues { it.isBlank() }.keys
        val deleted = ((original.keys - draft.keys) + cleared).toList()

        if (changed.isEmpty() && deleted.isEmpty()) {
            _events.tryEmit("Нет изменений")
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(busy = "config") }
            try {
                session.api.updateGuestConfig(node, type, vmid, changed, deleted)
                delay(800)
                load()
                _events.emit("Параметры применены: изменено ${changed.size}, удалено ${deleted.size}")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось применить параметры"))
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    fun resize(disk: String, size: String) {
        if (_state.value.busy != null) return
        viewModelScope.launch {
            _state.update { it.copy(busy = "resize-$disk") }
            try {
                session.api.resizeDisk(node, type, vmid, disk, size.trim().uppercase())
                delay(1_200)
                load()
                _events.emit("Размер $disk увеличивается до $size")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось изменить размер диска"))
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    fun clone(newId: Int, name: String, full: Boolean) {
        if (_state.value.busy != null) return
        viewModelScope.launch {
            _state.update { it.copy(busy = "clone") }
            try {
                session.api.cloneGuest(node, type, vmid, newId, name.trim(), full)
                delay(1_200)
                val freshId = runCatching { session.api.nextId() }.getOrNull()
                if (freshId != null) _state.update { it.copy(nextId = freshId) }
                _events.emit("Клонирование запущено: новый VMID $newId")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось клонировать гостя"))
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    fun migrate(target: String) {
        if (_state.value.busy != null) return
        viewModelScope.launch {
            _state.update { it.copy(busy = "migrate") }
            try {
                val running = _state.value.status?.running == true
                session.api.migrateGuest(node, type, vmid, target, live = running)
                delay(1_200)
                _events.emit("Миграция на узел $target запущена")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось запустить миграцию"))
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    fun backup(storage: String, mode: String, compress: Boolean) {
        if (_state.value.busy != null) return
        viewModelScope.launch {
            _state.update { it.copy(busy = "backup") }
            try {
                session.api.backupGuest(node, vmid, storage, mode, compress)
                _events.emit("Резервное копирование запущено на «$storage»")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось запустить резервное копирование"))
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    fun delete() {
        if (_state.value.busy != null) return
        viewModelScope.launch {
            _state.update { it.copy(busy = "delete") }
            try {
                session.api.deleteGuest(node, type, vmid)
                delay(1_000)
                _state.update { it.copy(busy = null, deleted = true) }
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось удалить гостя"))
                _state.update { it.copy(busy = null) }
            }
        }
    }
}
