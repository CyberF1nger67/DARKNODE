package dev.vlad.pvecontrol.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.AlertDialog
import dev.vlad.pvecontrol.ui.components.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import dev.vlad.pvecontrol.ui.components.TextButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.vlad.pvecontrol.data.ProfileStore
import dev.vlad.pvecontrol.data.WolStore
import dev.vlad.pvecontrol.data.model.ServerProfile
import dev.vlad.pvecontrol.data.model.WolTarget
import dev.vlad.pvecontrol.data.net.WakeOnLan
import dev.vlad.pvecontrol.ui.components.ConfirmDialog
import dev.vlad.pvecontrol.ui.components.HeroCard
import dev.vlad.pvecontrol.ui.components.IconTile
import dev.vlad.pvecontrol.ui.components.PveTopBar
import dev.vlad.pvecontrol.ui.components.SectionCard
import dev.vlad.pvecontrol.ui.components.SectionHeader

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WolScreen(
    store: WolStore,
    profiles: ProfileStore,
    onBack: () -> Unit
) {
    val vm: WolViewModel = viewModel(factory = vmFactory { WolViewModel(store, profiles) })
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    var showAdd by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<WolTarget?>(null) }

    LaunchedEffect(Unit) {
        vm.events.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            PveTopBar(
                title = "Wake on LAN",
                subtitle = "Включение серверов по сети",
                onBack = onBack
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Добавить") },
                shape = RoundedCornerShape(10.dp)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                HeroCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(
                            Icons.Default.PowerSettingsNew,
                            size = 40.dp,
                            tint = Color.White,
                            container = Color.White.copy(alpha = 0.08f)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Включение по сети",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                            Text(
                                "Magic-пакет уходит по UDP broadcast — телефон и сервер должны быть в одной локальной сети, а Wake-on-LAN включён в BIOS и сетевой карте.",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.65f)
                            )
                        }
                    }
                }
            }

            if (state.targets.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Устройства",
                        badge = state.targets.size.toString(),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            if (state.targets.isEmpty()) {
                item {
                    SectionCard {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            IconTile(
                                Icons.Default.Bolt,
                                size = 64.dp,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                "Нет сохранённых устройств",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Добавьте MAC-адрес сервера и широковещательный адрес сети, чтобы включать его одним нажатием.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(state.targets, key = { it.id }) { target ->
                    WolTargetCard(
                        target = target,
                        sending = state.sendingId == target.id,
                        enabled = state.sendingId == null,
                        onWake = { vm.wake(target) },
                        onDelete = { pendingDelete = target }
                    )
                }
            }

            item {
                Text(
                    "Если сервер не просыпается, проверьте, что в настройках сети разрешён broadcast, а в качестве адреса указан широковещательный адрес вашей подсети (например, 192.168.1.255).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }

    if (showAdd) {
        WolTargetDialog(
            profiles = state.profiles,
            onDismiss = { showAdd = false },
            onSave = { name, mac, broadcast, port ->
                vm.add(name, mac, broadcast, port)
                showAdd = false
            }
        )
    }

    pendingDelete?.let { target ->
        ConfirmDialog(
            title = "Удалить устройство?",
            text = "«${target.name}» (${target.mac}) будет удалено из списка.",
            confirmLabel = "Удалить",
            destructive = true,
            onConfirm = { vm.delete(target) },
            onDismiss = { pendingDelete = null }
        )
    }
}

@Composable
private fun WolTargetCard(
    target: WolTarget,
    sending: Boolean,
    enabled: Boolean,
    onWake: () -> Unit,
    onDelete: () -> Unit
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(
                Icons.Default.Bolt,
                size = 40.dp,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    target.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    target.mac,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "→ ${target.endpoint}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onDelete, enabled = enabled) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Удалить",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onWake,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
        ) {
            if (sending) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Разбудить", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun WolTargetDialog(
    profiles: List<ServerProfile>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Int) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var mac by remember { mutableStateOf("") }
    var broadcast by remember { mutableStateOf("255.255.255.255") }
    var port by remember { mutableStateOf("9") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новое устройство") },
        text = {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
            ) {
                if (profiles.isNotEmpty()) {
                    Text(
                        "Подставить из сервера",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        profiles.forEach { profile ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    if (name.isBlank()) name = profile.name
                                    WakeOnLan.broadcastForHost(profile.host)?.let { broadcast = it }
                                    error = null
                                },
                                label = { Text(profile.name) }
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    label = { Text("Название") },
                    placeholder = { Text("Сервер в офисе") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = mac,
                    onValueChange = {
                        mac = it.uppercase().take(17)
                        error = null
                    },
                    label = { Text("MAC-адрес") },
                    placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                    singleLine = true,
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = broadcast,
                        onValueChange = {
                            broadcast = it.filter { c -> c.isDigit() || c == '.' }.take(15)
                            error = null
                        },
                        label = { Text("Broadcast") },
                        placeholder = { Text("192.168.1.255") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = {
                            port = it.filter(Char::isDigit).take(5)
                            error = null
                        },
                        label = { Text("Порт") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(104.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Стандартный порт — 9. Для широковещательного адреса используйте адрес подсети, например 192.168.1.255.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val portValue = port.toIntOrNull()
                    val errorText = when {
                        WakeOnLan.normalizeMac(mac) == null ->
                            "MAC: 6 пар hex, например AA:BB:CC:DD:EE:FF"
                        !WakeOnLan.isValidBroadcast(broadcast) ->
                            "Broadcast: IPv4-адрес, например 192.168.1.255"
                        portValue == null || portValue !in 1..65535 ->
                            "Порт: число от 1 до 65535"
                        else -> null
                    }
                    if (errorText != null) {
                        error = errorText
                    } else {
                        onSave(name, mac, broadcast, portValue!!)
                    }
                }
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
