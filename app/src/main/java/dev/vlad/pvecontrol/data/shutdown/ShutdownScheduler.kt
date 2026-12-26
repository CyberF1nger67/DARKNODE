package dev.vlad.pvecontrol.data.shutdown

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.UIKeyboardInteractive
import com.jcraft.jsch.UserInfo
import dev.vlad.pvecontrol.data.model.AuthType
import dev.vlad.pvecontrol.data.model.ServerProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Properties

/** A user-facing error while managing the server-side shutdown timer. */
class ShutdownTimerException(message: String) : Exception(message)

/** State of the shutdown timer stored on the Proxmox node. */
sealed interface ServerShutdownTimer {
    data class Active(val epoch: Long) : ServerShutdownTimer
    data class Stale(val epoch: Long?) : ServerShutdownTimer
    data object None : ServerShutdownTimer
}

/**
 * Creates and cancels a one-shot shutdown timer on the Proxmox node itself.
 *
 * The app connects over SSH (root, port 22) with the password saved in the
 * profile and writes a persistent systemd unit pair:
 * `/etc/systemd/system/darknode-shutdown-<node>.timer` and `.service`.
 * The timer is managed by the server's own systemd, so it fires even when the
 * phone is switched off or has no network. Only the two unit files and a small
 * epoch file are written; no background service or package is installed.
 * For a clustered node different from the SSH host, the service sends the
 * shutdown command through pvesh on the SSH host.
 */
object ShutdownScheduler {

    private const val SSH_PORT = 22
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val COMMAND_TIMEOUT_MS = 15_000
    private val NODE_NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")

    /** True when the profile has the root password needed for SSH management. */
    fun isProfileReady(profile: ServerProfile?): Boolean {
        if (profile == null) return false
        return profile.authType == AuthType.PASSWORD &&
            !profile.passwordEnc.isNullOrBlank() &&
            profile.username.substringBefore('@').let { it.isBlank() || it == "root" }
    }

