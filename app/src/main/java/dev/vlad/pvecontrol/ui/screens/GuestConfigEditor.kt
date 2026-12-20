package dev.vlad.pvecontrol.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import dev.vlad.pvecontrol.ui.components.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import dev.vlad.pvecontrol.ui.components.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.vlad.pvecontrol.ui.components.ConfirmDialog
import dev.vlad.pvecontrol.ui.components.IconTile
import dev.vlad.pvecontrol.ui.components.SectionCard

data class ConfigGroup(
    val title: String,
    val entries: List<Map.Entry<String, String>>
)

private val NET_REGEX = Regex("^net\\d+$")
private val IPCONFIG_REGEX = Regex("^ipconfig\\d+$")
private val LXC_DISK_REGEX = Regex("^(rootfs|mp\\d+|unused\\d+)$")
private val QEMU_DISK_REGEX = Regex("^(scsi|virtio|sata|ide)\\d+$")

private val KEY_LABELS = mapOf(
    "cores" to "Ядра CPU",
    "cpulimit" to "Лимит CPU",
    "cpuunits" to "Вес CPU (cpuunits)",
    "memory" to "Память, МБ",
    "swap" to "Swap, МБ",
    "rootfs" to "Корневой диск",
    "features" to "Возможности (features)",
    "unprivileged" to "Непривилегированный контейнер",
    "ostype" to "Тип ОС",
    "arch" to "Архитектура",
    "nameserver" to "DNS-серверы",
    "searchdomain" to "Домен поиска",
    "startup" to "Параметры запуска",
    "console" to "Консоль",
    "tty" to "Количество TTY",
    "cmode" to "Режим консоли",
    "lock" to "Блокировка",
    "hookscript" to "Hook-скрипт",
    "template" to "Шаблон",
    "onboot" to "Старт вместе с узлом",
    "protection" to "Защита от удаления",
    "description" to "Описание",
    "tags" to "Метки",
    "hostname" to "Имя хоста",
    "name" to "Имя ВМ",
    "agent" to "Guest agent",
    "sockets" to "Сокеты",
    "boot" to "Порядок загрузки",
    "balloon" to "Balloon, МБ",
    "bios" to "BIOS",
    "machine" to "Тип машины",
    "cpu" to "Тип CPU",
    "vga" to "Видеокарта",
    "scsihw" to "Контроллер SCSI",
    "serial0" to "Serial 0",
    "serial1" to "Serial 1",
    "efidisk0" to "EFI-диск",
    "tpmstate0" to "TPM-диск"
)

fun configParamLabel(key: String): String = when {
    KEY_LABELS.containsKey(key) -> KEY_LABELS.getValue(key)
    NET_REGEX.matches(key) -> "Сеть net${key.removePrefix("net")}"
    key.startsWith("ipconfig") && key.drop(8).toIntOrNull() != null ->
        "IP для net${key.removePrefix("ipconfig")} (cloud-init)"
    key == "rootfs" -> "Корневой диск"
    key.startsWith("mp") && key.drop(2).toIntOrNull() != null ->
        "Точка монтирования mp${key.removePrefix("mp")}"
    key.startsWith("unused") -> "Неиспользуемый диск ${key.removePrefix("unused")}"
    QEMU_DISK_REGEX.matches(key) -> "Диск $key"
    key.startsWith("serial") && key.drop(6).isNotBlank() -> "Serial ${key.removePrefix("serial")}"
    else -> configParamTitle(key) ?: key
}

