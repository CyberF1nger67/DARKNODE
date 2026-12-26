package dev.vlad.pvecontrol.ui.screens

import android.app.Application
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdateAlt
import dev.vlad.pvecontrol.ui.components.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import dev.vlad.pvecontrol.ui.components.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import dev.vlad.pvecontrol.ui.components.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.ShutdownStore
import dev.vlad.pvecontrol.data.shutdown.ShutdownScheduler
import dev.vlad.pvecontrol.data.model.ClusterResource
import dev.vlad.pvecontrol.data.model.PveNode
import dev.vlad.pvecontrol.ui.components.ErrorState
import dev.vlad.pvecontrol.ui.components.HeroCard
import dev.vlad.pvecontrol.ui.components.IconTile
import dev.vlad.pvecontrol.ui.components.LoadingState
import dev.vlad.pvecontrol.ui.components.PveTopBar
import dev.vlad.pvecontrol.ui.components.RunningColor
import dev.vlad.pvecontrol.ui.components.SectionCard
import dev.vlad.pvecontrol.ui.components.SectionHeader
import dev.vlad.pvecontrol.ui.components.StatusBadge
import dev.vlad.pvecontrol.ui.components.UsageBar
import dev.vlad.pvecontrol.ui.formatBytes
import dev.vlad.pvecontrol.ui.formatDate
import dev.vlad.pvecontrol.ui.formatUptime
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    session: SessionManager,
    shutdowns: ShutdownStore,
    onOpenNode: (String) -> Unit,
    onOpenUpdates: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val vm: DashboardViewModel = viewModel(
        key = "dashboard-${session.profile?.id}",
        factory = vmFactory { DashboardViewModel(session) }
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val shutdownVm: ShutdownScheduleViewModel = viewModel(
        key = "shutdown-${session.profile?.id}",
        factory = vmFactory {
            ShutdownScheduleViewModel(context.applicationContext as Application, session, shutdowns)
        }
    )
    val shutdownState by shutdownVm.state.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }
    var selectedPowerNode by rememberSaveable { mutableStateOf<String?>(null) }
    var powerAction by remember { mutableStateOf<NodePowerAction?>(null) }
    var scheduleNode by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.events.collect { snackbar.showSnackbar(it) }
    }

    LaunchedEffect(Unit) {
        shutdownVm.events.collect { snackbar.showSnackbar(it) }
    }

    // The dashboard refreshes cluster metrics automatically while it is open.
    LaunchedEffect(Unit) {
        vm.poll()
        while (true) {
            delay(8_000)
            vm.poll()
        }
    }

    LaunchedEffect(state.busyNode) {
        if (state.busyNode == null) powerAction = null
    }

    val onlineNodes = state.nodes.filter { it.online }
    val vms = state.resources.filter { it.type == "qemu" }
    val cts = state.resources.filter { it.type == "lxc" }
    val runningVms = vms.count { it.status == "running" }
    val runningCts = cts.count { it.status == "running" }

    val totalMem = onlineNodes.sumOf { it.mem }
    val totalMaxMem = onlineNodes.sumOf { it.maxMem }
    val totalDisk = onlineNodes.sumOf { it.disk }
    val totalMaxDisk = onlineNodes.sumOf { it.maxDisk }
    val avgCpu = if (onlineNodes.isEmpty()) 0.0 else onlineNodes.sumOf { it.cpu } / onlineNodes.size

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            PveTopBar(
                title = state.profile?.name ?: "Кластер",
                subtitle = buildString {
                    val p = state.profile
                    if (p != null) {
                        append(p.fullUser)
                        append(" · ")
                        append(
                            if (p.host.startsWith("http://", ignoreCase = true)) "HTTP"
                            else "HTTPS"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { vm.refresh() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                    }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Меню")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Обновить") },
                            leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                vm.refresh()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Оформление и уведомления") },
                            leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onOpenSettings()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Сменить сервер") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                vm.logout()
                                onLogout()
                            }
                        )
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.loading -> LoadingState(Modifier.padding(padding))

            state.error != null && state.nodes.isEmpty() -> ErrorState(
                message = state.error!!,
                modifier = Modifier.padding(padding),
                onRetry = { vm.refresh() },
                onSecondary = {
                    vm.logout()
                    onLogout()
                },
                secondaryLabel = "Сменить сервер"
            )

            else -> PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = { vm.refresh() },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.error != null) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Text(
                                    state.error.orEmpty(),
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    item {
                        val allOnline = state.nodes.isNotEmpty() && onlineNodes.size == state.nodes.size
                        HeroCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(7.dp)
                                        .background(
                                            if (allOnline) RunningColor else Color(0xFFFFC857),
                                            CircleShape
                                        )
                                )
                                Spacer(Modifier.size(7.dp))
                                Text(
                                    if (allOnline) "Все узлы онлайн"
                                    else "Узлов онлайн: ${onlineNodes.size}/${state.nodes.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.6.sp),
                                    color = Color.White.copy(alpha = 0.75f),
                                    modifier = Modifier.weight(1f)
                                )
                                state.version?.let {
                                    Text(
                                        "PVE $it",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                        ),
                                        color = Color.White.copy(alpha = 0.65f)
                                    )
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                HeroStat(Icons.Default.Dns, "Узлы", "${onlineNodes.size}/${state.nodes.size}", Modifier.weight(1f))
                                HeroDivider()
                                HeroStat(Icons.Default.Memory, "ВМ", "$runningVms/${vms.size}", Modifier.weight(1f))
                                HeroDivider()
                                HeroStat(Icons.Default.Storage, "Контейнеры", "$runningCts/${cts.size}", Modifier.weight(1f))
                            }
                        }
                    }

                    if (state.nodes.isNotEmpty()) {
                        item {
                            val powerNode = state.nodes.firstOrNull { it.node == selectedPowerNode }
                                ?: state.nodes.firstOrNull { it.online }
                                ?: state.nodes.first()
                            val activeShutdown = shutdownState.activeFor(
                                session.profile?.id,
                                powerNode.node
                            )
                            SectionCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconTile(Icons.Default.PowerSettingsNew, size = 34.dp)
                                    Spacer(Modifier.size(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "Питание сервера",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            "Выключение и перезагрузка узла",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(
                                        onClick = { onOpenUpdates(powerNode.node) },
                                        enabled = powerNode.online,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.SystemUpdateAlt,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.size(6.dp))
                                        Text(
                                            "Обновления",
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))

                                if (state.nodes.size > 1) {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        state.nodes.forEach { node ->
                                            FilterChip(
                                                selected = node.node == powerNode.node,
                                                onClick = { selectedPowerNode = node.node },
                                                label = { Text(node.node) }
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StatusBadge(powerNode.status)
                                    Spacer(Modifier.size(8.dp))
                                    Text(
                                        powerNode.node,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        "uptime ${formatUptime(powerNode.uptime)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Все гости на этом узле будут корректно остановлены. " +
                                        "После выключения сервер нужно включить физически или через Wake on LAN.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(12.dp))

                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            selectedPowerNode = powerNode.node
                                            powerAction = NodePowerAction.Reboot
                                        },
                                        enabled = state.busyNode == null && powerNode.online,
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.RestartAlt,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.size(5.dp))
                                        Text(
                                            "Перезагрузить",
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            selectedPowerNode = powerNode.node
                                            powerAction = NodePowerAction.Shutdown
                                        },
                                        enabled = state.busyNode == null && powerNode.online,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.errorContainer,
                                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.PowerSettingsNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.size(5.dp))
                                        Text(
                                            "Выключить",
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = { scheduleNode = powerNode.node },
                                    enabled = state.busyNode == null,
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Schedule,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.size(5.dp))
                                    Text(
                                        "Таймер выключения",
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (activeShutdown != null) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        "Таймер на сервере: ${formatDate(activeShutdown.plannedAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                if (state.busyNode != null) {
                                    Spacer(Modifier.height(10.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.size(8.dp))
                                        Text(
                                            "Отправляем команду узлу ${state.busyNode}…",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        SectionCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Memory,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    "Нагрузка кластера",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            UsageBar(
                                label = "CPU кластера",
                                used = (avgCpu * 1000).toLong(),
                                total = 1000,
                                detail = "${"%.1f".format(avgCpu * 100)}%"
                            )
                            Spacer(Modifier.height(12.dp))
                            UsageBar(
                                label = "Память кластера",
                                used = totalMem,
                                total = totalMaxMem,
                                detail = "${formatBytes(totalMem)} / ${formatBytes(totalMaxMem)}"
                            )
                            Spacer(Modifier.height(12.dp))
                            UsageBar(
                                label = "Диск кластера",
                                used = totalDisk,
                                total = totalMaxDisk,
                                detail = "${formatBytes(totalDisk)} / ${formatBytes(totalMaxDisk)}"
                            )
                        }
                    }

                    item {
                        SectionHeader(
                            title = "Узлы кластера",
                            badge = state.nodes.size.toString(),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    items(state.nodes, key = { it.node }) { node ->
                        NodeCard(
                            node = node,
                            resources = state.resources.filter { it.node == node.node },
                            onClick = { onOpenNode(node.node) }
                        )
                    }

                    if (state.nodes.isEmpty()) {
                        item {
                            Text(
                                "В кластере не найдено узлов.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    val activePowerNode = state.nodes.firstOrNull { it.node == selectedPowerNode }
        ?: state.nodes.firstOrNull { it.online }
        ?: state.nodes.firstOrNull()
    powerAction?.let { action ->
        if (activePowerNode != null) {
            NodePowerDialog(
                nodeName = activePowerNode.node,
                action = action,
                busy = state.busyNode == activePowerNode.node,
                onDismiss = { if (state.busyNode == null) powerAction = null },
                onConfirm = { vm.nodeCommand(activePowerNode.node, action) }
            )
        }
    }

    scheduleNode?.let { node ->
        NodeShutdownDialog(
            nodeName = node,
            active = shutdownState.activeFor(session.profile?.id, node),
            busy = node in shutdownState.busyNodes,
            sshReady = ShutdownScheduler.isProfileReady(session.profile),
            onDismiss = { if (node !in shutdownState.busyNodes) scheduleNode = null },
            onSchedule = { triggerAt ->
                shutdownVm.schedule(node, triggerAt)
                scheduleNode = null
            },
            onCancelSchedule = { shutdownVm.cancel(it) },
            onRefresh = { shutdownVm.refresh(node) }
        )
    }
}

@Composable
private fun HeroStat(icon: ImageVector, label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Icon(
            icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.7.sp),
            color = Color.White.copy(alpha = 0.6f)
        )
    }
}

@Composable
private fun HeroDivider() {
    Box(
        Modifier
            .size(width = 1.dp, height = 40.dp)
            .background(Color.White.copy(alpha = 0.12f))
    )
}

@Composable
private fun NodeCard(
    node: PveNode,
    resources: List<ClusterResource>,
    onClick: () -> Unit
) {
    val vms = resources.filter { it.type == "qemu" }
    val cts = resources.filter { it.type == "lxc" }

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
        )
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(
                    Icons.Default.Dns,
                    size = 38.dp,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.size(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        node.node,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "uptime ${formatUptime(node.uptime)} · ${node.maxCpu} CPU",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusBadge(node.status)
                Spacer(Modifier.size(2.dp))
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (node.online) {
                Spacer(Modifier.height(14.dp))
                UsageBar(
                    label = "CPU",
                    used = (node.cpu * 1000).toLong(),
                    total = 1000,
                    detail = "${"%.1f".format(node.cpu * 100)}%"
                )
                Spacer(Modifier.height(10.dp))
                UsageBar(
                    label = "Память",
                    used = node.mem,
                    total = node.maxMem,
                    detail = "${formatBytes(node.mem)} / ${formatBytes(node.maxMem)}"
                )
                Spacer(Modifier.height(10.dp))
                UsageBar(
                    label = "Диск",
                    used = node.disk,
                    total = node.maxDisk,
                    detail = "${formatBytes(node.disk)} / ${formatBytes(node.maxDisk)}"
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ResourceCount(Icons.Default.Memory, "ВМ: ${vms.size}")
                    ResourceCount(Icons.Default.Storage, "CT: ${cts.size}")
                }
            }
        }
    }
}

@Composable
private fun ResourceCount(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(13.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