    /** Installs or replaces the one-shot shutdown timer for the given node. */
    suspend fun schedule(profile: ServerProfile, node: String, triggerAt: Long): Long =
        withContext(Dispatchers.IO) {
            validateNode(node)
            if (triggerAt <= System.currentTimeMillis() + 1_000L) {
                throw ShutdownTimerException("Выберите время в будущем")
            }
            val triggerSeconds = triggerAt / 1_000L
            val output = runScript(profile, buildScheduleScript(node, triggerSeconds))
            val epochSeconds = output.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("OK:") }
                ?.removePrefix("OK:")
                ?.toLongOrNull()
            if (epochSeconds == null || epochSeconds <= 0L) {
                throw ShutdownTimerException("Не удалось установить таймер на сервере")
            }
            epochSeconds * 1_000L
        }

    /** Removes the server-side shutdown timer of the given node. */
    suspend fun cancel(profile: ServerProfile, node: String) = withContext(Dispatchers.IO) {
        validateNode(node)
        val output = runScript(profile, buildCancelScript(node))
        if (output.lineSequence().none { it.trim() == "OK" }) {
            throw ShutdownTimerException("Не удалось удалить таймер на сервере")
        }
    }

    /** Reads the timer actually installed on the server for the given node. */
    suspend fun query(profile: ServerProfile, node: String): ServerShutdownTimer =
        withContext(Dispatchers.IO) {
            validateNode(node)
            val output = runScript(profile, buildStatusScript(node))
            val line = output.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("ACTIVE:") || it.startsWith("STALE:") }
                ?: return@withContext ServerShutdownTimer.None
            when {
                line.startsWith("ACTIVE:") -> {
                    val epoch = line.removePrefix("ACTIVE:")
                        .toLongOrNull()
                        ?.takeIf { it > 0L }
                        ?.times(1_000L)
                    if (epoch != null) ServerShutdownTimer.Active(epoch)
                    else ServerShutdownTimer.Stale(null)
                }
                else -> ServerShutdownTimer.Stale(
                    line.removePrefix("STALE:")
                        .toLongOrNull()
                        ?.takeIf { it > 0L }
                        ?.times(1_000L)
                )
            }
        }

    private fun validateNode(node: String) {
        if (!NODE_NAME.matches(node)) {
            throw ShutdownTimerException("Недопустимое имя узла: $node")
        }
    }

    private fun unitName(node: String): String = "darknode-shutdown-$node"

    private fun unitService(node: String): String =
        "/etc/systemd/system/${unitName(node)}.service"

    private fun unitTimer(node: String): String =
        "/etc/systemd/system/${unitName(node)}.timer"

    private fun epochFile(node: String): String = "/etc/${unitName(node)}.epoch"

    private fun buildScheduleScript(node: String, triggerSeconds: Long): String {
        val unit = unitName(node)
        val servicePath = unitService(node)
        val timerPath = unitTimer(node)
        val epochPath = epochFile(node)
        return """
        #!/bin/sh
        set -eu
        if [ "${'$'}(id -u)" != "0" ]; then
          echo "ERR_ROOT"
          exit 12
        fi
        EPOCH=$triggerSeconds
        NOW=${'$'}(date +%s)
        if [ "${'$'}EPOCH" -le "${'$'}NOW" ]; then
          echo "ERR_TIME"
          exit 10
        fi
        CAL=${'$'}(date -d "@${'$'}EPOCH" '+%Y-%m-%d %H:%M:%S')
        cat > '$servicePath' <<'UNIT'
        [Unit]
        Description=DARKNODE scheduled shutdown of node $node

        [Service]
        Type=oneshot
        ExecStart=/bin/sh -c 'if [ "${'$'}(hostname -s)" = "$node" ]; then /usr/bin/systemctl --no-block poweroff; else /usr/bin/pvesh create /nodes/$node/status --command shutdown; fi'
        UNIT
        cat > '$timerPath' <<UNIT
        [Unit]
        Description=DARKNODE scheduled shutdown of node $node

        [Timer]
        OnCalendar=${'$'}CAL
        AccuracySec=1s
        Unit=$unit.service
        Persistent=false
        RemainAfterElapse=no

        [Install]
        WantedBy=timers.target
        UNIT
        printf '%s\n' "${'$'}EPOCH" > '$epochPath'
        systemctl daemon-reload
        if ! systemctl enable $unit.timer >/dev/null 2>&1; then
          echo "ERR_TIMER"
          exit 11
        fi
        if ! systemctl restart $unit.timer >/dev/null 2>&1; then
          echo "ERR_TIMER"
          exit 11
        fi
        if ! systemctl is-active --quiet $unit.timer; then
          echo "ERR_TIMER"
          exit 11
        fi
        echo "OK:${'$'}EPOCH"
        """.trimIndent()
    }

    private fun buildCancelScript(node: String): String {
        val unit = unitName(node)
        val servicePath = unitService(node)
        val timerPath = unitTimer(node)
        val epochPath = epochFile(node)
        return """
        #!/bin/sh
        set -eu
        if [ "${'$'}(id -u)" != "0" ]; then
          echo "ERR_ROOT"
          exit 12
        fi
        systemctl disable --now $unit.timer >/dev/null 2>&1 || true
        rm -f '$timerPath' '$servicePath' '$epochPath'
        systemctl daemon-reload
        echo "OK"
        """.trimIndent()
    }

    private fun buildStatusScript(node: String): String {
        val unit = unitName(node)
        val timerPath = unitTimer(node)
        val epochPath = epochFile(node)
        return """
        #!/bin/sh
        if [ "${'$'}(id -u)" != "0" ]; then
          echo "ERR_ROOT"
          exit 12
        fi
        if [ -f '$timerPath' ] && [ -f '$epochPath' ]; then
          EPOCH=${'$'}(cat '$epochPath' 2>/dev/null || true)
          NOW=${'$'}(date +%s)
          if [ -n "${'$'}EPOCH" ] && [ "${'$'}EPOCH" -gt "${'$'}NOW" ]; then
            if systemctl is-active --quiet $unit.timer; then
              echo "ACTIVE:${'$'}EPOCH"
              exit 0
            fi
          fi
          echo "STALE:${'$'}EPOCH"
          exit 0
        fi
        echo "NONE"
        """.trimIndent()
    }

    private fun runScript(profile: ServerProfile, script: String): String {
        val password = profile.password()
        if (profile.authType != AuthType.PASSWORD || password.isNullOrEmpty()) {
            throw ShutdownTimerException(
                "Для серверного таймера нужен вход по паролю (профиль root@pam)"
            )
        }
        if (profile.username.substringBefore('@').isNotBlank() &&
            profile.username.substringBefore('@') != "root"
        ) {
            throw ShutdownTimerException("Нужен SSH-доступ под root (профиль root@pam)")
        }
        val host = profileHost(profile)
        val session = try {
            JSch().getSession("root", host, SSH_PORT).apply {
                setPassword(password)
                userInfo = PasswordUserInfo(password)
                setTimeout(COMMAND_TIMEOUT_MS)
                setConfig(
                    Properties().apply {
                        put("StrictHostKeyChecking", "no")
                        put("PreferredAuthentications", "password,keyboard-interactive")
                    }
                )
            }
        } catch (e: JSchException) {
            throw mapSshError(e, host)
        }

        try {
            session.connect(CONNECT_TIMEOUT_MS)
            val channel = session.openChannel("exec") as ChannelExec
            val encoded = Base64.getEncoder()
                .encodeToString(script.toByteArray(StandardCharsets.UTF_8))
            channel.setCommand("echo $encoded | base64 -d | sh")
            channel.setInputStream(null)
            val stderr = ByteArrayOutputStream()
            channel.setErrStream(stderr)
            val stdout = ByteArrayOutputStream()
            val input = channel.inputStream
            channel.connect(CONNECT_TIMEOUT_MS)

            val buffer = ByteArray(4096)
            val startedAt = System.currentTimeMillis()
            while (true) {
                while (input.available() > 0) {
                    val read = input.read(buffer)
                    if (read > 0) stdout.write(buffer, 0, read)
                }
                if (channel.isClosed) {
                    while (input.available() > 0) {
                        val read = input.read(buffer)
                        if (read > 0) stdout.write(buffer, 0, read)
                    }
                    break
                }
                if (System.currentTimeMillis() - startedAt > COMMAND_TIMEOUT_MS) {
                    throw ShutdownTimerException("Сервер не ответил на SSH-команду")
                }
                Thread.sleep(40)
            }
            val exitCode = channel.exitStatus
            val output = String(stdout.toByteArray(), StandardCharsets.UTF_8)
            val error = String(stderr.toByteArray(), StandardCharsets.UTF_8).trim()
            if (exitCode != 0) {
                val marker = output.lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.startsWith("ERR_") }
                val markerMessage = when (marker) {
                    "ERR_ROOT" -> "Нужен SSH-доступ под root (профиль root@pam)"
                    "ERR_TIME" -> "Время выключения уже прошло на сервере"
                    "ERR_TIMER" -> "Не удалось запустить таймер на сервере"
                    else -> null
                }
                if (markerMessage != null) throw ShutdownTimerException(markerMessage)
                val detail = error.lineSequence()
                    .map { it.trim() }
                    .lastOrNull { it.isNotBlank() }
                    ?.take(160)
                    .orEmpty()
                throw ShutdownTimerException(
                    if (detail.isNotBlank()) "Ошибка на сервере: $detail"
                    else "Ошибка SSH-команды на сервере (код $exitCode)"
                )
            }
            return output
        } catch (e: ShutdownTimerException) {
            throw e
        } catch (e: JSchException) {
            throw mapSshError(e, host)
        } catch (e: Exception) {
            throw ShutdownTimerException(
                e.message?.takeIf { it.isNotBlank() } ?: "Ошибка SSH-соединения"
            )
        } finally {
            session.disconnect()
        }
    }

    private fun profileHost(profile: ServerProfile): String = profile.host
        .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
        .trimEnd('/')
        .substringBefore('/')
        .substringBefore(':')
        .trim()

    private fun mapSshError(error: JSchException, host: String): ShutdownTimerException {
        val message = error.message.orEmpty()
        val lower = message.lowercase()
        val friendly = when {
            lower.contains("auth fail") || lower.contains("auth cancel") ||
                lower.contains("userauth") ->
                "Не удалось войти по SSH. Проверьте пароль root@pam и доступ по SSH."
            lower.contains("connection refused") ->
                "SSH-сервер отклонил подключение (порт $SSH_PORT)."
            lower.contains("timeout") || lower.contains("timed out") ->
                "SSH-сервер $host не отвечает (порт $SSH_PORT)."
            lower.contains("no route to host") || lower.contains("network is unreachable") ->
                "SSH-сервер $host недоступен по сети (порт $SSH_PORT)."
            lower.contains("unknownhost") ->
                "Не удалось найти сервер $host."
            lower.contains("algorithm") || lower.contains("kex") ->
                "Не удалось согласовать SSH-соединение: $message"
            else -> "Ошибка SSH: $message"
        }
        return ShutdownTimerException(friendly)
    }

    private class PasswordUserInfo(private val password: String) : UserInfo, UIKeyboardInteractive {
        override fun getPassphrase(): String? = null
        override fun getPassword(): String = password
        override fun promptPassword(message: String?): Boolean = true
        override fun promptPassphrase(message: String?): Boolean = false
        override fun promptYesNo(message: String?): Boolean = false
        override fun showMessage(message: String?) = Unit
        override fun promptKeyboardInteractive(
            destination: String?,
            name: String?,
            instruction: String?,
            prompt: Array<out String>?,
            echo: BooleanArray?
        ): Array<String> = Array(prompt?.size ?: 0) { password }
    }
}