fun configParamHint(key: String, isQemu: Boolean): String? = when {
    NET_REGEX.matches(key) && !isQemu ->
        "Формат: name=eth0,bridge=vmbr0,ip=dhcp,gw=192.168.1.1,ip6=auto,hwaddr=AA:BB:CC:DD:EE:FF,firewall=1,mtu=1500,rate=10,tag=10"
    NET_REGEX.matches(key) && isQemu ->
        "Формат: virtio=AA:BB:CC:DD:EE:FF,bridge=vmbr0,firewall=1,tag=10,rate=10,mtu=1500"
    LXC_DISK_REGEX.matches(key) && !isQemu && !key.startsWith("unused") ->
        "Формат: storage:size,mp=/путь,ro=1,backup=0,quota=1,replicate=0,shared=0"
    key.startsWith("unused") ->
        "Служебный параметр: ссылка на неиспользуемый том хранилища."
    QEMU_DISK_REGEX.matches(key) ->
        "Формат: storage:size,media=disk,cache=none,discard=on,ssd=1,iothread=1"
    key == "features" -> "nesting=1,keyctl=1,fuse=1,mknod=1"
    key == "unprivileged" -> "1 — непривилегированный, 0 — привилегированный"
    key == "template" || key == "protection" || key == "onboot" ->
        "1 — включено, 0 — выключено"
    key == "nameserver" -> "DNS-серверы через пробел: 1.1.1.1 8.8.8.8"
    key == "searchdomain" -> "Домен поиска, например example.com"
    key == "startup" -> "Порядок и задержка: order=1,up=10"
    key == "cmode" -> "tty или console"
    key == "console" -> "1 — включить консоль, 0 — выключить"
    key == "tty" -> "Количество виртуальных терминалов"
    key == "lock" -> "backup, snapshot, migrate, disk…"
    key == "hookscript" -> "storage:snippets/hook.sh"
    key == "cpulimit" -> "0–128; 0 — без ограничения"
    key == "cpuunits" -> "1–500000, по умолчанию 1024"
    key == "arch" -> if (isQemu) "x86_64 или aarch64" else "amd64, arm64, armhf, i386…"
    key == "ostype" -> "Тип гостевой операционной системы"
    key == "agent" -> "1 — включить QEMU guest agent"
    key == "boot" -> "Порядок загрузки: order=scsi0;net0"
    key == "balloon" -> "Минимум памяти для balloon, МБ"
    key.startsWith("lxc.") -> "Сырой параметр LXC: значение передаётся в конфигурацию как есть."
    else -> null
}

fun configParamChoices(key: String, isQemu: Boolean): List<String> = when (key) {
    "ostype" -> if (isQemu) {
        listOf("l26", "l24", "win11", "win10", "win8", "win7", "other")
    } else {
        listOf("debian", "ubuntu", "alpine", "centos", "fedora", "archlinux", "opensuse", "gentoo", "nixos", "devuan", "kali")
    }
    "arch" -> if (isQemu) listOf("x86_64", "aarch64")
    else listOf("amd64", "arm64", "armhf", "i386", "riscv64")
    "cmode" -> listOf("tty", "console")
    "console", "unprivileged", "template", "protection", "onboot", "agent" -> listOf("0", "1")
    "features" -> listOf(
        "nesting=1",
        "nesting=1,keyctl=1",
        "nesting=1,keyctl=1,fuse=1",
        "nesting=1,mknod=1"
    )
    "lock" -> listOf("backup", "snapshot", "migrate", "disk")
    else -> emptyList()
}

/** Groups full-editor parameters by meaning. */
fun groupConfig(isQemu: Boolean, draft: Map<String, String>): List<ConfigGroup> {
    val basic = basicConfigKeys(isQemu)
    val entries = draft.entries.filterNot { it.key in basic }

    val network = entries.filter { NET_REGEX.matches(it.key) }
    val disks = entries.filter {
        if (isQemu) QEMU_DISK_REGEX.matches(it.key) else LXC_DISK_REGEX.matches(it.key)
    }
    val dns = entries.filter { it.key == "nameserver" || it.key == "searchdomain" }
    val lxcRaw = if (isQemu) emptyList() else entries.filter { it.key.startsWith("lxc.") }
    val used = (network + disks + dns + lxcRaw).toSet()
    val rest = entries.filterNot { it in used }

    fun sort(list: List<Map.Entry<String, String>>) = list.sortedWith(
        compareBy(
            { it.key.replace(Regex("\\d+"), "") },
            { it.key.filter(Char::isDigit).toIntOrNull() ?: 0 },
            { it.key }
        )
    )

    return listOf(
        ConfigGroup("Сеть", sort(network)),
        ConfigGroup(if (isQemu) "Диски" else "Диски и точки монтирования", sort(disks)),
        ConfigGroup("DNS", sort(dns)),
        ConfigGroup("Параметры", sort(rest)),
        ConfigGroup("LXC: сырые параметры", sort(lxcRaw))
    ).filter { it.entries.isNotEmpty() }
}

