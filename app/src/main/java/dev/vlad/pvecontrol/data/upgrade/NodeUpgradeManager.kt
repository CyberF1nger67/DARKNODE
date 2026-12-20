package dev.vlad.pvecontrol.data.upgrade

import dev.vlad.pvecontrol.data.net.PveException
import dev.vlad.pvecontrol.data.net.ProxmoxApi
import dev.vlad.pvecontrol.data.net.readableMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

/** Automatic package upgrade state for a node. */
data class NodeUpgradeState(
    val node: String? = null,
    val running: Boolean = false,
    val stage: String? = null,
    val detail: String? = null,
    val logLines: List<String> = emptyList(),
    val success: Boolean? = null,
    val message: String? = null,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
    val rebootSuggested: Boolean = false
)

/**
 * Runs `apt-get dist-upgrade` on a Proxmox node without showing a terminal to the user.
 *
 * The Proxmox API has no dedicated apt upgrade endpoint, so the app uses
 * the same mechanism as the web UI: POST /nodes/{node}/termproxy creates
 * a root shell session; the app connects to it over WebSocket, sends a
 * non-interactive command, and monitors the output and exit code.
 */
class NodeUpgradeManager(private val api: ProxmoxApi) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(NodeUpgradeState())
    val state: StateFlow<NodeUpgradeState> = _state

    private val startLock = Any()

    @Volatile
    private var activeSocket: WebSocket? = null

    /** Starts a node upgrade. Returns false if an upgrade is already running. */
    fun start(node: String): Boolean {
        synchronized(startLock) {
            if (_state.value.running) return false
            _state.value = NodeUpgradeState(
                node = node,
                running = true,
                stage = "Подключение к узлу…",
                startedAt = System.currentTimeMillis()
            )
        }
        scope.launch { performUpgrade(node) }
        return true
    }

    /** Closes the connection and cancels the background job when disconnecting from the server. */
    fun shutdown() {
        activeSocket?.cancel()
        scope.cancel()
    }

    private suspend fun performUpgrade(node: String) {
        var socket: WebSocket? = null
        var finalSuccess: Boolean? = null
        var finalMessage: String? = null
        var finalReboot = false
        var finalLog: List<String> = emptyList()

        try {
            val term = api.createTermProxy(node, "login")
            _state.update { it.copy(stage = "Подключение к консоли узла…") }

            val events = Channel<SocketEvent>(Channel.UNLIMITED)
            val listener = object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    // The first line is termproxy authentication (as in PVE xterm.js).
                    webSocket.send("${term.user}:${term.ticket}\n")
                    events.trySend(SocketEvent.Opened)
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    events.trySend(SocketEvent.Data(bytes.toByteArray()))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    events.trySend(SocketEvent.Data(text.toByteArray(Charsets.UTF_8)))
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    events.trySend(SocketEvent.Closed(reason, code))
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val message = when {
                        response != null -> "Ошибка подключения к консоли (HTTP ${response.code})"
                        t is java.io.EOFException -> "Соединение с узлом закрыто"
                        else -> t.readableMessage("Ошибка соединения с узлом")
                    }
                    events.trySend(SocketEvent.Failed(message))
                }
            }

            val ws = api.openTermWebSocket(node, term, listener)
            socket = ws
            activeSocket = ws

            // Wait for termproxy authentication confirmation ("OK").
            var okBuffer = ""
            var initialTail = ""
            val connectDeadline = System.currentTimeMillis() + 10_000L
            while (true) {
                val left = connectDeadline - System.currentTimeMillis()
                if (left <= 0) throw PveException("Сервер не ответил на подключение консоли")
                val event = withTimeoutOrNull(left) { events.receive() }
                    ?: throw PveException("Сервер не ответил на подключение консоли")
                when (event) {
                    SocketEvent.Opened -> Unit
                    is SocketEvent.Data -> {
                        okBuffer += String(event.bytes, Charsets.UTF_8)
                        if (okBuffer.startsWith("OK")) {
                            initialTail = okBuffer.removePrefix("OK")
                            break
                        }
                        if (okBuffer.length >= 2) {
                            throw PveException("Не удалось авторизоваться в консоли сервера")
                        }
                    }
                    is SocketEvent.Closed -> throw PveException("Сервер закрыл соединение консоли")
                    is SocketEvent.Failed -> throw PveException(event.message)
                }
            }

            val raw = StringBuilder()
            raw.append(initialTail)
            raw.append(readUntilPrompt(events, raw.toString()))

            _state.update { it.copy(stage = "Запуск обновления…") }

            // Disable input echo so the command itself does not appear in the log.
            sendInput(ws, "stty -echo\n")
            delay(250L)
            sendInput(ws, "$UPGRADE_COMMAND\n")

            var rawAll = raw.toString()
            var captured = false
            var stageSeen = false
            var logRaw = StringBuilder()
            var logLines: List<String> = emptyList()
            var detail: String? = null
            var doneCode: Int? = null
            var lastYesAt = 0L
            val runDeadline = System.currentTimeMillis() + 60 * 60_000L

            while (doneCode == null) {
                val left = runDeadline - System.currentTimeMillis()
                if (left <= 0) throw PveException("Превышено время ожидания обновления")
                val event = withTimeoutOrNull(left) { events.receive() }
                    ?: throw PveException("Превышено время ожидания обновления")

                when (event) {
                    SocketEvent.Opened -> Unit
                    is SocketEvent.Closed -> throw PveException("Сеанс обновления прерван")
                    is SocketEvent.Failed -> throw PveException(event.message)
                    is SocketEvent.Data -> {
                        val chunk = String(event.bytes, Charsets.UTF_8)
                        rawAll = (rawAll + chunk).takeLast(16_000)

                        if (captured) {
                            logRaw.append(chunk)
                            if (logRaw.length > 16_000) {
                                logRaw.delete(0, logRaw.length - 16_000)
                            }
                        }

                        val cleanAll = cleanTerminal(rawAll)

                        if (!captured && cleanAll.contains(START_MARKER)) {
                            captured = true
                            logRaw = StringBuilder(rawAll.substringAfter(START_MARKER, "").takeLast(16_000))
                            _state.update {
                                it.copy(stage = "Обновление списков пакетов…", detail = null)
                            }
                        }

                        if (captured && !stageSeen && cleanAll.contains(STAGE_MARKER)) {
                            stageSeen = true
                            logRaw = StringBuilder(rawAll.substringAfter(STAGE_MARKER, "").takeLast(16_000))
                            logLines = emptyList()
                            detail = null
                            _state.update {
                                it.copy(
                                    stage = "Установка обновлений…",
                                    detail = null,
                                    logLines = emptyList()
                                )
                            }
                        }

                        if (captured) {
                            val lines = exportLines(logRaw.toString())
                            val newDetail = findDetail(lines) ?: detail
                            if (lines != logLines || newDetail != detail) {
                                logLines = lines
                                detail = newDetail
                                _state.update { it.copy(logLines = lines, detail = detail) }
                            }
                        }

                        val doneMatch = DONE_REGEX.find(cleanAll)
                        if (doneMatch != null) {
                            doneCode = doneMatch.groupValues[1].toIntOrNull() ?: 0
                            break
                        }

                        // Fallback in case apt still asks for confirmation.
                        val cleanTail = cleanAll.takeLast(160)
                        val now = System.currentTimeMillis()
                        if (captured && PROMPT_YES_REGEX.containsMatchIn(cleanTail) && now - lastYesAt > 1500L) {
                            lastYesAt = now
                            sendInput(ws, "y\n")
                        }
                    }
                }
            }

            finalLog = logLines
            val exitCode = doneCode ?: -1
            finalSuccess = exitCode == 0
            finalReboot = KERNEL_REGEX.containsMatchIn(cleanTerminal(logRaw.toString()))

            finalMessage = if (exitCode != 0) {
                "Обновление завершилось с ошибкой (код $exitCode)"
            } else {
                val remaining = runCatching { api.aptUpdates(node).size }.getOrNull()
                when (remaining) {
                    0 -> "Система обновлена. Все пакеты актуальны."
                    null -> "Система обновлена."
                    else -> "Обновление завершено. Осталось обновлений: $remaining."
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            finalSuccess = false
            finalMessage = e.readableMessage("Не удалось обновить систему")
            finalLog = _state.value.logLines
        } finally {
            activeSocket = null
            runCatching { socket?.cancel() }
        }

        _state.update {
            it.copy(
                running = false,
                stage = null,
                detail = null,
                logLines = finalLog,
                success = finalSuccess,
                message = finalMessage,
                finishedAt = System.currentTimeMillis(),
                rebootSuggested = finalReboot
            )
        }
    }

    /** Reads output until the shell prompt appears (or until the 4-second timeout). */
    private suspend fun readUntilPrompt(
        events: Channel<SocketEvent>,
        initial: String
    ): String {
        val collected = StringBuilder()
        val deadline = System.currentTimeMillis() + 4000L
        if (PROMPT_REGEX.containsMatchIn(cleanTerminal(initial))) return ""

        while (true) {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) break
            val event = withTimeoutOrNull(left) { events.receive() } ?: break
            when (event) {
                SocketEvent.Opened -> Unit
                is SocketEvent.Data -> {
                    val text = String(event.bytes, Charsets.UTF_8)
                    collected.append(text)
                    if (PROMPT_REGEX.containsMatchIn(cleanTerminal(initial + collected))) break
                }
                is SocketEvent.Closed -> throw PveException("Сервер закрыл соединение консоли")
                is SocketEvent.Failed -> throw PveException(event.message)
            }
        }
        return collected.toString()
    }

    private fun sendInput(webSocket: WebSocket, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        webSocket.send("0:${bytes.size}:$text")
    }

    private fun exportLines(rawSegment: String): List<String> =
        cleanTerminal(rawSegment)
            .lineSequence()
            .map { it.trimEnd() }
            .filter { it.isNotBlank() }
            .filter { it.any(Char::isLetterOrDigit) }
            .filterNot { it.contains("M=__PVEC;") }
            .filterNot { it == START_MARKER || it == STAGE_MARKER || DONE_REGEX.containsMatchIn(it) }
            .map { if (it.length > 180) it.take(180) else it }
            .toList()
            .takeLast(10)

    private fun findDetail(lines: List<String>): String? {
        for (line in lines.asReversed()) {
            SETUP_REGEX.find(line)?.let { match ->
                return "Настройка: ${match.groupValues[1].take(64)}"
            }
            UNPACKING_REGEX.find(line)?.let { match ->
                return "Распаковка: ${match.groupValues[1].take(64)}"
            }
        }
        return null
    }

    private sealed interface SocketEvent {
        data object Opened : SocketEvent
        class Data(val bytes: ByteArray) : SocketEvent
        data class Closed(val reason: String, val code: Int) : SocketEvent
        data class Failed(val message: String) : SocketEvent
    }

    private companion object {
        const val START_MARKER = "__PVEC_START__"
        const val STAGE_MARKER = "__PVEC_STAGE__"
        val DONE_REGEX = Regex("__PVEC_DONE_(\\d+)__")

        val ANSI_REGEX = Regex(
            "\\x1B(?:\\[[0-?]*[ -/]*[@-~]|\\][^\\x07]*(?:\\x07|\\x1B\\\\)|[@-_])"
        )
        val CTRL_REGEX = Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]")

        val PROMPT_REGEX = Regex("(?:^|\\n)[^\\n]*[#$]\\s")
        val PROMPT_YES_REGEX = Regex(
            "(?:\\[Y/n\\]|\\(y/N\\)|\\[yes/no\\]|Do you want to continue\\?)\\s*$",
            RegexOption.IGNORE_CASE
        )
        val SETUP_REGEX = Regex("^Setting up\\s+([^\\s(]+)")
        val UNPACKING_REGEX = Regex("^Unpacking\\s+([^\\s(]+)")
        val KERNEL_REGEX = Regex("(?im)^\\s*Setting up\\s+\\S*(?:kernel|linux-image)\\S*")

        val UPGRADE_COMMAND =
            "M=__PVEC; export LC_ALL=C LANG=C DEBIAN_FRONTEND=noninteractive APT_LISTCHANGES_FRONTEND=none; " +
                "echo \${M}_START__; " +
                "apt-get update; " +
                "echo \${M}_STAGE__; " +
                "apt-get -y -o Dpkg::Options::=--force-confdef " +
                "-o Dpkg::Options::=--force-confold -o Dpkg::Use-Pty=0 dist-upgrade; " +
                "rc=\$?; echo \${M}_DONE_\${rc}__; exit \$rc"

        fun cleanTerminal(raw: String): String =
            ANSI_REGEX.replace(raw, "")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replace(CTRL_REGEX, "")
    }
}
