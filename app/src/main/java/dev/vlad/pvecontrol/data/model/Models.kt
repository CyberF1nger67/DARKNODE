package dev.vlad.pvecontrol.data.model

import dev.vlad.pvecontrol.data.Crypto

const val DEFAULT_PORT = 8006

enum class AuthType { PASSWORD, TOKEN }

/** Saved Proxmox VE server. */
data class ServerProfile(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = DEFAULT_PORT,
    val username: String,
    val realm: String = "pam",
    val authType: AuthType = AuthType.PASSWORD,
    val passwordEnc: String? = null,
    val tokenId: String? = null,
    val tokenSecretEnc: String? = null,
    val allowInsecure: Boolean = true,
    val lastUsed: Long = 0L
) {
    val displayHost: String
        get() {
            val bare = host.replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
            return if (port == DEFAULT_PORT) bare else "$bare:$port"
        }

    val fullUser: String
        get() = if (username.contains('@')) username else "$username@$realm"

    fun password(): String? = Crypto.decrypt(passwordEnc)

    fun tokenSecret(): String? = Crypto.decrypt(tokenSecretEnc)
}

/** Brief cluster node information (GET /nodes). */
data class PveNode(
    val node: String,
    val status: String,
    val cpu: Double,
    val maxCpu: Int,
    val mem: Long,
    val maxMem: Long,
    val disk: Long,
    val maxDisk: Long,
    val uptime: Long,
    val level: String? = null,
    val sslFingerprint: String? = null
) {
    val online: Boolean get() = status == "online"
}

/** Cluster resource (GET /cluster/resources). */
data class ClusterResource(
    val id: String,
    val node: String,
    val type: String,
    val vmid: Int?,
    val name: String?,
    val status: String?,
    val cpu: Double,
    val maxCpu: Int,
    val mem: Long,
    val maxMem: Long,
    val disk: Long,
    val maxDisk: Long,
    val uptime: Long,
    val template: Boolean,
    val tags: String?
)

/** Virtual machine or container. */
data class Guest(
    val node: String,
    val type: String, // "qemu" | "lxc"
    val vmid: Int,
    val name: String,
    val status: String,
    val cpu: Double,
    val maxCpu: Int,
    val mem: Long,
    val maxMem: Long,
    val disk: Long,
    val maxDisk: Long,
    val uptime: Long,
    val template: Boolean,
    val tags: String?
) {
    val running: Boolean get() = status == "running"
    val isQemu: Boolean get() = type == "qemu"
    val typeTitle: String get() = if (isQemu) "ВМ" else "CT"
}

/** Guest disk that can be resized. */
data class GuestDisk(
    val key: String,
    val size: String,
    val storage: String?
)

data class GuestStatus(
    val status: String,
    val name: String?,
    val cpu: Double,
    val maxCpu: Int,
    val mem: Long,
    val maxMem: Long,
    val disk: Long,
    val maxDisk: Long,
    val uptime: Long,
    val netIn: Long,
    val netOut: Long,
    val pid: Long?,
    val lock: String?,
    val haState: String?,
    val qmpStatus: String?,
    val template: Boolean
) {
    val running: Boolean get() = status == "running"
}

data class PveTask(
    val upid: String,
    val node: String,
    val type: String,
    val status: String?,
    val startTime: Long,
    val endTime: Long?,
    val user: String?,
    val id: String?
) {
    val running: Boolean get() = endTime == null || endTime == 0L
    val ok: Boolean get() = status == "OK"
    val title: String
        get() = when (type) {
            "qmstart" -> "Запуск ВМ"
            "qmstop" -> "Остановка ВМ"
            "qmshutdown" -> "Выключение ВМ"
            "qmreboot" -> "Перезагрузка ВМ"
            "qmigrate" -> "Миграция ВМ"
            "qmclone" -> "Клонирование ВМ"
            "qmresize" -> "Изменение размера диска"
            "qmcreate" -> "Создание ВМ"
            "qmdelete" -> "Удаление ВМ"
            "qmset" -> "Изменение параметров ВМ"
            "vzstart" -> "Запуск контейнера"
            "vzstop" -> "Остановка контейнера"
            "vzshutdown" -> "Выключение контейнера"
            "vzmigrate" -> "Миграция контейнера"
            "vzclone" -> "Клонирование контейнера"
            "vzresize" -> "Изменение размера диска"
            "vzcreate" -> "Создание контейнера"
            "vzdelete" -> "Удаление контейнера"
            "vzdump" -> "Резервная копия"
            "vncproxy" -> "Консоль"
            "download" -> "Загрузка файла"
            "aptupdate" -> "Обновление списков пакетов"
            else -> type
        }
}

data class Snapshot(
    val name: String,
    val description: String,
    val snaptime: Long?,
    val parent: String?
)

data class Storage(
    val storage: String,
    val type: String,
    val content: String,
    val active: Boolean,
    val shared: Boolean,
    val used: Long,
    val total: Long,
    val avail: Long
) {
    fun hasContent(kind: String): Boolean =
        content.split(',').any { it.trim().equals(kind, ignoreCase = true) }
}

/** Storage content item: container template, ISO, or VM disk image. */
data class StorageContent(
    val volid: String,
    val storage: String,
    val content: String,
    val format: String? = null,
    val size: Long = 0L
) {
    val fileName: String get() = volid.substringAfterLast('/')
}

