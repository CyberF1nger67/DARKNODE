package dev.vlad.pvecontrol.ui.screens

import android.app.Application
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.ShutdownStore
import dev.vlad.pvecontrol.data.shutdown.ShutdownScheduler
import dev.vlad.pvecontrol.data.model.Guest
import kotlinx.coroutines.delay
import dev.vlad.pvecontrol.data.model.PveTask
import dev.vlad.pvecontrol.data.model.Storage
import dev.vlad.pvecontrol.ui.components.ErrorState
import dev.vlad.pvecontrol.ui.components.IconTile
import dev.vlad.pvecontrol.ui.components.LoadingState
import dev.vlad.pvecontrol.ui.components.MetaChip
import dev.vlad.pvecontrol.ui.components.PveTopBar
import dev.vlad.pvecontrol.ui.components.RunningColor
import dev.vlad.pvecontrol.ui.components.SectionCard
import dev.vlad.pvecontrol.ui.components.StatusBadge
import dev.vlad.pvecontrol.ui.components.TextButton
import dev.vlad.pvecontrol.ui.components.UsageBar
import dev.vlad.pvecontrol.ui.formatBytes
import dev.vlad.pvecontrol.ui.formatDate
import dev.vlad.pvecontrol.ui.formatDuration
import dev.vlad.pvecontrol.ui.formatUptime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodeScreen(
    session: SessionManager,
    nodeName: String,
    shutdowns: ShutdownStore,
    tab: Int,
    onTabChange: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenContent: () -> Unit,
    onCreateGuest: (String) -> Unit,
    onOpenGuest: (Guest) -> Unit
) {
    val context = LocalContext.current
    val vm: NodeViewModel = viewModel(
        key = "node-${session.profile?.id}-$nodeName",
        factory = vmFactory { NodeViewModel(session, nodeName) }
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val ksmVm: KsmViewModel = viewModel(
        key = "node-ksm-${session.profile?.id}-$nodeName",
        factory = vmFactory { KsmViewModel(session, nodeName) }
    )
    val ksmState by ksmVm.state.collectAsStateWithLifecycle()
    val shutdownVm: ShutdownScheduleViewModel = viewModel(
        key = "shutdown-${session.profile?.id}",
        factory = vmFactory {
            ShutdownScheduleViewModel(context.applicationContext as Application, session, shutdowns)
        }
    )
    val shutdownState by shutdownVm.state.collectAsStateWithLifecycle()
    val activeShutdown = shutdownState.activeFor(session.profile?.id, nodeName)
    val shutdownBusy = nodeName in shutdownState.busyNodes
    var powerMenuOpen by remember { mutableStateOf(false) }
    var powerAction by remember { mutableStateOf<NodePowerAction?>(null) }
    var showShutdownDialog by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    // Returning from the guest screen refreshes the list immediately, and while this screen
    // is open, node, guest, and task state is refreshed automatically.
    LaunchedEffect(Unit) {
        if (vm.state.value.node != null) vm.refresh()
        while (true) {
            delay(5_000)
            vm.poll()
        }
    }

    LaunchedEffect(Unit) {
        vm.events.collect { snackbar.showSnackbar(it) }
    }

    LaunchedEffect(Unit) {
        ksmVm.events.collect { snackbar.showSnackbar(it) }
    }

    LaunchedEffect(Unit) {
        shutdownVm.events.collect { snackbar.showSnackbar(it) }
    }

    LaunchedEffect(state.powerBusy) {
        if (!state.powerBusy) powerAction = null
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if ((tab == 0 || tab == 1) && state.node != null && !state.loading) {
                ExtendedFloatingActionButton(
                    onClick = { onCreateGuest(if (tab == 0) "qemu" else "lxc") }
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("Создать")
                }
            }
        },
        topBar = {
            PveTopBar(
                title = nodeName,
                subtitle = "Узел кластера",
                onBack = onBack,
                actions = {
                    IconButton(onClick = {
                        vm.refresh()
                        if (tab == 4) ksmVm.refresh()
                    }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                    }
                    IconButton(onClick = onOpenUpdates) {
                        Icon(Icons.Default.SystemUpdateAlt, contentDescription = "Обновления системы")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Настройки сервера")
                    }
                    IconButton(onClick = { powerMenuOpen = true }) {
                        Icon(Icons.Default.PowerSettingsNew, contentDescription = "Питание узла")
                    }
                    DropdownMenu(
                        expanded = powerMenuOpen,
                        onDismissRequest = { powerMenuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Таймер выключения на сервере") },
                            leadingIcon = {
                                Icon(Icons.Default.Schedule, contentDescription = null)
                            },
                            onClick = {
                                powerMenuOpen = false
                                showShutdownDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Перезагрузить узел") },
                            leadingIcon = {
                                Icon(Icons.Default.RestartAlt, contentDescription = null)
                            },
                            enabled = state.node?.online == true && !state.powerBusy,
                            onClick = {
                                powerMenuOpen = false
                                powerAction = NodePowerAction.Reboot
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Выключить узел") },
                            leadingIcon = {
                                Icon(Icons.Default.PowerSettingsNew, contentDescription = null)
                            },
                            enabled = state.node?.online == true && !state.powerBusy,
                            onClick = {
                                powerMenuOpen = false
                                powerAction = NodePowerAction.Shutdown
                            }
                        )
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.loading -> LoadingState(Modifier.padding(padding))

            state.error != null && state.node == null -> ErrorState(
                message = state.error!!,
                modifier = Modifier.padding(padding),
                onRetry = { vm.refresh() }
            )

            else -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                state.node?.let { node ->
                    SectionCard(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StatusBadge(node.status)
                                    Spacer(Modifier.size(10.dp))
                                    Text(
                                        "uptime ${formatUptime(node.uptime)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            MetaChip("${node.maxCpu} ядер", mono = true)
                        }
                        if (node.online) {
                            Spacer(Modifier.height(12.dp))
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
                        }
                    }
                }

                activeShutdown?.let { schedule ->
                    Surface(
                        onClick = { showShutdownDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                        border = BorderStroke(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                start = 12.dp,
                                top = 8.dp,
                                bottom = 8.dp,
                                end = 4.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.size(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Таймер выключения на сервере",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    formatDate(schedule.plannedAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = { shutdownVm.cancel(schedule) },
                                enabled = !shutdownBusy,
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text("Отменить")
                            }
                        }
                    }
                }

                NodeTabStrip(
                    selected = tab,
                    titles = listOf(
                        "ВМ ${state.qemu.size}",
                        "CT ${state.lxc.size}",
                        "Задачи",
                        "Диски",
                        "KSM"
                    ),
                    onSelect = onTabChange
                )

                if (state.error != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            state.error.orEmpty(),
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }

                when (tab) {
                    0 -> GuestList(
                        guests = state.qemu,
                        emptyText = "На этом узле нет виртуальных машин",
                        onOpenGuest = onOpenGuest
                    )

                    1 -> GuestList(
                        guests = state.lxc,
                        emptyText = "На этом узле нет контейнеров",
                        onOpenGuest = onOpenGuest
                    )

                    2 -> TaskList(tasks = state.tasks)
                    3 -> StorageList(
                        storages = state.storages,
                        onOpenContent = onOpenContent
                    )
                    4 -> KsmTab(vm = ksmVm, state = ksmState)
                }
            }
        }
    }

    powerAction?.let { action ->
        NodePowerDialog(
            nodeName = nodeName,
            action = action,
            busy = state.powerBusy,
            onDismiss = { if (!state.powerBusy) powerAction = null },
            onConfirm = { vm.nodeCommand(action) }
        )
    }

    if (showShutdownDialog) {
        NodeShutdownDialog(
            nodeName = nodeName,
            active = activeShutdown,
            busy = shutdownBusy,
            sshReady = ShutdownScheduler.isProfileReady(session.profile),
            onDismiss = { if (!shutdownBusy) showShutdownDialog = false },
            onSchedule = { triggerAt ->
                shutdownVm.schedule(nodeName, triggerAt)
                showShutdownDialog = false
            },
            onCancelSchedule = { shutdownVm.cancel(it) },
            onRefresh = { shutdownVm.refresh(nodeName) }
        )
    }
}

@Composable
private fun GuestList(
    guests: List<Guest>,
    emptyText: String,
    onOpenGuest: (Guest) -> Unit
) {
    if (guests.isEmpty()) {
        EmptyTab(emptyText)
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(guests, key = { it.vmid }) { guest ->
            GuestRow(guest) { onOpenGuest(guest) }
        }
    }
}

@Composable
private fun GuestRow(guest: Guest, onClick: () -> Unit) {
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
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val tint = if (guest.isQemu) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.secondary
            IconTile(
                icon = if (guest.isQemu) Icons.Default.Computer else Icons.Default.Storage,
                size = 40.dp,
                tint = tint
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        guest.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        "  ${guest.vmid}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusBadge(guest.status)
                    if (guest.running) {
                        Text(
                            " · ${formatBytes(guest.mem)} · ${"%.0f".format(guest.cpu * 100)}% CPU",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (guest.template) {
                        Text(
                            " · шаблон",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TaskList(tasks: List<PveTask>) {
    if (tasks.isEmpty()) {
        EmptyTab("Задач пока нет")
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(tasks, key = { it.upid }) { task ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (task.running) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            Icons.Default.History,
                            contentDescription = null,
                            tint = if (task.ok) RunningColor else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            task.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            buildString {
                                append(formatDate(task.startTime))
                                append(" · ")
                                append(formatDuration(task.startTime, task.endTime))
                                task.user?.let { append(" · $it") }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        when {
                            task.running -> "выполняется"
                            task.ok -> "OK"
                            else -> "ошибка"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            task.running -> MaterialTheme.colorScheme.primary
                            task.ok -> RunningColor
                            else -> MaterialTheme.colorScheme.error
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageList(
    storages: List<Storage>,
    onOpenContent: () -> Unit
) {
    if (storages.isEmpty()) {
        EmptyTab("Хранилища не найдены")
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "download-content") {
            Surface(
                onClick = onOpenContent,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconTile(
                        icon = Icons.Default.CloudDownload,
                        size = 40.dp,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Шаблоны и образы",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Скачать шаблоны LXC, ISO и образы дисков ВМ",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        items(storages, key = { it.storage }) { storage ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
                )
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            storage.storage,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            storage.type + if (storage.shared) " · shared" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        storage.content,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (storage.total > 0) {
                        Spacer(Modifier.height(10.dp))
                        UsageBar(
                            label = "Использовано",
                            used = storage.used,
                            total = storage.total,
                            detail = "${formatBytes(storage.used)} / ${formatBytes(storage.total)}"
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Свободно ${formatBytes(storage.avail)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NodeTabStrip(
    selected: Int,
    titles: List<String>,
    onSelect: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            titles.forEachIndexed { index, title ->
                val active = index == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                titles.forEachIndexed { index, _ ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(
                                if (index == selected) MaterialTheme.colorScheme.primary
                                else Color.Transparent
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyTab(text: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        IconTile(
            Icons.Default.Inbox,
            size = 64.dp,
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
