package dev.vlad.pvecontrol.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.model.Storage
import dev.vlad.pvecontrol.data.model.StorageContent
import dev.vlad.pvecontrol.data.net.ProxmoxApi
import dev.vlad.pvecontrol.data.net.readableMessage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Parameters for creating a new guest. */
data class CreateGuestRequest(
    val type: String,
    val vmid: Int,
    val name: String,
    val cores: Int,
    val memory: Int,
    val swap: Int,
    val diskGb: Int,
    val storage: String,
    val template: String,
    val iso: String,
    val bridge: String,
    val dhcp: Boolean,
    val ipCidr: String,
    val gateway: String,
    val password: String,
    val unprivileged: Boolean,
    val start: Boolean,
    val ostype: String,
    val agent: Boolean
)

data class CreateGuestUiState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val nextId: Int? = null,
    val storages: List<Storage> = emptyList(),
    val bridges: List<String> = emptyList(),
    val templates: List<StorageContent> = emptyList(),
    val isos: List<StorageContent> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null,
    val createdVmid: Int? = null
)

class CreateGuestViewModel(
    private val session: SessionManager,
    private val node: String
) : ViewModel() {

    private val _state = MutableStateFlow(CreateGuestUiState())
    val state: StateFlow<CreateGuestUiState> = _state

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, loadError = null, error = null) }
            try {
                val api: ProxmoxApi = session.api
                val storages = api.storages(node).filter { it.active }
                val resources = runCatching { api.clusterResources() }.getOrDefault(emptyList())
                val suggestedId = runCatching { api.nextId() }.getOrNull()
                    ?: resources.mapNotNull { it.vmid }.maxOrNull()?.plus(1)
                    ?: 100
                val bridges = runCatching {
                    api.nodeNetwork(node)
                        .filter { it.isBridge || it.type == "vnet" }
                        .map { it.iface }
                        .sortedWith(
                            compareBy<String> { it != "vmbr0" }.thenBy { it }
                        )
                }.getOrDefault(emptyList())

                val (templates, isos) = coroutineScope {
                    val templateJobs = storages
                        .filter { it.hasContent("vztmpl") }
                        .map { storage ->
                            async {
                                runCatching {
                                    api.storageContent(node, storage.storage, "vztmpl")
                                }.getOrDefault(emptyList())
                            }
                        }
                    val isoJobs = storages
                        .filter { it.hasContent("iso") }
                        .map { storage ->
                            async {
                                runCatching {
                                    api.storageContent(node, storage.storage, "iso")
                                }.getOrDefault(emptyList())
                            }
                        }
                    templateJobs.awaitAll().flatten() to isoJobs.awaitAll().flatten()
                }

                _state.update {
                    it.copy(
                        loading = false,
                        loadError = null,
                        nextId = suggestedId,
                        storages = storages,
                        bridges = bridges,
                        templates = templates,
                        isos = isos
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        loadError = e.readableMessage("Не удалось загрузить данные для создания")
                    )
                }
            }
        }
    }

    fun consumeCreated() {
        _state.update { it.copy(createdVmid = null) }
    }

    fun create(request: CreateGuestRequest) {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                val api: ProxmoxApi = session.api
                val upid = if (request.type == "qemu") {
                    api.createVm(
                        node = node,
                        vmid = request.vmid,
                        name = request.name,
                        cores = request.cores,
                        memory = request.memory,
                        ostype = request.ostype,
                        diskStorage = request.storage,
                        diskSizeGb = request.diskGb,
                        iso = request.iso.takeIf { it.isNotBlank() },
                        bridge = request.bridge,
                        agent = request.agent,
                        start = request.start
                    )
                } else {
                    api.createLxc(
                        node = node,
                        vmid = request.vmid,
                        template = request.template,
                        hostname = request.name,
                        cores = request.cores,
                        memory = request.memory,
                        swap = request.swap,
                        rootfsStorage = request.storage,
                        rootfsSizeGb = request.diskGb,
                        bridge = request.bridge,
                        dhcp = request.dhcp,
                        ipCidr = request.ipCidr,
                        gateway = request.gateway,
                        password = request.password,
                        unprivileged = request.unprivileged,
                        start = request.start
                    )
                }
                if (!upid.isNullOrBlank() && upid.startsWith("UPID")) {
                    api.awaitTask(node, upid, timeoutMs = 300_000)
                }
                _state.update { it.copy(busy = false, createdVmid = request.vmid) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        busy = false,
                        error = e.readableMessage("Не удалось создать гостя")
                    )
                }
            }
        }
    }
}
