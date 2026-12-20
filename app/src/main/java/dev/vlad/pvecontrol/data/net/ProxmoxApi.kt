package dev.vlad.pvecontrol.data.net

import dev.vlad.pvecontrol.data.model.ApplianceTemplate
import dev.vlad.pvecontrol.data.model.AptUpdate
import dev.vlad.pvecontrol.data.model.ClusterResource
import dev.vlad.pvecontrol.data.model.Guest
import dev.vlad.pvecontrol.data.model.GuestStatus
import dev.vlad.pvecontrol.data.model.NodeConfig
import dev.vlad.pvecontrol.data.model.NodeDns
import dev.vlad.pvecontrol.data.model.NodeInterface
import dev.vlad.pvecontrol.data.model.NodeService
import dev.vlad.pvecontrol.data.model.NodeStatusInfo
import dev.vlad.pvecontrol.data.model.NodeSubscription
import dev.vlad.pvecontrol.data.model.NodeTimeInfo
import dev.vlad.pvecontrol.data.model.PveNode
import dev.vlad.pvecontrol.data.model.PveTask
import dev.vlad.pvecontrol.data.model.PveVersion
import dev.vlad.pvecontrol.data.model.Snapshot
import dev.vlad.pvecontrol.data.model.Storage
import dev.vlad.pvecontrol.data.model.StorageContent
import kotlinx.coroutines.delay
import kotlinx.serialization.json.contentOrNull
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** Hidden node shell session (POST /nodes/{node}/termproxy). */
data class TermProxySession(
    val port: Int,
    val ticket: String,
    val upid: String,
    val user: String
)

/** High-level Proxmox VE API methods. */
class ProxmoxApi(val client: ProxmoxClient) {

    private fun guestPath(node: String, type: String, vmid: Int) = "/nodes/$node/$type/$vmid"

    suspend fun version(): PveVersion {
        val o = client.get("/version").obj()
        return PveVersion(
            version = o.str("version"),
            release = o.str("release"),
            repoid = o.str("repoid")
        )
    }

    suspend fun nodes(): List<PveNode> = client.get("/nodes").arr().mapNotNull { el ->
        val o = el.obj()
        val name = o.str("node") ?: return@mapNotNull null
        PveNode(
            node = name,
            status = o.str("status") ?: "unknown",
            cpu = o.num("cpu") ?: 0.0,
            maxCpu = o.int("maxcpu") ?: 0,
            mem = o.long("mem") ?: 0L,
            maxMem = o.long("maxmem") ?: 0L,
            disk = o.long("disk") ?: 0L,
            maxDisk = o.long("maxdisk") ?: 0L,
            uptime = o.long("uptime") ?: 0L,
            level = o.str("level"),
            sslFingerprint = o.str("ssl_fingerprint")
        )
    }

    suspend fun clusterResources(): List<ClusterResource> =
        client.get("/cluster/resources", mapOf("type" to "vm")).arr().mapNotNull { el ->
            val o = el.obj()
            val id = o.str("id") ?: return@mapNotNull null
            ClusterResource(
                id = id,
                node = o.str("node") ?: "",
                type = o.str("type") ?: "",
                vmid = o.int("vmid"),
                name = o.str("name"),
                status = o.str("status"),
                cpu = o.num("cpu") ?: 0.0,
                maxCpu = o.int("maxcpu") ?: 0,
                mem = o.long("mem") ?: 0L,
                maxMem = o.long("maxmem") ?: 0L,
                disk = o.long("disk") ?: 0L,
                maxDisk = o.long("maxdisk") ?: 0L,
                uptime = o.long("uptime") ?: 0L,
                template = o.bool("template") ?: false,
                tags = o.str("tags")
            )
        }

    suspend fun guests(node: String, type: String): List<Guest> =
        client.get("/nodes/$node/$type").arr().mapNotNull { el ->
            val o = el.obj()
            val vmid = o.int("vmid") ?: return@mapNotNull null
            Guest(
                node = node,
                type = type,
                vmid = vmid,
                name = o.str("name") ?: o.str("hostname") ?: "$type-$vmid",
                status = o.str("status") ?: "unknown",
                cpu = o.num("cpu") ?: 0.0,
                maxCpu = o.int("maxcpu") ?: o.int("cpus") ?: 0,
                mem = o.long("mem") ?: 0L,
                maxMem = o.long("maxmem") ?: 0L,
                disk = o.long("disk") ?: 0L,
                maxDisk = o.long("maxdisk") ?: 0L,
                uptime = o.long("uptime") ?: 0L,
                template = o.bool("template") ?: false,
                tags = o.str("tags")
            )
        }

