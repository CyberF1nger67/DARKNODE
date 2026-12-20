package dev.vlad.pvecontrol.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.vlad.pvecontrol.data.Crypto
import dev.vlad.pvecontrol.data.ProfileStore
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.model.AuthType
import dev.vlad.pvecontrol.data.model.PveNode
import dev.vlad.pvecontrol.data.model.ServerProfile
import dev.vlad.pvecontrol.data.net.PveException
import dev.vlad.pvecontrol.data.net.ProxmoxApi
import dev.vlad.pvecontrol.data.net.readableMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

inline fun <reified T : ViewModel> vmFactory(crossinline create: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = create() as VM
    }

class ProfilesViewModel(private val store: ProfileStore) : ViewModel() {
    val profiles = store.profiles.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    fun delete(id: String) {
        viewModelScope.launch {
            store.delete(id)
        }
    }
}

data class ServerDraft(
    val id: String?,
    val name: String,
    val host: String,
    val port: String,
    val username: String,
    val realm: String,
    val authType: AuthType,
    val password: String,
    val tokenId: String,
    val tokenSecret: String,
    val allowInsecure: Boolean
)

data class LoginUiState(
    val loading: Boolean = false,
    val error: String? = null,
    val connected: Boolean = false
)

class LoginViewModel(
    private val store: ProfileStore,
    private val session: SessionManager
) : ViewModel() {

    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state

    suspend fun loadProfile(id: String): ServerProfile? = store.get(id)

    fun connect(draft: ServerDraft) {
        if (_state.value.loading) return

        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }

            try {
                val host = draft.host.trim().trimEnd('/')
                val bareHost = host.replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
                if (bareHost.isBlank()) throw PveException("Укажите адрес сервера")
                val port = draft.port.trim().ifBlank { "8006" }.toIntOrNull()
                    ?: throw PveException("Некорректный порт")
                if (port !in 1..65535) throw PveException("Порт должен быть от 1 до 65535")
                val username = draft.username.trim()
                if (username.isBlank()) throw PveException("Укажите пользователя")

                val existing = draft.id?.let { store.get(it) }
                val id = draft.id ?: UUID.randomUUID().toString()

                var passwordEnc = existing?.passwordEnc
                var tokenSecretEnc = existing?.tokenSecretEnc

                if (draft.authType == AuthType.PASSWORD) {
                    if (draft.password.isNotBlank()) {
                        passwordEnc = Crypto.encrypt(draft.password)
                            ?: throw PveException("Не удалось зашифровать пароль")
                    }
                    if (passwordEnc.isNullOrBlank()) {
                        throw PveException("Введите пароль")
                    }
                } else {
                    if (draft.tokenId.isBlank()) throw PveException("Укажите ID API-токена")
                    if (draft.tokenSecret.isNotBlank()) {
                        tokenSecretEnc = Crypto.encrypt(draft.tokenSecret)
                            ?: throw PveException("Не удалось зашифровать токен")
                    }
                    if (tokenSecretEnc.isNullOrBlank()) {
                        throw PveException("Введите секрет API-токена")
                    }
                }

                val profile = ServerProfile(
                    id = id,
                    name = draft.name.trim().ifBlank { bareHost },
                    host = host,
                    port = port,
                    username = username,
                    realm = draft.realm.ifBlank { "pam" },
                    authType = draft.authType,
                    passwordEnc = passwordEnc,
                    tokenId = draft.tokenId.trim().substringAfterLast('!').ifBlank { null },
                    tokenSecretEnc = tokenSecretEnc,
                    allowInsecure = draft.allowInsecure,
                    lastUsed = System.currentTimeMillis()
                )

                session.connect(profile)
                store.upsert(profile)
                _state.update { it.copy(loading = false, connected = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        error = e.readableMessage("Не удалось подключиться к серверу")
                    )
                }
            }
        }
    }

    fun reset() {
        _state.value = LoginUiState()
    }

    fun deleteProfile(id: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            store.delete(id)
            onDeleted()
        }
    }
}

data class DashboardUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val profile: ServerProfile? = null,
    val version: String? = null,
    val nodes: List<PveNode> = emptyList(),
    val resources: List<dev.vlad.pvecontrol.data.model.ClusterResource> = emptyList(),
    val busyNode: String? = null
)

class DashboardViewModel(private val session: SessionManager) : ViewModel() {

    private val _state = MutableStateFlow(DashboardUiState(profile = session.profile))
    val state: StateFlow<DashboardUiState> = _state

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events

    private var loadJob: Job? = null
    private val loadMutex = Mutex()

    init {
        load(initial = true)
    }

    fun refresh() = load(initial = false)

    /** Silent background cluster polling for dashboard auto-refresh. */
    fun poll() = load(initial = false, silent = true)

    private fun load(initial: Boolean, silent: Boolean = false) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            if (!silent) {
                _state.update {
                    it.copy(
                        loading = initial && it.nodes.isEmpty(),
                        refreshing = !initial,
                        error = null,
                        profile = session.profile
                    )
                }
            }
            loadMutex.withLock {
                try {
                    val api: ProxmoxApi = session.api
                    val version = api.version()
                    val nodes = api.nodes()
                    val resources = api.clusterResources()
                    _state.update {
                        it.copy(
                            loading = false,
                            refreshing = false,
                            error = null,
                            profile = session.profile,
                            version = version.version,
                            nodes = nodes,
                            resources = resources
                        )
                    }
                } catch (e: Exception) {
                    val message = e.readableMessage("Ошибка загрузки")
                    _state.update {
                        if (silent) {
                            it.copy(
                                loading = false,
                                refreshing = false,
                                error = if (it.nodes.isEmpty()) message else it.error
                            )
                        } else {
                            it.copy(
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

    /** Shuts down or reboots a Proxmox node. */
    fun nodeCommand(node: String, action: NodePowerAction) {
        if (_state.value.busyNode != null) return
        viewModelScope.launch {
            _state.update { it.copy(busyNode = node) }
            try {
                session.api.nodeStatus(node, action.command)
                if (action == NodePowerAction.Shutdown) {
                    delay(1_200)
                    _state.update { current ->
                        current.copy(
                            nodes = current.nodes.map { item ->
                                if (item.node == node) {
                                    item.copy(status = "offline", uptime = 0L)
                                } else {
                                    item
                                }
                            }
                        )
                    }
                    _events.emit("Команда выключения узла $node отправлена")
                } else {
                    _events.emit("Команда перезагрузки узла $node отправлена")
                    delay(2_500)
                    load(initial = false)
                }
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось отправить команду узлу"))
            } finally {
                _state.update { it.copy(busyNode = null) }
            }
        }
    }

    fun logout() {
        session.disconnect()
    }
}
