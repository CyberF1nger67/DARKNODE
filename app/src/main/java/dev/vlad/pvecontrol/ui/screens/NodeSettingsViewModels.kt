package dev.vlad.pvecontrol.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.model.NodeConfig
import dev.vlad.pvecontrol.data.model.NodeDns
import dev.vlad.pvecontrol.data.model.NodeInterface
import dev.vlad.pvecontrol.data.model.NodeService
import dev.vlad.pvecontrol.data.model.NodeStatusInfo
import dev.vlad.pvecontrol.data.model.NodeSubscription
import dev.vlad.pvecontrol.data.model.NodeTimeInfo
import dev.vlad.pvecontrol.data.net.ProxmoxApi
import dev.vlad.pvecontrol.data.net.readableMessage
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Network interface form data sent to the node. */
data class NodeNetworkForm(
    val iface: String,
    val type: String,
    val cidr: String,
    val gateway: String,
    val bridgePorts: String,
    val bridgeVlanAware: Boolean,
    val mtu: String,
    val comments: String,
    val autostart: Boolean
)

data class NodeSettingsUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val status: NodeStatusInfo? = null,
    val config: NodeConfig? = null,
    val dns: NodeDns? = null,
    val time: NodeTimeInfo? = null,
    val network: List<NodeInterface> = emptyList(),
    val networkError: String? = null,
    val services: List<NodeService> = emptyList(),
    val servicesError: String? = null,
    val subscription: NodeSubscription? = null,
    val subscriptionError: String? = null,
    val saving: String? = null,
    val serviceBusy: String? = null
)

private data class SettingsPayload(
    val config: Result<NodeConfig>,
    val dns: Result<NodeDns>,
    val time: Result<NodeTimeInfo>,
    val network: Result<List<NodeInterface>>,
    val services: Result<List<NodeService>>,
    val subscription: Result<NodeSubscription>
)

