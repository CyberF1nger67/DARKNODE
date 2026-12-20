package dev.vlad.pvecontrol.data

import dev.vlad.pvecontrol.data.model.AuthType
import dev.vlad.pvecontrol.data.model.ServerProfile
import dev.vlad.pvecontrol.data.net.ClientConfig
import dev.vlad.pvecontrol.data.net.PveException
import dev.vlad.pvecontrol.data.net.ProxmoxApi
import dev.vlad.pvecontrol.data.net.ProxmoxClient
import dev.vlad.pvecontrol.data.upgrade.NodeUpgradeManager

/** Active connection to a Proxmox VE server. */
class SessionManager(private val store: ProfileStore) {

    var profile: ServerProfile? = null
        private set

    var ticket: String? = null
        private set

    private var client: ProxmoxClient? = null

    private var upgradeManager: NodeUpgradeManager? = null

    val api: ProxmoxApi
        get() = ProxmoxApi(client ?: throw PveException("Нет подключения к серверу"))

    /** Background manager for automatic node upgrades. */
    val upgrades: NodeUpgradeManager
        get() = upgradeManager ?: throw PveException("Нет подключения к серверу")

    val connected: Boolean get() = client != null

    suspend fun connect(profile: ServerProfile) {
        disconnect()

        val password = profile.password()
        val tokenSecret = profile.tokenSecret()
        if (profile.authType == AuthType.PASSWORD && password.isNullOrEmpty()) {
            throw PveException("Пароль не сохранён. Введите его заново")
        }
        if (profile.authType == AuthType.TOKEN &&
            (profile.tokenId.isNullOrBlank() || tokenSecret.isNullOrBlank())
        ) {
            throw PveException("API-токен не сохранён. Введите его заново")
        }

        val config = ClientConfig(
            host = profile.host,
            port = profile.port,
            user = profile.username,
            realm = profile.realm,
            authType = profile.authType,
            password = password,
            tokenId = profile.tokenId,
            tokenSecret = tokenSecret,
            allowInsecure = profile.allowInsecure
        )

        val newClient = ProxmoxClient(config)
        try {
            newClient.login()
            ProxmoxApi(newClient).version()
        } catch (t: Throwable) {
            newClient.close()
            throw t
        }

        client = newClient
        upgradeManager = NodeUpgradeManager(ProxmoxApi(newClient))
        this.profile = profile
        ticket = newClient.ticketValue
        store.touch(profile.id)
    }

    fun disconnect() {
        upgradeManager?.shutdown()
        upgradeManager = null
        client?.close()
        client = null
        profile = null
        ticket = null
    }
}