    suspend fun guestStatus(node: String, type: String, vmid: Int): GuestStatus {
        val o = client.get("${guestPath(node, type, vmid)}/status/current").obj()
        return GuestStatus(
            status = o.str("status") ?: "unknown",
            name = o.str("name") ?: o.str("hostname"),
            cpu = o.num("cpu") ?: 0.0,
            maxCpu = o.int("cpus") ?: o.int("maxcpu") ?: 0,
            mem = o.long("mem") ?: 0L,
            maxMem = o.long("maxmem") ?: 0L,
            disk = o.long("disk") ?: 0L,
            maxDisk = o.long("maxdisk") ?: 0L,
            uptime = o.long("uptime") ?: 0L,
            netIn = o.long("netin") ?: 0L,
            netOut = o.long("netout") ?: 0L,
            pid = o.long("pid"),
            lock = o.str("lock"),
            haState = o.str("hastate"),
            qmpStatus = o.str("qmpstatus"),
            template = o.bool("template") ?: false
        )
    }

    suspend fun guestConfig(node: String, type: String, vmid: Int): Map<String, String> =
        guestConfigRaw(node, type, vmid)
            .toSortedMap()
            .mapValues { it.value }

    /** Raw guest configuration values (key -> string). */
    suspend fun guestConfigRaw(node: String, type: String, vmid: Int): Map<String, String> =
        client.get("${guestPath(node, type, vmid)}/config").obj()
            .entries
            .associate { it.key to it.value.displayValue() }

    /** Updates guest parameters via PUT .../config. */
    suspend fun updateGuestConfig(
        node: String,
        type: String,
        vmid: Int,
        form: Map<String, String>,
        delete: List<String> = emptyList()
    ): String? {
        val body = buildMap {
            putAll(form)
            if (delete.isNotEmpty()) put("delete", delete.joinToString(","))
        }
        return resultString(client.put("${guestPath(node, type, vmid)}/config", body))
    }

    /** Resizes a disk. The size is a string such as "40G". */
    suspend fun resizeDisk(
        node: String,
        type: String,
        vmid: Int,
        disk: String,
        size: String
    ): String? = resultString(
        client.put(
            "${guestPath(node, type, vmid)}/resize",
            mapOf("disk" to disk, "size" to size)
        )
    )

    /** Clones a VM or container. */
    suspend fun cloneGuest(
        node: String,
        type: String,
        vmid: Int,
        newId: Int,
        name: String,
        full: Boolean
    ): String? {
        val form = mutableMapOf(
            "newid" to newId.toString(),
            "full" to if (full) "1" else "0"
        )
        if (name.isNotBlank()) {
            form[if (type == "qemu") "name" else "hostname"] = name
        }
        return resultString(client.post("${guestPath(node, type, vmid)}/clone", form))
    }

    /** Migrates to another node. A running guest is moved live (VM) or with a restart (CT). */
    suspend fun migrateGuest(
        node: String,
        type: String,
        vmid: Int,
        target: String,
        live: Boolean
    ): String? {
        val form = mutableMapOf("target" to target)
        if (live) {
            if (type == "qemu") form["online"] = "1" else form["restart"] = "1"
        }
        return resultString(client.post("${guestPath(node, type, vmid)}/migrate", form))
    }

    /** Guest backup (vzdump) to the selected storage. */
    suspend fun backupGuest(
        node: String,
        vmid: Int,
        storage: String,
        mode: String,
        compress: Boolean
    ): String? = resultString(
        client.post(
            "/nodes/$node/vzdump",
            mapOf(
                "vmid" to vmid.toString(),
                "storage" to storage,
                "mode" to mode,
                "compress" to if (compress) "zstd" else "0"
            )
        )
    )

    /** Next free VMID (GET /cluster/nextid). */
    suspend fun nextId(): Int? = client.get("/cluster/nextid").textOrNull()?.toIntOrNull()

    /** Storage content: container templates (vztmpl) or ISO images (iso). */
    suspend fun storageContent(
        node: String,
        storage: String,
        content: String
    ): List<StorageContent> =
        client.get(
            "/nodes/$node/storage/${storage.ifaceEncoded()}/content",
            mapOf("content" to content)
        ).arr().mapNotNull { el ->
            val o = el.obj()
            val volid = o.str("volid") ?: return@mapNotNull null
            StorageContent(
                volid = volid,
                storage = storage,
                content = o.str("content") ?: content,
                format = o.str("format"),
                size = o.long("size") ?: 0L
            )
        }.sortedBy { it.volid }

