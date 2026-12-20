package dev.vlad.pvecontrol.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import dev.vlad.pvecontrol.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.vlad.pvecontrol.data.model.NodeConfig
import dev.vlad.pvecontrol.data.model.NodeDns
import dev.vlad.pvecontrol.data.model.NodeInterface
import dev.vlad.pvecontrol.data.model.NodeSubscription

private val IPV4_REGEX = Regex("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$")
private val CIDR_REGEX = Regex("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)/(3[0-2]|[12]?\\d)$")
private val IFACE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_.-]{0,14}$")
private val SUBSCRIPTION_REGEX = Regex("^\\s*pve[1248][cbsp]-(arm-)?[0-9a-f]{10}\\s*$")

private fun isValidIpv4(value: String) = IPV4_REGEX.matches(value.trim())

private fun isValidCidr(value: String) = CIDR_REGEX.matches(value.trim())

/**
 * Shared container for node settings dialogs.
 *
 * Unlike a standard AlertDialog, the content gets all available
 * height and scrolls, so forms remain usable in landscape.
 */
@Composable
private fun NodeFormDialog(
    icon: ImageVector,
    title: String,
    confirmLabel: String,
    confirmEnabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    extraAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = screenHeight * 0.9f)
        ) {
            Column(Modifier.padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.size(12.dp))
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(16.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    content()
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    extraAction?.invoke()
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                    TextButton(onClick = onConfirm, enabled = confirmEnabled) {
                        Text(confirmLabel)
                    }
                }
            }
        }
    }
}

