package dev.vlad.pvecontrol.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.filled.MiscellaneousServices
import dev.vlad.pvecontrol.ui.components.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import dev.vlad.pvecontrol.ui.components.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.model.NodeConfig
import dev.vlad.pvecontrol.data.model.NodeDns
import dev.vlad.pvecontrol.data.model.NodeInterface
import dev.vlad.pvecontrol.data.model.NodeService
import dev.vlad.pvecontrol.data.model.NodeSubscription
import dev.vlad.pvecontrol.ui.components.ConfirmDialog
import dev.vlad.pvecontrol.ui.components.ErrorState
import dev.vlad.pvecontrol.ui.components.HeroCard
import dev.vlad.pvecontrol.ui.components.IconTile
import dev.vlad.pvecontrol.ui.components.LabeledValue
import dev.vlad.pvecontrol.ui.components.LoadingState
import dev.vlad.pvecontrol.ui.components.PveTopBar
import dev.vlad.pvecontrol.ui.components.SectionCard
import dev.vlad.pvecontrol.ui.components.SectionHeader
import dev.vlad.pvecontrol.ui.components.StatusBadge
import dev.vlad.pvecontrol.ui.formatUptime
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val ESSENTIAL_SERVICES = setOf("pveproxy", "pvedaemon", "pve-cluster")