@Composable
fun ConfigParamsSection(
    isQemu: Boolean,
    config: Map<String, String>,
    draft: Map<String, String>,
    busy: Boolean,
    onUpdate: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
    onEditNetwork: (() -> Unit)? = null,
    onOpenStorage: ((String?) -> Unit)? = null
) {
    var editingKey by remember { mutableStateOf<String?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }

    val groups = remember(isQemu, draft) { groupConfig(isQemu, draft) }
    val changedCount = draft.count { (key, value) -> value.isNotBlank() && config[key] != value }
    val removedCount = (config.keys - draft.keys).size +
        draft.count { (key, value) -> value.isBlank() && config.containsKey(key) }
    val changes = changedCount + removedCount
    val saving = busy

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.Tune, size = 34.dp)
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Все параметры",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    if (isQemu) {
                        "Полная конфигурация ВМ. Значения передаются в Proxmox как есть."
                    } else {
                        "Полная конфигурация контейнера: сеть, диски, DNS, LXC-параметры и другое."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (changes > 0) {
                Text(
                    "изменено: $changes",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (groups.isEmpty()) {
            Text(
                "Нет параметров, доступных для редактирования",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            groups.forEachIndexed { groupIndex, group ->
                if (groupIndex > 0) Spacer(Modifier.height(10.dp))
                Text(
                    group.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                group.entries.forEachIndexed { index, entry ->
                    ConfigParamRow(
                        key = entry.key,
                        value = entry.value,
                        modified = config[entry.key] != entry.value,
                        enabled = !saving,
                        onEdit = {
                            when {
                                onEditNetwork != null &&
                                    (NET_REGEX.matches(entry.key) || IPCONFIG_REGEX.matches(entry.key)) ->
                                    onEditNetwork()
                                onOpenStorage != null && isStorageConfigKey(entry.key, isQemu) ->
                                    onOpenStorage(entry.key)
                                else -> editingKey = entry.key
                            }
                        },
                        onDelete = { pendingDelete = entry.key }
                    )
                    if (index != group.entries.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        if (onEditNetwork != null) {
            OutlinedButton(
                onClick = onEditNetwork,
                enabled = !saving,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Lan, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("Мастер сети и IP")
            }
            Spacer(Modifier.height(8.dp))
        }
        if (onOpenStorage != null) {
            OutlinedButton(
                onClick = { onOpenStorage(null) },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Storage, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(
                    if (isQemu) "Мастер дисков и CD/DVD"
                    else "Мастер дисков и точек монтирования"
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(
            onClick = { showAdd = true },
            enabled = !saving,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Добавить параметр")
        }
        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onReset,
                enabled = !saving && changes > 0,
                modifier = Modifier.weight(1f)
            ) {
                Text("Сбросить")
            }
            Button(
                onClick = onApply,
                enabled = !saving && changes > 0,
                modifier = Modifier.weight(1f)
            ) {
                if (saving) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Применить ($changes)")
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            if (isQemu) {
                "Некоторые параметры (диски, BIOS, сеть) применяются после перезагрузки ВМ. Неверные значения могут сделать её незагружаемой."
            } else {
                "Некоторые параметры (rootfs, mp*, net*, features, unprivileged) применяются после перезапуска контейнера. Неверные значения могут сделать его незагружаемым."
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    editingKey?.let { key ->
        ConfigParamEditDialog(
            key = key,
            initialValue = draft[key].orEmpty(),
            isQemu = isQemu,
            onDismiss = { editingKey = null },
            onSave = { value ->
                onUpdate(key, value)
                editingKey = null
            }
        )
    }

    if (showAdd) {
        AddConfigParamDialog(
            isQemu = isQemu,
            existing = draft.keys,
            onDismiss = { showAdd = false },
            onAdd = { key, value ->
                onUpdate(key, value)
                showAdd = false
            },
            onPickStorage = onOpenStorage?.let { open ->
                { key ->
                    showAdd = false
                    open(key)
                }
            }
        )
    }

    pendingDelete?.let { key ->
        ConfirmDialog(
            title = "Удалить параметр?",
            text = "«${configParamLabel(key)}» ($key) будет убран из конфигурации после нажатия «Применить». " +
                "Для rootfs, mp* и net* это может нарушить работу гостя.",
            confirmLabel = "Убрать",
            destructive = true,
            onConfirm = { onDelete(key) },
            onDismiss = { pendingDelete = null }
        )
    }
}

@Composable
private fun ConfigParamRow(
    key: String,
    value: String,
    modified: Boolean,
    enabled: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val label = configParamLabel(key)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onEdit)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (modified) {
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "изменён",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (label != key) {
                Text(
                    key,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                value.ifBlank { "—" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onEdit, enabled = enabled) {
            Icon(
                Icons.Default.Edit,
                contentDescription = "Изменить",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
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
}
