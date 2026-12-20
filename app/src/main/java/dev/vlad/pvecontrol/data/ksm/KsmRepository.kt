package dev.vlad.pvecontrol.data.ksm

import dev.vlad.pvecontrol.data.model.KsmConfig
import dev.vlad.pvecontrol.data.model.KsmData
import dev.vlad.pvecontrol.data.net.PveException
import dev.vlad.pvecontrol.data.net.ProxmoxApi
import dev.vlad.pvecontrol.data.shell.NodeShell
import java.util.Base64

/** Reads and modifies KSM/ksmtuned on a node through a hidden shell session. */
class KsmRepository(api: ProxmoxApi) {

    private val shell = NodeShell(api)

    suspend fun load(node: String): KsmData {
        val result = shell.run(node, READ_SCRIPT, timeoutMs = 30_000L)
        if (result.exitCode != 0) {
            val detail = result.output.lineSequence().lastOrNull { it.isNotBlank() }
            throw PveException(detail ?: "Не удалось прочитать параметры KSM")
        }
        return parseKsm(result.output)
    }

    suspend fun saveConfig(node: String, data: KsmData, config: KsmConfig) {
        val content = mergeConfig(data.rawConfig, config)
        val encoded = Base64.getEncoder().encodeToString(content.toByteArray(Charsets.UTF_8))
        val script = buildString {
            appendLine("set -e")
            appendLine("TMP=\$(mktemp /etc/ksmtuned.conf.XXXXXX)")
            appendLine("trap 'rm -f \"\$TMP\"' EXIT")
            appendLine("printf '%s' '$encoded' | base64 -d > \"\$TMP\"")
            appendLine("chmod 644 \"\$TMP\"")
            appendLine("chown root:root \"\$TMP\" 2>/dev/null || true")
            appendLine("mv \"\$TMP\" /etc/ksmtuned.conf")
            appendLine("trap - EXIT")
            appendLine("if command -v ksmtuned >/dev/null 2>&1; then")
            appendLine("  systemctl restart ksmtuned")
            appendLine("  sleep 1")
            appendLine("  systemctl reload ksmtuned 2>/dev/null || true")
            appendLine("fi")
            appendLine("echo PVEC_KSM_SAVED")
        }
        val result = shell.run(node, script, timeoutMs = 30_000L)
        if (result.exitCode != 0 || !result.output.contains("PVEC_KSM_SAVED")) {
            val detail = result.output.lineSequence().lastOrNull { it.isNotBlank() }
            throw PveException(detail ?: "Не удалось сохранить параметры KSM")
        }
    }

    private fun parseKsm(output: String): KsmData {
        val sections = parseSections(output)
        val rawConfig = sections["CONF"].orEmpty()
            .lineSequence()
            .filterNot { it.trim() == "__MISSING__" }
            .joinToString("\n")
            .trimEnd('\n')
        val calc = parseKeyValues(sections["CALC"].orEmpty())
        val service = parseKeyValues(sections["SERVICE"].orEmpty())
        val sysfs = parseKeyValues(sections["SYSFS"].orEmpty())

        val config = KsmConfig(
            monitorInterval = calc["monitor_interval"]?.toIntOrNull() ?: 60,
            sleepMsec = calc["sleep_msec"]?.toIntOrNull() ?: 100,
            npagesBoost = calc["npages_boost"]?.toIntOrNull() ?: 300,
            npagesDecay = calc["npages_decay"]?.toIntOrNull() ?: -50,
            npagesMin = calc["npages_min"]?.toIntOrNull() ?: 64,
            npagesMax = calc["npages_max"]?.toIntOrNull() ?: 1250,
            thresCoef = calc["thres_coef"]?.toIntOrNull() ?: 20,
            thresConst = calc["thres_const"]?.toIntOrNull() ?: 2048
        )

        val sysfsExists = sections.containsKey("SYSFS") &&
            sections["SYSFS"].orEmpty().isNotBlank()
        val runMode = sysfs["run"]?.toIntOrNull() ?: 0
        val pagesShared = sysfs["pages_shared"]?.toLongOrNull() ?: 0L
        val pagesSharing = sysfs["pages_sharing"]?.toLongOrNull() ?: 0L
        val pagesUnshared = sysfs["pages_unshared"]?.toLongOrNull() ?: 0L
        val pagesVolatile = sysfs["pages_volatile"]?.toLongOrNull() ?: 0L
        val fullScans = sysfs["full_scans"]?.toLongOrNull() ?: 0L
        val pagesToScan = sysfs["pages_to_scan"]?.toIntOrNull() ?: 0
        val sleepMillisecs = sysfs["sleep_millisecs"]?.toIntOrNull() ?: 0
        val mergeAcrossNodes = sysfs["merge_across_nodes"]?.toIntOrNull() ?: 0

        val memTotalKb = calc["total_kb"]?.toLongOrNull() ?: 0L
        val freeKb = calc["free_kb"]?.toLongOrNull() ?: 0L
        val committedKb = calc["committed_kb"]?.toLongOrNull() ?: 0L
        val thresKb = calc["thres_kb"]?.toLongOrNull() ?: 0L
        val effectiveSleepMs = calc["effective_sleep_ms"]?.toIntOrNull() ?: 0
        val shouldRun = memTotalKb > 0 &&
            !(committedKb + thresKb < memTotalKb && freeKb > thresKb)

        val serviceState = service["active"].orEmpty()
        val enabledState = service["enabled"].orEmpty()

        return KsmData(
            installed = service["installed"] == "1",
            configExists = service["conf_exists"] == "1",
            rawConfig = rawConfig,
            config = config,
            serviceActive = serviceState == "active",
            serviceState = serviceState,
            serviceEnabled = enabledState == "enabled",
            serviceEnabledState = enabledState,
            runMode = runMode,
            pagesShared = pagesShared,
            pagesSharing = pagesSharing,
            pagesUnshared = pagesUnshared,
            pagesVolatile = pagesVolatile,
            fullScans = fullScans,
            pagesToScan = pagesToScan,
            sleepMillisecs = sleepMillisecs,
            mergeAcrossNodes = mergeAcrossNodes,
            memTotalKb = memTotalKb,
            freeKb = freeKb,
            committedKb = committedKb,
            thresKb = thresKb,
            effectiveSleepMs = effectiveSleepMs,
            psMetric = calc["ps_metric"].orEmpty(),
            shouldRun = shouldRun && (sysfsExists || runMode != 0)
        )
    }