    /** Catalog of available LXC templates (GET /nodes/{node}/aplinfo). */
    suspend fun aplinfo(node: String): List<ApplianceTemplate> =
        client.get("/nodes/$node/aplinfo").arr().mapNotNull { el ->
            val o = el.obj()
            val template = o.str("template") ?: return@mapNotNull null
            ApplianceTemplate(
                template = template,
                packageName = o.str("package") ?: template,
                version = o.str("version"),
                os = o.str("os"),
                architecture = o.str("architecture"),
                section = o.str("section"),
                headline = o.str("headline"),
                description = o.str("description"),
                infopage = o.str("infopage")
            )
        }

    /** Downloads an LXC template from the Proxmox catalog (POST /nodes/{node}/aplinfo). Returns the UPID. */
    suspend fun downloadAppliance(
        node: String,
        storage: String,
        template: String
    ): String? = resultString(
        client.post(
            "/nodes/$node/aplinfo",
            mapOf("storage" to storage, "template" to template)
        )
    )

    /**
     * Downloads a file from a URL into node storage (POST .../storage/{storage}/download-url).
     * content: iso - ISO image, vztmpl - container template, import - VM disk image.
     * Returns the task UPID.
     */
    suspend fun downloadUrl(
        node: String,
        storage: String,
        content: String,
        url: String,
        filename: String,
        checksum: String? = null,
        checksumAlgorithm: String? = null,
        verifyCertificates: Boolean = true
    ): String? {
        val form = buildMap {
            put("content", content)
            put("url", url)
            put("filename", filename)
            put("verify-certificates", if (verifyCertificates) "1" else "0")
            if (!checksum.isNullOrBlank()) {
                put("checksum", checksum)
                checksumAlgorithm?.takeIf { it.isNotBlank() }?.let {
                    put("checksum-algorithm", it)
                }
            }
        }
        return resultString(
            client.post(
                "/nodes/$node/storage/${storage.ifaceEncoded()}/download-url",
                form
            )
        )
    }

    /** Creates an LXC container (POST /nodes/{node}/lxc). Returns the task UPID. */
    suspend fun createLxc(
        node: String,
        vmid: Int,
        template: String,
        hostname: String,
        cores: Int,
        memory: Int,
        swap: Int,
        rootfsStorage: String,
        rootfsSizeGb: Int,
        bridge: String,
        dhcp: Boolean,
        ipCidr: String,
        gateway: String,
        password: String,
        unprivileged: Boolean,
        start: Boolean
    ): String? {
        val form = buildMap {
            put("vmid", vmid.toString())
            put("ostemplate", template)
            put("hostname", hostname)
            put("cores", cores.toString())
            put("memory", memory.toString())
            put("swap", swap.toString())
            put("rootfs", "$rootfsStorage:$rootfsSizeGb")
            put("unprivileged", if (unprivileged) "1" else "0")
            put("start", if (start) "1" else "0")
            if (password.isNotBlank()) put("password", password)
            if (bridge.isNotBlank()) {
                val net = buildString {
                    append("name=eth0,bridge=")
                    append(bridge)
                    if (dhcp) {
                        append(",ip=dhcp")
                    } else {
                        append(",ip=")
                        append(ipCidr)
                        if (gateway.isNotBlank()) {
                            append(",gw=")
                            append(gateway)
                        }
                    }
                }
                put("net0", net)
            }
        }
        return resultString(client.post("/nodes/$node/lxc", form))
    }

    /** Creates a virtual machine (POST /nodes/{node}/qemu). Returns the task UPID. */
    suspend fun createVm(
        node: String,
        vmid: Int,
        name: String,
        cores: Int,
        memory: Int,
        ostype: String,
        diskStorage: String,
        diskSizeGb: Int,
        iso: String?,
        bridge: String,
        agent: Boolean,
        start: Boolean
    ): String? {
        val form = buildMap {
            put("vmid", vmid.toString())
            put("name", name)
            put("cores", cores.toString())
            put("sockets", "1")
            put("memory", memory.toString())
            put("ostype", ostype)
            put("scsihw", "virtio-scsi-pci")
            put("scsi0", "$diskStorage:$diskSizeGb")
            put("agent", if (agent) "1" else "0")
            if (!iso.isNullOrBlank()) {
                put("ide2", "$iso,media=cdrom")
                put("boot", "order=ide2;scsi0")
            } else {
                put("boot", "order=scsi0")
            }
            if (bridge.isNotBlank()) {
                put("net0", "model=virtio,bridge=$bridge")
            }
            put("start", if (start) "1" else "0")
        }
        return resultString(client.post("/nodes/$node/qemu", form))
    }