/** Node system settings: description, startup delay, ballooning. */
@Composable
fun NodeSystemDialog(
    config: NodeConfig?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (description: String, delay: Int, ballooning: Int, deleteDescription: Boolean) -> Unit
) {
    var description by remember(config) { mutableStateOf(config?.description.orEmpty()) }
    var delay by remember(config) {
        mutableStateOf((config?.startallOnbootDelay ?: 0).toString())
    }
    var ballooning by remember(config) {
        mutableStateOf((config?.ballooningTarget ?: 80).toString())
    }

    val delayValue = delay.toIntOrNull()
    val balloonValue = ballooning.toIntOrNull()
    val delayError = delayValue == null || delayValue !in 0..300
    val balloonError = balloonValue == null || balloonValue !in 0..100

    NodeFormDialog(
        icon = Icons.Default.Public,
        title = "Настройки системы",
        confirmLabel = "Сохранить",
        confirmEnabled = !busy && !delayError && !balloonError,
        onConfirm = {
            onSave(
                description.trim(),
                delayValue ?: 0,
                balloonValue ?: 80,
                description.isBlank() && !config?.description.isNullOrBlank()
            )
        },
        onDismiss = { if (!busy) onDismiss() }
    ) {
        Text(
            "Общие параметры узла Proxmox. Они не относятся к отдельной ВМ.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Описание узла") },
            placeholder = { Text("Например: основной сервер в стойке") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = delay,
            onValueChange = { delay = it.filter(Char::isDigit) },
            label = { Text("Задержка автозапуска, сек") },
            supportingText = {
                Text(if (delayError) "От 0 до 300" else "Пауза перед стартом гостей с автозапуском")
            },
            isError = delayError,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = ballooning,
            onValueChange = { ballooning = it.filter(Char::isDigit) },
            label = { Text("Цель ballooning, %") },
            supportingText = {
                Text(if (balloonError) "От 0 до 100" else "Целевая загрузка памяти для ballooning")
            },
            isError = balloonError,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        if (busy) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text("Сохраняем…", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Node DNS servers and search domain. */
@Composable
fun NodeDnsDialog(
    dns: NodeDns?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (NodeDns) -> Unit
) {
    var dns1 by remember(dns) { mutableStateOf(dns?.dns1.orEmpty()) }
    var dns2 by remember(dns) { mutableStateOf(dns?.dns2.orEmpty()) }
    var dns3 by remember(dns) { mutableStateOf(dns?.dns3.orEmpty()) }
    var search by remember(dns) { mutableStateOf(dns?.search.orEmpty()) }

    val dns1Error = dns1.isNotBlank() && !isValidIpv4(dns1)
    val dns2Error = dns2.isNotBlank() && !isValidIpv4(dns2)
    val dns3Error = dns3.isNotBlank() && !isValidIpv4(dns3)
    val canSave = !busy && !dns1Error && !dns2Error && !dns3Error

    NodeFormDialog(
        icon = Icons.Default.Public,
        title = "DNS и домен поиска",
        confirmLabel = "Сохранить",
        confirmEnabled = canSave,
        onConfirm = {
            onSave(
                NodeDns(
                    dns1 = dns1.trim().ifBlank { null },
                    dns2 = dns2.trim().ifBlank { null },
                    dns3 = dns3.trim().ifBlank { null },
                    search = search.trim()
                )
            )
        },
        onDismiss = { if (!busy) onDismiss() }
    ) {
        Text(
            "Серверы имён для узла Proxmox. Применяются сразу, перезагрузка не нужна.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = dns1,
            onValueChange = { dns1 = it },
            label = { Text("DNS 1") },
            placeholder = { Text("1.1.1.1") },
            singleLine = true,
            isError = dns1Error,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = dns2,
            onValueChange = { dns2 = it },
            label = { Text("DNS 2") },
            placeholder = { Text("8.8.8.8") },
            singleLine = true,
            isError = dns2Error,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = dns3,
            onValueChange = { dns3 = it },
            label = { Text("DNS 3") },
            placeholder = { Text("необязательно") },
            singleLine = true,
            isError = dns3Error,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Домен поиска") },
            placeholder = { Text("home.lan") },
            supportingText = { Text("Например: home.lan или example.com") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (dns1Error || dns2Error || dns3Error) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Проверьте формат IP-адреса DNS.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

private val TIMEZONES = listOf(
    "Europe/Moscow",
    "Europe/Kyiv",
    "Europe/Minsk",
    "Europe/Kaliningrad",
    "Europe/Berlin",
    "Europe/London",
    "Europe/Paris",
    "Europe/Warsaw",
    "Asia/Almaty",
    "Asia/Yekaterinburg",
    "Asia/Novosibirsk",
    "Asia/Krasnoyarsk",
    "Asia/Irkutsk",
    "Asia/Vladivostok",
    "Asia/Tbilisi",
    "Asia/Yerevan",
    "Asia/Baku",
    "Asia/Tashkent",
    "Asia/Dubai",
    "Asia/Shanghai",
    "Asia/Tokyo",
    "America/New_York",
    "America/Chicago",
    "America/Denver",
    "America/Los_Angeles",
    "UTC"
)

/** Node time zone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodeTimezoneDialog(
    current: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var timezone by remember(current) { mutableStateOf(current.ifBlank { "UTC" }) }

    NodeFormDialog(
        icon = Icons.Default.Schedule,
        title = "Дата и время",
        confirmLabel = "Сохранить",
        confirmEnabled = !busy && timezone.isNotBlank(),
        onConfirm = { onSave(timezone.trim()) },
        onDismiss = { if (!busy) onDismiss() }
    ) {
        Text(
            "Часовой пояс влияет на время в задачах, журналах и расписаниях.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { if (!busy) expanded = it }
        ) {
            OutlinedTextField(
                value = timezone,
                onValueChange = {},
                readOnly = true,
                label = { Text("Часовой пояс") },
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                TIMEZONES.forEach { zone ->
                    DropdownMenuItem(
                        text = { Text(zone) },
                        onClick = {
                            timezone = zone
                            expanded = false
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = timezone,
            onValueChange = { timezone = it },
            label = { Text("Другая зона") },
            supportingText = { Text("Можно ввести вручную, например Europe/Madrid") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (busy) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text("Сохраняем…", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Creates or edits a node network interface. */
@Composable
fun NodeNetworkDialog(
    iface: NodeInterface?,
    suggestedName: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (NodeNetworkForm) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val creating = iface == null
    var name by remember(iface, suggestedName) { mutableStateOf(iface?.iface ?: suggestedName) }
    val type = iface?.type ?: "bridge"
    var cidr by remember(iface) { mutableStateOf(iface?.displayCidr.orEmpty()) }
    var gateway by remember(iface) { mutableStateOf(iface?.gateway.orEmpty()) }
    var bridgePorts by remember(iface) { mutableStateOf(iface?.bridgePorts.orEmpty()) }
    var vlanAware by remember(iface) { mutableStateOf(iface?.bridgeVlanAware ?: false) }
    var mtu by remember(iface) { mutableStateOf(iface?.mtu?.toString().orEmpty()) }
    var comments by remember(iface) { mutableStateOf(iface?.comments.orEmpty()) }
    var autostart by remember(iface) { mutableStateOf(iface?.autostart ?: true) }

    val nameError = creating && !IFACE_REGEX.matches(name.trim())
    val cidrError = cidr.isNotBlank() && !isValidCidr(cidr)
    val gatewayError = gateway.isNotBlank() && !isValidIpv4(gateway)
    val mtuValue = mtu.toIntOrNull()
    val mtuError = mtu.isNotBlank() && (mtuValue == null || mtuValue !in 1280..65520)
    val canSave = !busy && !nameError && !cidrError && !gatewayError && !mtuError

    NodeFormDialog(
        icon = Icons.Default.SettingsEthernet,
        title = if (creating) "Новый интерфейс" else "Интерфейс ${iface.iface}",
        confirmLabel = if (creating) "Добавить" else "Сохранить",
        confirmEnabled = canSave,
        onConfirm = {
            onSave(
                NodeNetworkForm(
                    iface = name.trim(),
                    type = type,
                    cidr = cidr.trim(),
                    gateway = gateway.trim(),
                    bridgePorts = bridgePorts.trim().replace(',', ' '),
                    bridgeVlanAware = vlanAware,
                    mtu = mtu.trim(),
                    comments = comments.trim(),
                    autostart = autostart
                )
            )
        },
        onDismiss = { if (!busy) onDismiss() },
        extraAction = if (!creating && onDelete != null) {
            {
                TextButton(onClick = onDelete, enabled = !busy) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            }
        } else {
            null
        }
    ) {
        Text(
            if (creating) {
                "Добавляется Linux Bridge. Изменения вступят в силу после кнопки «Применить»."
            } else {
                "${iface.typeTitle}${if (iface.active) " · активен" else " · не активен"}. " +
                    "Изменения вступят в силу после кнопки «Применить»."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Имя интерфейса") },
            placeholder = { Text("vmbr1") },
            supportingText = {
                Text(
                    if (nameError) "Латинские буквы, цифры, точка, дефис"
                    else "Например: vmbr1 или vmbr0"
                )
            },
            isError = nameError,
            enabled = creating && !busy,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = cidr,
            onValueChange = { cidr = it },
            label = { Text("IP-адрес с маской") },
            placeholder = { Text("192.168.1.10/24") },
            supportingText = {
                Text(
                    if (cidrError) "Формат: 192.168.1.10/24"
                    else "Оставьте пустым, если адрес не нужен"
                )
            },
            isError = cidrError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = gateway,
            onValueChange = { gateway = it },
            label = { Text("Шлюз") },
            placeholder = { Text("192.168.1.1") },
            isError = gatewayError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (type == "bridge" || type == "OVSBridge") {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = bridgePorts,
                onValueChange = { bridgePorts = it },
                label = { Text("Порты bridge") },
                placeholder = { Text("eno1 eno2") },
                supportingText = { Text("Через пробел или запятую") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("VLAN aware", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Разрешить VLAN-теги на bridge",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = vlanAware,
                    onCheckedChange = { vlanAware = it },
                    enabled = !busy
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = mtu,
            onValueChange = { mtu = it.filter(Char::isDigit) },
            label = { Text("MTU") },
            placeholder = { Text("1500") },
            isError = mtuError,
            supportingText = {
                Text(if (mtuError) "От 1280 до 65520" else "Обычно 1500")
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = comments,
            onValueChange = { comments = it },
            label = { Text("Комментарий") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Автозапуск", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Поднимать интерфейс при загрузке",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = autostart,
                onCheckedChange = { autostart = it },
                enabled = !busy
            )
        }
        if (busy) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text("Сохраняем…", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Proxmox subscription key. */
@Composable
fun NodeSubscriptionDialog(
    subscription: NodeSubscription?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onRemove: (() -> Unit)? = null
) {
    var key by remember(subscription) { mutableStateOf(subscription?.key.orEmpty()) }
    val keyError = key.isNotBlank() && !SUBSCRIPTION_REGEX.matches(key)
    val canSave = !busy && key.isNotBlank() && !keyError

    NodeFormDialog(
        icon = Icons.Default.Public,
        title = "Подписка Proxmox",
        confirmLabel = "Сохранить",
        confirmEnabled = canSave,
        onConfirm = { onSave(key.trim()) },
        onDismiss = { if (!busy) onDismiss() },
        extraAction = if (subscription?.installed == true && onRemove != null) {
            {
                TextButton(onClick = onRemove, enabled = !busy) {
                    Text("Удалить ключ", color = MaterialTheme.colorScheme.error)
                }
            }
        } else {
            null
        }
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    "Статус: ${subscription?.statusTitle ?: "Не установлена"}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                subscription?.productName?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                subscription?.message
                    ?.takeIf { it.isNotBlank() && subscription?.installed == true }
                    ?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text("Ключ подписки") },
            placeholder = { Text("pve8c-xxxxxxxxxx") },
            supportingText = {
                Text(
                    if (keyError) "Формат: pve8c-xxxxxxxxxx"
                    else "Ключ можно скопировать из письма Proxmox"
                )
            },
            isError = keyError,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (busy) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text("Проверяем ключ…", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