    private fun parseSections(output: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        var current: String? = null
        val buffer = StringBuilder()
        for (line in output.replace("\r\n", "\n").replace('\r', '\n').lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("$MARKER:")) {
                val parts = trimmed.split(":")
                if (parts.size >= 3) {
                    val name = parts[1]
                    val kind = parts[2]
                    if (kind == "START") {
                        current = name
                        buffer.clear()
                    } else if (kind == "END" && current == name) {
                        result[name] = buffer.toString().trimEnd('\n')
                        current = null
                        buffer.clear()
                    }
                }
                continue
            }
            if (current != null) {
                buffer.append(line).append('\n')
            }
        }
        return result
    }

    private fun parseKeyValues(text: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            val idx = trimmed.indexOf('=')
            if (idx <= 0) continue
            val key = trimmed.substring(0, idx).trim()
            var value = trimmed.substring(idx + 1).trim()
            if (value.length >= 2 &&
                ((value.startsWith("\"") && value.endsWith("\"")) ||
                    (value.startsWith("'") && value.endsWith("'")))
            ) {
                value = value.substring(1, value.length - 1)
            }
            result[key] = value
        }
        return result
    }

    companion object {
        private const val MARKER = "@@PVE_KSM@@"

        /** Updates values in /etc/ksmtuned.conf while preserving comments and other lines. */
        fun mergeConfig(raw: String, config: KsmConfig): String {
            val updates = linkedMapOf(
                "KSM_MONITOR_INTERVAL" to config.monitorInterval.toString(),
                "KSM_SLEEP_MSEC" to config.sleepMsec.toString(),
                "KSM_NPAGES_BOOST" to config.npagesBoost.toString(),
                "KSM_NPAGES_DECAY" to config.npagesDecay.toString(),
                "KSM_NPAGES_MIN" to config.npagesMin.toString(),
                "KSM_NPAGES_MAX" to config.npagesMax.toString(),
                "KSM_THRES_COEF" to config.thresCoef.toString(),
                "KSM_THRES_CONST" to config.thresConst.toString()
            )
            val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
            val lines = normalized.split('\n').toMutableList()
            if (lines.isNotEmpty() && lines.last().isEmpty()) lines.removeAt(lines.size - 1)

            for ((key, value) in updates) {
                val activeRegex = Regex("^\\s*" + Regex.escape(key) + "\\s*=.*$")
                val anyRegex = Regex("^\\s*#?\\s*" + Regex.escape(key) + "\\s*=.*$")
                var index = lines.indexOfFirst { activeRegex.matches(it) }
                if (index < 0) index = lines.indexOfFirst { anyRegex.matches(it) }
                if (index >= 0) {
                    lines[index] = "$key=$value"
                } else {
                    lines.add("$key=$value")
                }
            }
            return lines.joinToString("\n").trimEnd('\n') + "\n"
        }

        private val READ_SCRIPT = """
            echo "$MARKER:CONF:START"
            if [ -f /etc/ksmtuned.conf ]; then
              cat /etc/ksmtuned.conf
            else
              echo "__MISSING__"
            fi
            echo "$MARKER:CONF:END"
            echo "$MARKER:SYSFS:START"
            if [ -d /sys/kernel/mm/ksm ]; then
              for f in run pages_shared pages_sharing pages_unshared pages_volatile full_scans pages_to_scan sleep_millisecs merge_across_nodes; do
                if [ -r "/sys/kernel/mm/ksm/${'$'}f" ]; then
                  printf '%s=%s\n' "${'$'}f" "${'$'}(cat "/sys/kernel/mm/ksm/${'$'}f" 2>/dev/null)"
                fi
              done
            fi
            echo "$MARKER:SYSFS:END"
            echo "$MARKER:SERVICE:START"
            if [ -f /etc/ksmtuned.conf ]; then echo "conf_exists=1"; else echo "conf_exists=0"; fi
            if command -v ksmtuned >/dev/null 2>&1; then echo "installed=1"; else echo "installed=0"; fi
            printf 'active=%s\n' "${'$'}(systemctl is-active ksmtuned 2>/dev/null || true)"
            printf 'enabled=%s\n' "${'$'}(systemctl is-enabled ksmtuned 2>/dev/null || true)"
            echo "$MARKER:SERVICE:END"
            echo "$MARKER:CALC:START"
            KSM_MONITOR_INTERVAL=
            KSM_NPAGES_BOOST=
            KSM_NPAGES_DECAY=
            KSM_NPAGES_MIN=
            KSM_NPAGES_MAX=
            KSM_SLEEP_MSEC=
            KSM_THRES_COEF=
            KSM_THRES_CONST=
            KSM_PS_METRIC=
            DEBUG=
            LOGFILE=
            if [ -f /etc/ksmtuned.conf ]; then . /etc/ksmtuned.conf 2>/dev/null || true; fi
            KSM_MONITOR_INTERVAL=${'$'}{KSM_MONITOR_INTERVAL:-60}
            KSM_NPAGES_BOOST=${'$'}{KSM_NPAGES_BOOST:-300}
            KSM_NPAGES_DECAY=${'$'}{KSM_NPAGES_DECAY:--50}
            KSM_NPAGES_MIN=${'$'}{KSM_NPAGES_MIN:-64}
            KSM_NPAGES_MAX=${'$'}{KSM_NPAGES_MAX:-1250}
            KSM_SLEEP_MSEC=${'$'}{KSM_SLEEP_MSEC:-100}
            KSM_THRES_COEF=${'$'}{KSM_THRES_COEF:-20}
            KSM_THRES_CONST=${'$'}{KSM_THRES_CONST:-2048}
            total=${'$'}(awk '/^MemTotal:/ {print ${'$'}2}' /proc/meminfo)
            thres=${'$'}(( total * KSM_THRES_COEF / 100 ))
            if [ "${'$'}KSM_THRES_CONST" -gt "${'$'}thres" ] 2>/dev/null; then thres=${'$'}KSM_THRES_CONST; fi
            sleep_ms=${'$'}(( KSM_SLEEP_MSEC * 16 * 1024 * 1024 / total ))
            if [ "${'$'}sleep_ms" -le 10 ]; then sleep_ms=10; fi
            free_kb=${'$'}(awk '/^(MemFree|Buffers|Cached):/ {free += ${'$'}2}; END {print free+0}' /proc/meminfo)
            metric=${'$'}{KSM_PS_METRIC:-pss}
            committed_kb=${'$'}(ps -C kvm -o "${'$'}metric" 2>/dev/null | awk 'NR>1 {sum += ${'$'}1}; END {print sum+0}')
            echo "total_kb=${'$'}total"
            echo "thres_kb=${'$'}thres"
            echo "effective_sleep_ms=${'$'}sleep_ms"
            echo "free_kb=${'$'}free_kb"
            echo "committed_kb=${'$'}committed_kb"
            echo "monitor_interval=${'$'}KSM_MONITOR_INTERVAL"
            echo "sleep_msec=${'$'}KSM_SLEEP_MSEC"
            echo "npages_boost=${'$'}KSM_NPAGES_BOOST"
            echo "npages_decay=${'$'}KSM_NPAGES_DECAY"
            echo "npages_min=${'$'}KSM_NPAGES_MIN"
            echo "npages_max=${'$'}KSM_NPAGES_MAX"
            echo "thres_coef=${'$'}KSM_THRES_COEF"
            echo "thres_const=${'$'}KSM_THRES_CONST"
            echo "debug=${'$'}{DEBUG:-}"
            echo "logfile=${'$'}{LOGFILE:-}"
            echo "ps_metric=${'$'}metric"
            echo "$MARKER:CALC:END"
            true
        """.trimIndent()
    }
}