    /** Deletes a guest along with unused disks. */
    suspend fun deleteGuest(node: String, type: String, vmid: Int): String? {
        val query = buildMap {
            put("purge", "1")
            if (type == "qemu") put("destroy-unreferenced-disks", "1")
        }
        return resultString(client.delete(guestPath(node, type, vmid), query))
    }

    /**
     * Proxmox node power management.
     * command: shutdown - graceful shutdown, reboot - restart, stop - hard stop.
     */
    suspend fun nodeStatus(node: String, command: String): String? =
        resultString(client.post("/nodes/$node/status", mapOf("command" to command)))

    // ---- Proxmox node settings ----

    /** Detailed node information: PVE version, kernel, boot mode. */
    suspend fun nodeStatusInfo(node: String): NodeStatusInfo {
        val o = client.get("/nodes/$node/status").obj()
        val boot = o["boot-info"].obj()
        val cpuInfo = o["cpuinfo"].obj()
        return NodeStatusInfo(
            pveVersion = o.str("pveversion"),
            kernelVersion = o.str("kversion"),
            bootMode = boot.str("mode"),
            secureBoot = boot.bool("secureboot") ?: false,
            uptime = o.long("uptime") ?: 0L,
            cpuModel = cpuInfo.str("model"),
            sockets = cpuInfo.int("sockets"),
            cores = cpuInfo.int("cores")
        )
    }

    /** Packages with available updates on the node (APT cache). */
    suspend fun aptUpdates(node: String): List<AptUpdate> =
        client.get("/nodes/$node/apt/update").arr().mapNotNull { el ->
            val o = el.obj()
            val pkg = o.str("Package") ?: return@mapNotNull null
            AptUpdate(
                pkg = pkg,
                title = o.str("Title"),
                description = o.str("Description"),
                version = o.str("Version"),
                oldVersion = o.str("OldVersion"),
                origin = o.str("Origin"),
                section = o.str("Section"),
                priority = o.str("Priority")
            )
        }

    /** Runs apt-get update on the node and returns the task UPID. */
    suspend fun aptRefresh(node: String): String? =
        resultString(client.post("/nodes/$node/apt/update", mapOf("quiet" to "1")))

    /**
     * Creates a termproxy session for the node. With root@pam and a password,
     * this provides a full root shell session that the app uses for
     * automatic package upgrades without showing a terminal to the user.
     */
    suspend fun createTermProxy(node: String, cmd: String = "login"): TermProxySession {
        val o = client.post("/nodes/$node/termproxy", mapOf("cmd" to cmd)).obj()
        return TermProxySession(
            port = o.int("port") ?: throw PveException("Сервер не вернул порт консоли"),
            ticket = o.str("ticket") ?: throw PveException("Сервер не вернул ticket консоли"),
            upid = o.str("upid").orEmpty(),
            user = o.str("user") ?: throw PveException("Сервер не вернул пользователя консоли")
        )
    }

    /** Opens a WebSocket to the created termproxy session. */
    fun openTermWebSocket(
        node: String,
        session: TermProxySession,
        listener: WebSocketListener
    ): WebSocket = client.openWebSocket(
        path = "/nodes/$node/vncwebsocket",
        query = mapOf(
            "port" to session.port.toString(),
            "vncticket" to session.ticket
        ),
        listener = listener
    )