class NodeSettingsViewModel(
    private val session: SessionManager,
    val nodeName: String
) : ViewModel() {
    private val _state = MutableStateFlow(NodeSettingsUiState())
    val state: StateFlow<NodeSettingsUiState> = _state

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events

    init {
        load(initial = true)
    }

    fun refresh() = load(initial = false)

    private fun load(initial: Boolean) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    loading = initial && it.status == null,
                    refreshing = !initial,
                    error = null
                )
            }
            try {
                val api: ProxmoxApi = session.api
                val status = runCatching { api.nodeStatusInfo(nodeName) }
                if (status.isFailure) {
                    val message = status.exceptionOrNull()
                        ?.readableMessage("Не удалось загрузить настройки узла")
                        ?: "Не удалось загрузить настройки узла"
                    if (_state.value.status == null) {
                        _state.update {
                            it.copy(loading = false, refreshing = false, error = message)
                        }
                        return@launch
                    }
                }

                val payload = coroutineScope {
                    val config = async { runCatching { api.nodeConfig(nodeName) } }
                    val dns = async { runCatching { api.nodeDns(nodeName) } }
                    val time = async { runCatching { api.nodeTime(nodeName) } }
                    val network = async { runCatching { api.nodeNetwork(nodeName) } }
                    val services = async { runCatching { api.nodeServices(nodeName) } }
                    val subscription = async { runCatching { api.nodeSubscription(nodeName) } }
                    SettingsPayload(
                        config = config.await(),
                        dns = dns.await(),
                        time = time.await(),
                        network = network.await(),
                        services = services.await(),
                        subscription = subscription.await()
                    )
                }

                _state.update { current ->
                    current.copy(
                        loading = false,
                        refreshing = false,
                        error = null,
                        status = status.getOrNull() ?: current.status,
                        config = payload.config.getOrNull() ?: current.config,
                        dns = payload.dns.getOrNull() ?: current.dns,
                        time = payload.time.getOrNull() ?: current.time,
                        network = payload.network.getOrNull() ?: current.network,
                        networkError = payload.network.exceptionOrNull()
                            ?.readableMessage("Не удалось загрузить сеть"),
                        services = payload.services.getOrNull() ?: current.services,
                        servicesError = payload.services.exceptionOrNull()
                            ?.readableMessage("Не удалось загрузить службы"),
                        subscription = payload.subscription.getOrNull() ?: current.subscription,
                        subscriptionError = payload.subscription.exceptionOrNull()
                            ?.readableMessage("Не удалось загрузить подписку")
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        error = e.readableMessage("Ошибка загрузки")
                    )
                }
            }
        }
    }

    fun saveConfig(
        description: String,
        startallOnbootDelay: Int,
        ballooningTarget: Int,
        deleteDescription: Boolean
    ) {
        if (_state.value.saving != null) return
        viewModelScope.launch {
            _state.update { it.copy(saving = "config") }
            try {
                session.api.updateNodeConfig(
                    node = nodeName,
                    description = description,
                    startallOnbootDelay = startallOnbootDelay,
                    ballooningTarget = ballooningTarget,
                    deleteDescription = deleteDescription,
                    digest = _state.value.config?.digest
                )
                delay(600)
                load(initial = false)
                _events.emit("Настройки системы сохранены")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось сохранить настройки"))
            } finally {
                _state.update { it.copy(saving = null) }
            }
        }
    }

    fun saveDns(dns: NodeDns) {
        if (_state.value.saving != null) return
        viewModelScope.launch {
            _state.update { it.copy(saving = "dns") }
            try {
                session.api.updateNodeDns(nodeName, dns)
                delay(500)
                load(initial = false)
                _events.emit("DNS сохранены")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось сохранить DNS"))
            } finally {
                _state.update { it.copy(saving = null) }
            }
        }
    }

    fun saveTimezone(timezone: String) {
        if (_state.value.saving != null) return
        viewModelScope.launch {
            _state.update { it.copy(saving = "time") }
            try {
                session.api.updateNodeTimezone(nodeName, timezone)
                delay(500)
                load(initial = false)
                _events.emit("Часовой пояс изменён на $timezone")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось изменить часовой пояс"))
            } finally {
                _state.update { it.copy(saving = null) }
            }
        }
    }

    fun saveNetwork(existing: NodeInterface?, form: NodeNetworkForm) {
        if (_state.value.saving != null) return
        viewModelScope.launch {
            _state.update { it.copy(saving = "network") }
            try {
                val body = buildMap {
                    if (existing == null) {
                        put("iface", form.iface.trim())
                        put("type", form.type)
                    }
                    val cidr = form.cidr.trim()
                    if (cidr.isNotBlank()) {
                        put("cidr", cidr)
                    } else if (existing?.displayCidr != null) {
                        put("delete", "cidr")
                    }
                    val gateway = form.gateway.trim()
                    if (gateway.isNotBlank()) put("gateway", gateway)
                    else if (!existing?.gateway.isNullOrBlank()) put("delete", "gateway")
                    if (form.type == "bridge" || form.type == "OVSBridge") {
                        val ports = form.bridgePorts.trim()
                        if (ports.isNotBlank()) put("bridge_ports", ports)
                        else if (!existing?.bridgePorts.isNullOrBlank()) put("delete", "bridge_ports")
                        put("bridge_vlan_aware", if (form.bridgeVlanAware) "1" else "0")
                    }
                    val mtu = form.mtu.trim()
                    if (mtu.isNotBlank()) put("mtu", mtu)
                    else if (existing?.mtu != null) put("delete", "mtu")
                    val comments = form.comments.trim()
                    if (comments.isNotBlank()) put("comments", comments)
                    else if (!existing?.comments.isNullOrBlank()) put("delete", "comments")
                    put("autostart", if (form.autostart) "1" else "0")
                }
                if (existing == null) {
                    session.api.createNodeInterface(nodeName, body)
                } else {
                    session.api.updateNodeInterface(nodeName, existing.iface, body)
                }
                delay(600)
                load(initial = false)
                _events.emit(
                    if (existing == null) {
                        "Интерфейс ${form.iface.trim()} добавлен. Примените настройки сети"
                    } else {
                        "Интерфейс ${existing.iface} изменён. Примените настройки сети"
                    }
                )
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось сохранить сетевой интерфейс"))
            } finally {
                _state.update { it.copy(saving = null) }
            }
        }
    }

    fun deleteNetwork(iface: String) {
        if (_state.value.saving != null) return
        viewModelScope.launch {
            _state.update { it.copy(saving = "network") }
            try {
                session.api.deleteNodeInterface(nodeName, iface)
                delay(500)
                load(initial = false)
                _events.emit("Интерфейс $iface удалён из конфигурации")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось удалить интерфейс"))
            } finally {
                _state.update { it.copy(saving = null) }
            }
        }
    }

    fun applyNetwork() {
        if (_state.value.saving != null) return
        viewModelScope.launch {
            _state.update { it.copy(saving = "apply") }
            try {
                session.api.applyNodeNetwork(nodeName)
                delay(1_500)
                load(initial = false)
                _events.emit("Сетевая конфигурация применена")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось применить настройки сети"))
            } finally {
                _state.update { it.copy(saving = null) }
            }
        }
    }

    fun serviceAction(service: String, action: String) {
        if (_state.value.serviceBusy != null) return
        viewModelScope.launch {
            _state.update { it.copy(serviceBusy = service) }
            try {
                session.api.nodeServiceAction(nodeName, service, action)
                delay(1_200)
                val services = runCatching { session.api.nodeServices(nodeName) }
                _state.update { current ->
                    current.copy(
                        services = services.getOrNull() ?: current.services,
                        servicesError = services.exceptionOrNull()
                            ?.readableMessage("Не удалось обновить службы")
                    )
                }
                _events.emit("Служба $service: команда $action отправлена")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось выполнить действие со службой"))
            } finally {
                _state.update { it.copy(serviceBusy = null) }
            }
        }
    }

    fun setSubscription(key: String) {
        if (_state.value.saving != null) return
        viewModelScope.launch {
            _state.update { it.copy(saving = "subscription") }
            try {
                session.api.setNodeSubscription(nodeName, key)
                delay(1_000)
                val subscription = runCatching { session.api.nodeSubscription(nodeName) }
                _state.update { current ->
                    current.copy(
                        subscription = subscription.getOrNull() ?: current.subscription,
                        subscriptionError = subscription.exceptionOrNull()
                            ?.readableMessage("Не удалось обновить подписку")
                    )
                }
                _events.emit("Ключ подписки сохранён")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось сохранить ключ подписки"))
            } finally {
                _state.update { it.copy(saving = null) }
            }
        }
    }

    fun removeSubscription() {
        if (_state.value.saving != null) return
        viewModelScope.launch {
            _state.update { it.copy(saving = "subscription") }
            try {
                session.api.removeNodeSubscription(nodeName)
                delay(500)
                val subscription = runCatching { session.api.nodeSubscription(nodeName) }
                _state.update { current ->
                    current.copy(
                        subscription = subscription.getOrNull() ?: NodeSubscription(status = "notfound"),
                        subscriptionError = subscription.exceptionOrNull()
                            ?.readableMessage("Не удалось обновить подписку")
                    )
                }
                _events.emit("Ключ подписки удалён")
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось удалить ключ подписки"))
            } finally {
                _state.update { it.copy(saving = null) }
            }
        }
    }
}