/** LXC template from the Proxmox appliance catalog (GET /nodes/{node}/aplinfo). */
data class ApplianceTemplate(
    val template: String,
    val packageName: String,
    val version: String? = null,
    val os: String? = null,
    val architecture: String? = null,
    val section: String? = null,
    val headline: String? = null,
    val description: String? = null,
    val infopage: String? = null
) {
    val title: String get() = headline?.takeIf { it.isNotBlank() } ?: template

    val sectionTitle: String
        get() = when (section) {
            "system" -> "Основные"
            "turnkeylinux" -> "TurnKey Linux"
            "mail" -> "Почта"
            else -> section ?: "Другое"
        }
}

data class PveVersion(
    val version: String?,
    val release: String?,
    val repoid: String?
)

/** Node settings from /nodes/{node}/config. */
data class NodeConfig(
    val description: String? = null,
    val startallOnbootDelay: Int? = null,
    val ballooningTarget: Int? = null,
    val digest: String? = null,
    val wakeOnLanMac: String? = null
)

/** Node DNS settings (/nodes/{node}/dns). */
data class NodeDns(
    val dns1: String? = null,
    val dns2: String? = null,
    val dns3: String? = null,
    val search: String? = null
) {
    val servers: List<String>
        get() = listOfNotNull(dns1, dns2, dns3).filter { it.isNotBlank() }
}

/** Node date and time (/nodes/{node}/time). */
data class NodeTimeInfo(
    val timezone: String = "UTC",
    val time: Long? = null,
    val localtime: Long? = null
)

/** Node network interface (/nodes/{node}/network). */
data class NodeInterface(
    val iface: String,
    val type: String,
    val active: Boolean,
    val exists: Boolean,
    val method: String?,
    val address: String?,
    val netmask: String?,
    val cidr: String?,
    val gateway: String?,
    val bridgePorts: String?,
    val bridgeVlanAware: Boolean,
    val bridgeVids: String?,
    val mtu: Int?,
    val comments: String?,
    val autostart: Boolean,
    val vlanId: Int?,
    val vlanRawDevice: String?,
    val slaves: String?
) {
    val isBridge: Boolean get() = type == "bridge" || type == "OVSBridge"

    val displayCidr: String?
        get() = cidr?.takeIf { it.isNotBlank() }
            ?: address?.takeIf { it.isNotBlank() }?.let { ip ->
                netmask?.takeIf { it.isNotBlank() }?.let { "$ip/$it" } ?: ip
            }

    val typeTitle: String
        get() = when (type) {
            "bridge" -> "Linux Bridge"
            "OVSBridge" -> "OVS Bridge"
            "bond" -> "Bond"
            "eth" -> "Физический интерфейс"
            "vlan" -> "VLAN"
            "alias" -> "Alias"
            "vnet" -> "SDN VNet"
            else -> type
        }
}

/** Node service (/nodes/{node}/services). */
data class NodeService(
    val service: String,
    val name: String,
    val desc: String?,
    val state: String?,
    val activeState: String?,
    val unitState: String?
) {
    val active: Boolean get() = activeState == "active"
}

/** Proxmox subscription (/nodes/{node}/subscription). */
data class NodeSubscription(
    val status: String,
    val key: String? = null,
    val level: String? = null,
    val message: String? = null,
    val productName: String? = null,
    val serverId: String? = null,
    val nextDueDate: String? = null,
    val sockets: Int? = null
) {
    val active: Boolean get() = status.equals("active", ignoreCase = true)
    val installed: Boolean get() = !key.isNullOrBlank()

    val statusTitle: String
        get() = when (status.lowercase()) {
            "active" -> "Активна"
            "notfound" -> "Не установлена"
            "invalid" -> "Недействительна"
            "expired" -> "Истекла"
            "suspended" -> "Приостановлена"
            "new" -> "Новая"
            else -> status
        }

    val levelTitle: String?
        get() = when (level?.lowercase()) {
            "c" -> "Community"
            "b" -> "Basic"
            "s" -> "Standard"
            "p" -> "Premium"
            else -> level
        }
}

/** Detailed node information (/nodes/{node}/status). */
data class NodeStatusInfo(
    val pveVersion: String? = null,
    val kernelVersion: String? = null,
    val bootMode: String? = null,
    val secureBoot: Boolean = false,
    val uptime: Long = 0L,
    val cpuModel: String? = null,
    val sockets: Int? = null,
    val cores: Int? = null
)

/** Package with an available update (GET /nodes/{node}/apt/update). */
data class AptUpdate(
    val pkg: String,
    val title: String? = null,
    val description: String? = null,
    val version: String? = null,
    val oldVersion: String? = null,
    val origin: String? = null,
    val section: String? = null,
    val priority: String? = null
)

/** Saved Wake-on-LAN target. */
data class WolTarget(
    val id: String,
    val name: String,
    val mac: String,
    val broadcast: String = "255.255.255.255",
    val port: Int = 9
) {
    val endpoint: String get() = "$broadcast:$port"
}

/** Node shutdown scheduled by the app (executed by a local alarm). */
data class ScheduledShutdown(
    val id: String,
    val profileId: String,
    val node: String,
    val plannedAt: Long,
    val fireAt: Long = plannedAt,
    val attempts: Int = 0
)