    /** Waits for a Proxmox task to finish and checks its result. */
    suspend fun awaitTask(
        node: String,
        upid: String,
        timeoutMs: Long = 180_000,
        intervalMs: Long = 1_000
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val o = client.get("/nodes/$node/tasks/${upid.urlEncoded()}/status").obj()
            if (o.str("status") == "stopped") {
                val exit = o.str("exitstatus")
                if (exit != null && exit != "OK") {
                    throw PveException("Задача завершилась с ошибкой: $exit")
                }
                return
            }
            delay(intervalMs)
        }
        throw PveException("Не дождались завершения задачи на сервере")
    }

    /** Node configuration: description, startup delay, ballooning. */
    suspend fun nodeConfig(node: String): NodeConfig {
        val o = client.get("/nodes/$node/config").obj()
        return NodeConfig(
            description = o.str("description"),
            startallOnbootDelay = o.int("startall-onboot-delay"),
            ballooningTarget = o.int("ballooning-target"),
            digest = o.str("digest"),
            wakeOnLanMac = o.str("wakeonlan")
        )
    }

    suspend fun updateNodeConfig(
        node: String,
        description: String,
        startallOnbootDelay: Int,
        ballooningTarget: Int,
        deleteDescription: Boolean = false,
        digest: String? = null
    ): String? {
        val form = mutableMapOf(
            "startall-onboot-delay" to startallOnbootDelay.toString(),
            "ballooning-target" to ballooningTarget.toString()
        )
        if (description.isNotBlank()) {
            form["description"] = description
        } else if (deleteDescription) {
            form["delete"] = "description"
        }
        if (!digest.isNullOrBlank()) form["digest"] = digest
        return resultString(client.put("/nodes/$node/config", form))
    }

    suspend fun nodeDns(node: String): NodeDns {
        val o = client.get("/nodes/$node/dns").obj()
        return NodeDns(
            dns1 = o.str("dns1"),
            dns2 = o.str("dns2"),
            dns3 = o.str("dns3"),
            search = o.str("search")
        )
    }

    /** Saves DNS settings. Empty servers are not sent. */
    suspend fun updateNodeDns(node: String, dns: NodeDns): String? {
        val form = buildMap {
            dns.search?.takeIf { it.isNotBlank() }?.let { put("search", it) }
            dns.dns1?.takeIf { it.isNotBlank() }?.let { put("dns1", it) }
            dns.dns2?.takeIf { it.isNotBlank() }?.let { put("dns2", it) }
            dns.dns3?.takeIf { it.isNotBlank() }?.let { put("dns3", it) }
            if (isEmpty()) put("search", dns.search.orEmpty())
        }
        return resultString(client.put("/nodes/$node/dns", form))
    }

    suspend fun nodeTime(node: String): NodeTimeInfo {
        val o = client.get("/nodes/$node/time").obj()
        return NodeTimeInfo(
            timezone = o.str("timezone") ?: "UTC",
            time = o.long("time"),
            localtime = o.long("localtime")
        )
    }

    suspend fun updateNodeTimezone(node: String, timezone: String): String? =
        resultString(client.put("/nodes/$node/time", mapOf("timezone" to timezone)))

    suspend fun nodeNetwork(node: String): List<NodeInterface> =
        client.get("/nodes/$node/network").arr().mapNotNull { el ->
            val o = el.obj()
            val iface = o.str("iface") ?: return@mapNotNull null
            NodeInterface(
                iface = iface,
                type = o.str("type") ?: "unknown",
                active = o.bool("active") ?: false,
                exists = o.bool("exists") ?: true,
                method = o.str("method"),
                address = o.str("address"),
                netmask = o.str("netmask"),
                cidr = o.str("cidr"),
                gateway = o.str("gateway"),
                bridgePorts = o.str("bridge_ports"),
                bridgeVlanAware = o.bool("bridge_vlan_aware") ?: false,
                bridgeVids = o.str("bridge_vids"),
                mtu = o.int("mtu"),
                comments = o.str("comments"),
                autostart = o.bool("autostart") ?: false,
                vlanId = o.int("vlan-id") ?: o.int("vlan_id"),
                vlanRawDevice = o.str("vlan-raw-device") ?: o.str("vlan_raw_device"),
                slaves = o.str("slaves")
            )
        }.sortedWith(compareBy<NodeInterface> { it.iface.startsWith("vmbr").not() }.thenBy { it.iface })

    suspend fun createNodeInterface(node: String, form: Map<String, String>): String? =
        resultString(client.post("/nodes/$node/network", form))

    suspend fun updateNodeInterface(node: String, iface: String, form: Map<String, String>): String? =
        resultString(client.put("/nodes/$node/network/${iface.ifaceEncoded()}", form))

    suspend fun deleteNodeInterface(node: String, iface: String) {
        client.delete("/nodes/$node/network/${iface.ifaceEncoded()}")
    }

    /** Applies network changes (ifreload). */
    suspend fun applyNodeNetwork(node: String): String? =
        resultString(client.put("/nodes/$node/network"))

    suspend fun nodeServices(node: String): List<NodeService> =
        client.get("/nodes/$node/services").arr().mapNotNull { el ->
            val o = el.obj()
            val service = o.str("service") ?: return@mapNotNull null
            NodeService(
                service = service,
                name = o.str("name") ?: service,
                desc = o.str("desc"),
                state = o.str("state"),
                activeState = o.str("active-state"),
                unitState = o.str("unit-state")
            )
        }

    /** Service action: start, stop, restart, reload. */
    suspend fun nodeServiceAction(node: String, service: String, action: String): String? =
        resultString(
            client.post("/nodes/$node/services/${service.ifaceEncoded()}/${action.ifaceEncoded()}")
        )

    suspend fun nodeSubscription(node: String): NodeSubscription {
        val o = client.get("/nodes/$node/subscription").obj()
        return NodeSubscription(
            status = o.str("status") ?: "notfound",
            key = o.str("key"),
            level = o.str("level"),
            message = o.str("message"),
            productName = o.str("productname"),
            serverId = o.str("serverid"),
            nextDueDate = o.str("nextduedate"),
            sockets = o.int("sockets")
        )
    }

    suspend fun setNodeSubscription(node: String, key: String): String? =
        resultString(client.put("/nodes/$node/subscription", mapOf("key" to key)))

    suspend fun removeNodeSubscription(node: String) {
        client.delete("/nodes/$node/subscription")
    }

    suspend fun guestAction(node: String, type: String, vmid: Int, action: String): String? {
        val result = client.post("${guestPath(node, type, vmid)}/status/$action")
        return (result as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
    }

    suspend fun snapshots(node: String, type: String, vmid: Int): List<Snapshot> =
        client.get("${guestPath(node, type, vmid)}/snapshot").arr()
            .mapNotNull { el ->
                val o = el.obj()
                val name = o.str("name") ?: return@mapNotNull null
                if (name == "current") return@mapNotNull null
                Snapshot(
                    name = name,
                    description = o.str("description").orEmpty(),
                    snaptime = o.long("snaptime"),
                    parent = o.str("parent")
                )
            }
            .sortedByDescending { it.snaptime ?: 0L }

    suspend fun createSnapshot(
        node: String,
        type: String,
        vmid: Int,
        name: String,
        description: String,
        withRam: Boolean
    ): String? {
        val form = mutableMapOf(
            "snapname" to name,
            "description" to description
        )
        if (withRam && type == "qemu") form["vmstate"] = "1"
        val result = client.post("${guestPath(node, type, vmid)}/snapshot", form)
        return (result as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
    }

    suspend fun rollbackSnapshot(node: String, type: String, vmid: Int, name: String): String? {
        val result = client.post("${guestPath(node, type, vmid)}/snapshot/${name.urlEncoded()}/rollback")
        return (result as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
    }

    suspend fun deleteSnapshot(
        node: String,
        type: String,
        vmid: Int,
        name: String,
        force: Boolean = true
    ) {
        client.delete(
            "${guestPath(node, type, vmid)}/snapshot/${name.urlEncoded()}" +
                if (force) "?force=1" else ""
        )
    }

    suspend fun storages(node: String): List<Storage> =
        client.get("/nodes/$node/storage").arr().mapNotNull { el ->
            val o = el.obj()
            val name = o.str("storage") ?: return@mapNotNull null
            Storage(
                storage = name,
                type = o.str("type") ?: "",
                content = o.str("content").orEmpty(),
                active = o.bool("active") ?: false,
                shared = o.bool("shared") ?: false,
                used = o.long("used") ?: 0L,
                total = o.long("total") ?: 0L,
                avail = o.long("avail") ?: 0L
            )
        }

    suspend fun tasks(node: String, limit: Int = 40): List<PveTask> =
        client.get("/nodes/$node/tasks", mapOf("limit" to limit.toString(), "start" to "0")).arr()
            .mapNotNull { el ->
                val o = el.obj()
                val upid = o.str("upid") ?: return@mapNotNull null
                PveTask(
                    upid = upid,
                    node = o.str("node") ?: node,
                    type = o.str("type") ?: "",
                    status = o.str("status"),
                    startTime = o.long("starttime") ?: 0L,
                    endTime = o.long("endtime"),
                    user = o.str("user"),
                    id = o.str("id")
                )
            }

    private fun resultString(element: kotlinx.serialization.json.JsonElement): String? =
        element.textOrNull()

    private fun String.urlEncoded(): String =
        java.net.URLEncoder.encode(this, "UTF-8").replace("+", "%20")

    private fun String.ifaceEncoded(): String =
        java.net.URLEncoder.encode(this, "UTF-8").replace("+", "%20")
}

private fun kotlinx.serialization.json.JsonElement.textOrNull(): String? =
    (this as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
