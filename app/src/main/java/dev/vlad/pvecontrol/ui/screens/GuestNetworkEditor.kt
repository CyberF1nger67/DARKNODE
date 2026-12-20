package dev.vlad.pvecontrol.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import dev.vlad.pvecontrol.ui.components.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.vlad.pvecontrol.data.net.WakeOnLan
import dev.vlad.pvecontrol.ui.components.IconTile
import dev.vlad.pvecontrol.ui.components.SectionCard

private val NET_KEY_REGEX = Regex("^net\\d+$")
private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
private val CIDR_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}/\\d{1,2}$")
private val MAC_REGEX = Regex("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$")
private val QEMU_MODELS = setOf(
    "virtio", "e1000", "rtl8139", "vmxnet3", "i82551", "i82557b",
    "i82559er", "ne2k_pci", "pcnet"
)

private enum class IpMode { Dhcp, Static }

private fun parseNetValue(value: String): Map<String, String> {
    val result = LinkedHashMap<String, String>()
    value.split(',').forEach { part ->
        val idx = part.indexOf('=')
        if (idx > 0) {
            val key = part.substring(0, idx).trim().lowercase()
            val option = part.substring(idx + 1).trim()
            if (key.isNotEmpty()) result[key] = option
        }
    }
    return result
}

private fun buildNetValue(options: Map<String, String>): String {
    val ordered = LinkedHashMap<String, String>()
    // For QEMU, the model (virtio/e1000/...) traditionally comes first.
    options.keys.filter { it in QEMU_MODELS }.forEach { ordered[it] = options.getValue(it) }
    options.forEach { (key, value) -> ordered.putIfAbsent(key, value) }
    return ordered.entries.joinToString(",") { (key, value) -> "$key=$value" }
}

private fun isIpv4(value: String): Boolean =
    IPV4_REGEX.matches(value) && value.split('.').all { it.toIntOrNull() in 0..255 }

private fun isCidr(value: String): Boolean {
    if (!CIDR_REGEX.matches(value)) return false
    val address = value.substringBefore('/')
    val mask = value.substringAfter('/').toIntOrNull() ?: return false
    return isIpv4(address) && mask in 0..32
}

private fun netKeys(config: Map<String, String>): List<String> =
    config.keys
        .filter { NET_KEY_REGEX.matches(it) }
        .sortedBy { it.removePrefix("net").toIntOrNull() ?: 0 }
        .ifEmpty { listOf("net0") }

private fun guestIp(config: Map<String, String>, netKey: String, isQemu: Boolean): String {
    val index = netKey.removePrefix("net")
    val raw = if (isQemu) {
        parseNetValue(config["ipconfig$index"].orEmpty())["ip"].orEmpty()
    } else {
        parseNetValue(config[netKey].orEmpty())["ip"].orEmpty()
    }
    return when {
        raw.equals("dhcp", ignoreCase = true) -> "DHCP"
        raw.isBlank() -> "IP не задан"
        else -> raw
    }
}

/** Compact "Network and IP" card on the guest settings screen. */
@Composable
fun GuestNetworkCard(
    isQemu: Boolean,
    config: Map<String, String>,
    enabled: Boolean,
    onEdit: () -> Unit
) {
    val keys = netKeys(config)
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.Lan, size = 34.dp)
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Сеть и IP",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    if (isQemu) {
                        "Bridge, MAC и адрес через cloud-init (ipconfig)"
                    } else {
                        "Интерфейсы контейнера и статический адрес"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        keys.forEachIndexed { index, key ->
            if (index > 0) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
            }
            val net = parseNetValue(config[key].orEmpty())
            val bridge = net["bridge"].orEmpty().ifBlank { "—" }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        key,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "bridge $bridge" +
                            net["tag"]?.let { ", VLAN $it" }.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                ) {
                    Text(
                        guestIp(config, key, isQemu),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onEdit,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(if (config.keys.any { NET_KEY_REGEX.matches(it) }) "Изменить IP и сеть" else "Настроить сеть")
        }
    }
}

/**
 * Human-friendly guest network wizard: bridge, IP (DHCP or static),
 * gateway, VLAN, and MAC. For VMs, the IP is written to ipconfigN (cloud-init).
 */