private val SERVICE_TITLES = mapOf(
    "pveproxy" to "Веб-интерфейс Proxmox",
    "pvedaemon" to "API Proxmox",
    "pve-cluster" to "Кластер и конфигурация",
    "pvestatd" to "Сбор статистики",
    "pvescheduler" to "Планировщик задач",
    "pve-firewall" to "Firewall Proxmox",
    "proxmox-firewall" to "Firewall nftables",
    "pve-ha-crm" to "HA-менеджер",
    "pve-ha-lrm" to "HA-агент узла",
    "corosync" to "Синхронизация кластера",
    "sshd" to "SSH-сервер",
    "chrony" to "Синхронизация времени",
    "systemd-timesyncd" to "Синхронизация времени",
    "postfix" to "Почтовый агент",
    "cron" to "Планировщик cron",
    "lxcfs" to "Файловая система LXC",
    "spiceproxy" to "SPICE-прокси",
    "pve-lxc-syscalld" to "Служба LXC",
    "systemd-journald" to "Журнал systemd",
    "ksmtuned" to "Настройка KSM",
    "qmeventd" to "Мониторинг ВМ",
    "pvefw-logger" to "Журнал firewall",
    "pve-notify-worker" to "Уведомления"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodeSettingsScreen(
    session: SessionManager,
    nodeName: String,
    onBack: () -> Unit
) {
    val vm: NodeSettingsViewModel = viewModel(
        key = "node-settings-${session.profile?.id}-$nodeName",
        factory = vmFactory { NodeSettingsViewModel(session, nodeName) }
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    var showSystem by remember { mutableStateOf(false) }
    var showDns by remember { mutableStateOf(false) }
    var showTimezone by remember { mutableStateOf(false) }
    var addInterface by remember { mutableStateOf(false) }
    var editInterface by remember { mutableStateOf<NodeInterface?>(null) }
    var pendingDeleteInterface by remember { mutableStateOf<String?>(null) }
    var showSubscription by remember { mutableStateOf(false) }
    var confirmApply by remember { mutableStateOf(false) }
    var confirmRemoveSubscription by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.events.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            PveTopBar(
                title = "Настройки сервера",
                subtitle = nodeName,
                onBack = onBack,
                actions = {
                    IconButton(onClick = { vm.refresh() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.loading -> LoadingState(Modifier.padding(padding))

            state.error != null && state.status == null -> ErrorState(
                message = state.error!!,
                modifier = Modifier.padding(padding),
                onRetry = { vm.refresh() }
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { SettingsHero(nodeName, state) }

                item {
                    SectionHeader("Система")
                }
                item {
                    SystemCard(
                        config = state.config,
                        status = state.status,
                        saving = state.saving == "config",
                        onEdit = { showSystem = true }
                    )
                }

                item { SectionHeader("DNS и поиск") }
                item {
                    DnsCard(
                        dns = state.dns,
                        saving = state.saving == "dns",
                        onEdit = { showDns = true }
                    )
                }

                item { SectionHeader("Дата и время") }
                item {
                    TimeCard(
                        timezone = state.time?.timezone ?: "UTC",
                        serverTime = state.time?.time,
                        saving = state.saving == "time",
                        onEdit = { showTimezone = true }
                    )
                }

                item {
                    SectionHeader("Сеть", badge = state.network.size.toString())
                }
                item {
                    NetworkCard(
                        interfaces = state.network,
                        error = state.networkError,
                        saving = state.saving,
                        onAdd = { addInterface = true },
                        onEdit = { editInterface = it },
                        onApply = { confirmApply = true }
                    )
                }

                item {
                    SectionHeader("Службы", badge = state.services.size.toString())
                }
                item {
                    ServicesCard(
                        services = state.services,
                        error = state.servicesError,
                        busyService = state.serviceBusy,
                        onAction = { service, action -> vm.serviceAction(service, action) }
                    )
                }

                item { SectionHeader("Подписка") }
                item {
                    SubscriptionCard(
                        subscription = state.subscription,
                        error = state.subscriptionError,
                        saving = state.saving == "subscription",
                        onEdit = { showSubscription = true }
                    )
                }

                item {
                    Text(
                        "Изменения параметров узла применяются сразу. Сеть вступает в силу " +
                            "только после кнопки «Применить». Будьте осторожны: неверный " +
                            "адрес может прервать соединение с сервером.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }

    if (showSystem) {
        NodeSystemDialog(
            config = state.config,
            busy = state.saving == "config",
            onDismiss = { showSystem = false },
            onSave = { description, delay, ballooning, deleteDescription ->
                showSystem = false
                vm.saveConfig(description, delay, ballooning, deleteDescription)
            }
        )
    }

    if (showDns) {
        NodeDnsDialog(
            dns = state.dns,
            busy = state.saving == "dns",
            onDismiss = { showDns = false },
            onSave = { dns ->
                showDns = false
                vm.saveDns(dns)
            }
        )
    }

    if (showTimezone) {
        NodeTimezoneDialog(
            current = state.time?.timezone ?: "UTC",
            busy = state.saving == "time",
            onDismiss = { showTimezone = false },
            onSave = { timezone ->
                showTimezone = false
                vm.saveTimezone(timezone)
            }
        )
    }

    if (addInterface || editInterface != null) {
        val editing = editInterface
        NodeNetworkDialog(
            iface = editing,
            suggestedName = nextBridgeName(state.network),
            busy = state.saving == "network",
            onDismiss = {
                addInterface = false
                editInterface = null
            },
            onSave = { form ->
                addInterface = false
                editInterface = null
                vm.saveNetwork(editing, form)
            },
            onDelete = editing?.let {
                {
                    pendingDeleteInterface = it.iface
                    editInterface = null
                }
            }
        )
    }

    if (showSubscription) {
        NodeSubscriptionDialog(
            subscription = state.subscription,
            busy = state.saving == "subscription",
            onDismiss = { showSubscription = false },
            onSave = { key ->
                showSubscription = false
                vm.setSubscription(key)
            },
            onRemove = {
                showSubscription = false
                confirmRemoveSubscription = true
            }
        )
    }

    pendingDeleteInterface?.let { iface ->
        ConfirmDialog(
            title = "Удалить интерфейс?",
            text = "Интерфейс $iface будет удалён из конфигурации сети. " +
                "Изменения вступят в силу после применения настроек сети.",
            confirmLabel = "Удалить",
            destructive = true,
            onConfirm = {
                pendingDeleteInterface = null
                vm.deleteNetwork(iface)
            },
            onDismiss = { pendingDeleteInterface = null }
        )
    }

    if (confirmApply) {
        ConfirmDialog(
            title = "Применить настройки сети?",
            text = "Будет выполнена перезагрузка сетевой конфигурации узла. " +
                "Соединение с сервером может кратковременно прерваться.",
            confirmLabel = "Применить",
            onConfirm = {
                confirmApply = false
                vm.applyNetwork()
            },
            onDismiss = { confirmApply = false }
        )
    }

    if (confirmRemoveSubscription) {
        ConfirmDialog(
            title = "Удалить ключ подписки?",
            text = "Ключ подписки будет удалён с узла $nodeName. Репозитории Proxmox " +
                "перестанут получать обновления enterprise.",
            confirmLabel = "Удалить",
            destructive = true,
            onConfirm = {
                confirmRemoveSubscription = false
                vm.removeSubscription()
            },
            onDismiss = { confirmRemoveSubscription = false }
        )
    }
}

private fun nextBridgeName(interfaces: List<NodeInterface>): String {
    val used = interfaces.map { it.iface }.toSet()
    return generateSequence(0) { it + 1 }
        .map { "vmbr$it" }
        .first { it !in used }
}

private fun formatNodeTime(epoch: Long?, timezone: String): String? {
    if (epoch == null) return null
    return runCatching {
        Instant.ofEpochSecond(epoch)
            .atZone(ZoneId.of(timezone))
            .format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
    }.getOrNull()
}

@Composable
private fun SettingsHero(nodeName: String, state: NodeSettingsUiState) {
    HeroCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(
                Icons.Default.Settings,
                size = 40.dp,
                tint = Color.White,
                container = Color.White.copy(alpha = 0.08f)
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    nodeName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text(
                    "Настройки узла Proxmox",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        val pve = state.status?.pveVersion
            ?.substringAfter('/', "")
            ?.substringBefore('/')
            ?.takeIf { it.isNotBlank() }
            ?.let { "PVE $it" } ?: "PVE"
        val kernel = state.status?.kernelVersion?.takeIf { it.isNotBlank() }?.substringBefore('-')
        val uptime = "uptime ${formatUptime(state.status?.uptime ?: 0L)}"
        Text(
            listOfNotNull(pve, kernel, uptime).joinToString("   ·   "),
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
            ),
            color = Color.White.copy(alpha = 0.65f)
        )
        val description = state.config?.description
        if (!description.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.75f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SystemCard(
    config: NodeConfig?,
    status: dev.vlad.pvecontrol.data.model.NodeStatusInfo?,
    saving: Boolean,
    onEdit: () -> Unit
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.Settings, size = 40.dp)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Общие параметры",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Описание, автозапуск гостей, ballooning",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        LabeledValue("Описание", config?.description?.takeIf { it.isNotBlank() } ?: "не задано")
        LabeledValue(
            "Задержка старта",
            "${config?.startallOnbootDelay ?: 0} сек"
        )
        LabeledValue(
            "Цель ballooning",
            "${config?.ballooningTarget ?: 80} %"
        )
        status?.bootMode?.takeIf { it.isNotBlank() }?.let {
            LabeledValue("Режим загрузки", it + if (status.secureBoot) " · Secure Boot" else "")
        }
        status?.cpuModel?.takeIf { it.isNotBlank() }?.let {
            LabeledValue(
                "Процессор",
                buildString {
                    append(it)
                    status.cores?.let { cores ->
                        append(" · ")
                        append(cores)
                        append(" ядер")
                    }
                }
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onEdit,
            enabled = !saving,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Settings, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Изменить систему")
        }
    }
}

@Composable
private fun DnsCard(
    dns: NodeDns?,
    saving: Boolean,
    onEdit: () -> Unit
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.Dns, size = 40.dp)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Серверы имён",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "resolv.conf узла и домен поиска",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        val servers = dns?.servers.orEmpty()
        if (servers.isEmpty()) {
            Text(
                "DNS-серверы не заданы",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            servers.forEachIndexed { index, server ->
                LabeledValue("DNS ${index + 1}", server)
            }
        }
        LabeledValue(
            "Домен поиска",
            dns?.search?.takeIf { it.isNotBlank() } ?: "не задан"
        )
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onEdit,
            enabled = !saving,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Dns, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Изменить DNS")
        }
    }
}

@Composable
private fun TimeCard(
    timezone: String,
    serverTime: Long?,
    saving: Boolean,
    onEdit: () -> Unit
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.Schedule, size = 40.dp)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    timezone,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Часовой пояс узла",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        formatNodeTime(serverTime, timezone)?.let {
            Spacer(Modifier.height(10.dp))
            LabeledValue("Время сервера", it)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onEdit,
            enabled = !saving,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Schedule, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Изменить часовой пояс")
        }
    }
}

@Composable
private fun NetworkCard(
    interfaces: List<NodeInterface>,
    error: String?,
    saving: String?,
    onAdd: () -> Unit,
    onEdit: (NodeInterface) -> Unit,
    onApply: () -> Unit
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.SettingsEthernet, size = 40.dp)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Сетевые интерфейсы",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Bridge, физические интерфейсы и VLAN",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        Spacer(Modifier.height(8.dp))
        if (interfaces.isEmpty() && error == null) {
            Text(
                "Интерфейсы не найдены",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            interfaces.forEachIndexed { index, iface ->
                if (index > 0) HorizontalDivider()
                NetworkRow(iface) { onEdit(iface) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onAdd,
                enabled = saving == null,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text("Bridge")
            }
            OutlinedButton(
                onClick = onApply,
                enabled = saving == null || saving == "apply",
                modifier = Modifier.weight(1f)
            ) {
                if (saving == "apply") {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Sync, contentDescription = null)
                }
                Spacer(Modifier.size(6.dp))
                Text("Применить")
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Изменения сети применяются только после «Применить».",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun NetworkRow(iface: NodeInterface, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(
                        if (iface.active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline,
                        CircleShape
                    )
            )
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        iface.iface,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        iface.typeTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val details = buildList {
                    iface.displayCidr?.takeIf { it.isNotBlank() }?.let { add(it) }
                    iface.gateway?.takeIf { it.isNotBlank() }?.let { add("gw $it") }
                    if (iface.isBridge) {
                        iface.bridgePorts?.takeIf { it.isNotBlank() }?.let { add("порты: $it") }
                    }
                    if (iface.vlanId != null) add("VLAN ${iface.vlanId}")
                }
                if (details.isNotEmpty()) {
                    Text(
                        details.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!iface.autostart) {
                    Text(
                        "без автозапуска",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ServicesCard(
    services: List<NodeService>,
    error: String?,
    busyService: String?,
    onAction: (service: String, action: String) -> Unit
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.MiscellaneousServices, size = 40.dp)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Системные службы",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Запуск, остановка и перезапуск",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        Spacer(Modifier.height(6.dp))
        if (services.isEmpty() && error == null) {
            Text(
                "Службы не найдены",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            services.forEachIndexed { index, service ->
                if (index > 0) HorizontalDivider()
                ServiceRow(
                    service = service,
                    busy = busyService == service.service,
                    anyBusy = busyService != null,
                    onAction = { action -> onAction(service.service, action) }
                )
            }
        }
    }
}

@Composable
private fun ServiceRow(
    service: NodeService,
    busy: Boolean,
    anyBusy: Boolean,
    onAction: (String) -> Unit
) {
    var menu by remember(service.service) { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                SERVICE_TITLES[service.service] ?: service.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                service.service,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        StatusBadge(
            status = if (service.active) "running" else "stopped",
            label = if (service.active) "работает" else "остановлена"
        )
        Box {
            if (busy) {
                CircularProgressIndicator(
                    Modifier
                        .padding(horizontal = 14.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp
                )
            } else {
                IconButton(onClick = { menu = true }, enabled = !anyBusy) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "Действия",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Запустить") },
                    leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                    enabled = !service.active,
                    onClick = {
                        menu = false
                        onAction("start")
                    }
                )
                DropdownMenuItem(
                    text = { Text("Перезапустить") },
                    leadingIcon = { Icon(Icons.Default.RestartAlt, contentDescription = null) },
                    enabled = service.active,
                    onClick = {
                        menu = false
                        onAction("restart")
                    }
                )
                DropdownMenuItem(
                    text = { Text("Остановить") },
                    leadingIcon = { Icon(Icons.Default.Stop, contentDescription = null) },
                    enabled = service.active && service.service !in ESSENTIAL_SERVICES,
                    onClick = {
                        menu = false
                        onAction("stop")
                    }
                )
            }
        }
    }
}

@Composable
private fun SubscriptionCard(
    subscription: NodeSubscription?,
    error: String?,
    saving: Boolean,
    onEdit: () -> Unit
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.WorkspacePremium, size = 40.dp)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Подписка Proxmox",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Статус и ключ поддержки",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (subscription != null) {
                StatusBadge(
                    status = when {
                        subscription.active -> "online"
                        subscription.status == "notfound" -> "offline"
                        else -> "paused"
                    },
                    label = subscription.statusTitle
                )
            }
        }
        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        val sub = subscription
        if (sub != null) {
            Spacer(Modifier.height(10.dp))
            sub.productName?.takeIf { it.isNotBlank() }?.let {
                LabeledValue("Продукт", it)
            }
            sub.levelTitle?.takeIf { it.isNotBlank() }?.let {
                LabeledValue("Уровень", it)
            }
            sub.nextDueDate?.takeIf { it.isNotBlank() }?.let {
                LabeledValue("Следующий платёж", it)
            }
            sub.sockets?.let {
                LabeledValue("Сокетов", it.toString())
            }
            if (sub.installed) {
                LabeledValue("Ключ", maskSubscriptionKey(sub.key.orEmpty()))
                sub.message?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    "Ключ подписки не установлен. Репозитории enterprise недоступны.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onEdit,
            enabled = !saving,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.WorkspacePremium, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(
                if (subscription?.installed == true) "Изменить ключ" else "Добавить ключ"
            )
        }
    }
}

private fun maskSubscriptionKey(key: String): String {
    if (key.length <= 8) return key
    return key.take(5) + "…" + key.takeLast(4)
}