@Composable
fun GuestNetworkDialog(
    isQemu: Boolean,
    config: Map<String, String>,
    onDismiss: () -> Unit,
    onSave: (Map<String, String>) -> Unit
) {
    val baseKeys = remember(config) { netKeys(config) }
    var extraKey by remember { mutableStateOf<String?>(null) }
    val keys = remember(baseKeys, extraKey) {
        if (extraKey != null && extraKey !in baseKeys) baseKeys + extraKey!! else baseKeys
    }
    var selectedKey by remember { mutableStateOf(keys.first()) }
    val interfaceIndex = selectedKey.removePrefix("net").toIntOrNull() ?: 0
    val ipConfigKey = "ipconfig$interfaceIndex"

    val netValue = config[selectedKey].orEmpty()
    val ipConfigValue = config[ipConfigKey].orEmpty()
    val net = remember(selectedKey, netValue) { parseNetValue(netValue) }
    val ipConfig = remember(selectedKey, ipConfigValue) { parseNetValue(ipConfigValue) }

    val modelKey = remember(net) { net.keys.firstOrNull { it in QEMU_MODELS } ?: "virtio" }
    val existingIp = if (isQemu) ipConfig["ip"].orEmpty() else net["ip"].orEmpty()
    val initialMode = if (existingIp.isBlank() || existingIp.equals("dhcp", ignoreCase = true)) {
        IpMode.Dhcp
    } else {
        IpMode.Static
    }

    var bridge by remember(selectedKey, netValue) {
        mutableStateOf(net["bridge"].orEmpty().ifBlank { "vmbr0" })
    }
    var mode by remember(selectedKey, existingIp) { mutableStateOf(initialMode) }
    var ip by remember(selectedKey, existingIp) {
        mutableStateOf(if (initialMode == IpMode.Static) existingIp else "")
    }
    var gateway by remember(selectedKey, ipConfigValue) {
        mutableStateOf(if (isQemu) ipConfig["gw"].orEmpty() else net["gw"].orEmpty())
    }
    var vlan by remember(selectedKey, netValue) { mutableStateOf(net["tag"].orEmpty()) }
    var mac by remember(selectedKey, netValue) {
        mutableStateOf(
            if (isQemu) net[modelKey].orEmpty().takeIf { MAC_REGEX.matches(it) }.orEmpty()
            else net["hwaddr"].orEmpty()
        )
    }
    var firewall by remember(selectedKey, netValue) {
        mutableStateOf(net["firewall"] == "1")
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isQemu) "Сеть ВМ" else "Сеть контейнера") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Изменения попадут в черновик и применятся кнопкой «Применить» на экране параметров.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))

                val nextKey = remember(keys) {
                    generateSequence(0) { it + 1 }
                        .map { "net$it" }
                        .firstOrNull { it !in keys }
                }
                if (keys.size > 1 || nextKey != null) {
                    Text(
                        "Интерфейс",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        keys.forEach { key ->
                            FilterChip(
                                selected = key == selectedKey,
                                onClick = { selectedKey = key; error = null },
                                label = { Text(key) }
                            )
                        }
                        if (nextKey != null) {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    extraKey = nextKey
                                    selectedKey = nextKey
                                    error = null
                                },
                                label = { Text("+ $nextKey") }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                OutlinedTextField(
                    value = bridge,
                    onValueChange = {
                        bridge = it.trim()
                        error = null
                    },
                    label = { Text("Bridge") },
                    placeholder = { Text("vmbr0") },
                    singleLine = true,
                    isError = error != null && bridge.isBlank(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))

                Text(
                    if (isQemu) "IP-адрес (cloud-init)" else "IP-адрес",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == IpMode.Dhcp,
                        onClick = { mode = IpMode.Dhcp; error = null },
                        label = { Text("DHCP") }
                    )
                    FilterChip(
                        selected = mode == IpMode.Static,
                        onClick = { mode = IpMode.Static; error = null },
                        label = { Text("Статический") }
                    )
                }
                if (mode == IpMode.Static) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = ip,
                        onValueChange = {
                            ip = it.trim()
                            error = null
                        },
                        label = { Text("IP-адрес с маской") },
                        placeholder = { Text("192.168.1.50/24") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        isError = error != null && !isCidr(ip),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = gateway,
                        onValueChange = {
                            gateway = it.trim()
                            error = null
                        },
                        label = { Text("Шлюз (необязательно)") },
                        placeholder = { Text("192.168.1.1") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        isError = error != null && gateway.isNotBlank() && !isIpv4(gateway),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = vlan,
                        onValueChange = {
                            vlan = it.filter(Char::isDigit).take(4)
                            error = null
                        },
                        label = { Text("VLAN") },
                        placeholder = { Text("без тега") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = error != null && vlan.isNotBlank() && vlan.toIntOrNull() !in 1..4094,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = mac,
                        onValueChange = {
                            mac = it.uppercase().take(17)
                            error = null
                        },
                        label = { Text("MAC") },
                        placeholder = { Text("не менять") },
                        singleLine = true,
                        isError = error != null && mac.isNotBlank() && WakeOnLan.normalizeMac(mac) == null,
                        modifier = Modifier.weight(1.3f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "MAC можно оставить пустым — тогда адрес не изменится.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Firewall", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Включить firewall Proxmox для интерфейса",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = firewall, onCheckedChange = { firewall = it })
                }

                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ) {
                    Text(
                        if (isQemu) {
                            "IP записывается в $ipConfigKey и применяется cloud-init при следующей загрузке ВМ. " +
                                "Bridge должен существовать на узле."
                        } else {
                            "Изменения сети применятся после перезапуска контейнера. " +
                                "Bridge должен существовать на узле."
                        },
                        modifier = Modifier.padding(10.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val errorText = when {
                        bridge.isBlank() -> "Укажите bridge, например vmbr0"
                        mode == IpMode.Static && !isCidr(ip) ->
                            "IP: адрес с маской, например 192.168.1.50/24"
                        mode == IpMode.Static && gateway.isNotBlank() && !isIpv4(gateway) ->
                            "Шлюз: IPv4, например 192.168.1.1"
                        vlan.isNotBlank() && vlan.toIntOrNull() !in 1..4094 ->
                            "VLAN: число от 1 до 4094"
                        mac.isNotBlank() && WakeOnLan.normalizeMac(mac) == null ->
                            "MAC: 6 пар hex, например AA:BB:CC:DD:EE:FF"
                        else -> null
                    }
                    if (errorText != null) {
                        error = errorText
                    } else {
                        val updates = mutableMapOf<String, String>()
                        val netOptions = parseNetValue(netValue).toMutableMap()
                        netOptions["bridge"] = bridge.trim()
                        if (!isQemu && netOptions["name"].isNullOrBlank()) {
                            netOptions["name"] = "eth$interfaceIndex"
                        }
                        if (vlan.isNotBlank()) netOptions["tag"] = vlan.trim()
                        else netOptions.remove("tag")
                        if (firewall) netOptions["firewall"] = "1"
                        else netOptions.remove("firewall")
                        if (mac.isNotBlank()) {
                            val normalized = WakeOnLan.normalizeMac(mac)!!
                            if (isQemu) netOptions[modelKey] = normalized
                            else netOptions["hwaddr"] = normalized
                        }

                        if (isQemu) {
                            val ipOptions = parseNetValue(ipConfigValue).toMutableMap()
                            if (mode == IpMode.Dhcp) {
                                ipOptions["ip"] = "dhcp"
                                ipOptions.remove("gw")
                            } else {
                                ipOptions["ip"] = ip.trim()
                                if (gateway.isNotBlank()) ipOptions["gw"] = gateway.trim()
                                else ipOptions.remove("gw")
                            }
                            updates[ipConfigKey] = buildNetValue(ipOptions)
                        } else {
                            if (mode == IpMode.Dhcp) {
                                netOptions["ip"] = "dhcp"
                                netOptions.remove("gw")
                            } else {
                                netOptions["ip"] = ip.trim()
                                if (gateway.isNotBlank()) netOptions["gw"] = gateway.trim()
                                else netOptions.remove("gw")
                            }
                        }

                        updates[selectedKey] = buildNetValue(netOptions)
                        onSave(updates)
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
