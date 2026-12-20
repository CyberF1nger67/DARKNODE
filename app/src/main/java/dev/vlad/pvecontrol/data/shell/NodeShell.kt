package dev.vlad.pvecontrol.data.shell

import dev.vlad.pvecontrol.data.net.PveException
import dev.vlad.pvecontrol.data.net.ProxmoxApi
import dev.vlad.pvecontrol.data.net.readableMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.Base64
import java.util.UUID

data class ShellResult(
    val output: String,
    val exitCode: Int
)

/**
 * Executes a shell script on a Proxmox node through a hidden termproxy session
 * (the same mechanism used by the web console). Requires root@pam login
 * with a password; Proxmox does not issue a termproxy session for API tokens.
 */
class NodeShell(private val api: ProxmoxApi) {

    suspend fun run(node: String, script: String, timeoutMs: Long = 30_000L): ShellResult {
        val token = "__PVECSH_" + UUID.randomUUID().toString().replace("-", "").take(16)
        val fullScript = buildString {
            append("printf '%s\\n' '").append(token).append("'\n")
            append("(\n").append(script).append("\n) 2>&1\n")
            append("rc=$?\n")
            append("printf '\\n%s:%s\\n' '").append(token).append("' \"\$rc\"\n")
        }
        val encoded = Base64.getEncoder().encodeToString(fullScript.toByteArray(Charsets.UTF_8))

        val term = api.createTermProxy(node, "login")
        val events = Channel<ShellEvent>(Channel.UNLIMITED)
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("${term.user}:${term.ticket}\n")
                events.trySend(ShellEvent.Opened)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                events.trySend(ShellEvent.Data(bytes.toByteArray()))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                events.trySend(ShellEvent.Data(text.toByteArray(Charsets.UTF_8)))
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                events.trySend(ShellEvent.Closed)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val message = when {
                    response != null -> "Ошибка подключения к консоли узла (HTTP ${response.code})"
                    t is java.io.EOFException -> "Соединение с узлом закрыто"
                    else -> t.readableMessage("Ошибка соединения с узлом")
                }
                events.trySend(ShellEvent.Failed(message))
            }
        }

        var socket: WebSocket? = null
        try {
            val ws = api.openTermWebSocket(node, term, listener)
            socket = ws
            val deadline = System.currentTimeMillis() + timeoutMs

            // 1. Wait for termproxy authentication confirmation ("OK").
            val hello = StringBuilder()
            while (true) {
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) throw PveException("Сервер не ответил на подключение консоли")
                val event = withTimeoutOrNull(left) { events.receive() }
                    ?: throw PveException("Сервер не ответил на подключение консоли")
                when (event) {
                    ShellEvent.Opened -> Unit
                    is ShellEvent.Data -> {
                        hello.append(String(event.bytes, Charsets.UTF_8))
                        if (hello.length >= 2) {
                            if (!hello.startsWith("OK")) {
                                throw PveException("Не удалось авторизоваться в консоли сервера")
                            }
                            break
                        }
                    }
                    ShellEvent.Closed -> throw PveException("Сервер закрыл соединение консоли")
                    is ShellEvent.Failed -> throw PveException(event.message)
                }
            }

            // 2. Disable echo in the Pty and send the script as base64.
            sendInput(ws, "stty -echo 2>/dev/null; stty cols 300 2>/dev/null\n")
            delay(220L)
            sendInput(ws, "eval \"\$(echo '$encoded' | base64 -d)\"\n")

            // 3. Read the output between the start and end markers.
            val raw = StringBuilder()
            var output = ""
            var exitCode = 0
            var finished = false
            val markerRegex = Regex(Regex.escape(token) + ":(\\d+)")

            while (!finished) {
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) throw PveException("Узел не ответил на команду за отведённое время")
                val event = withTimeoutOrNull(left) { events.receive() }
                    ?: throw PveException("Узел не ответил на команду за отведённое время")
                when (event) {
                    ShellEvent.Opened -> Unit
                    ShellEvent.Closed -> throw PveException("Соединение с узлом прервано")
                    is ShellEvent.Failed -> throw PveException(event.message)
                    is ShellEvent.Data -> {
                        raw.append(String(event.bytes, Charsets.UTF_8))
                        val text = raw.toString()
                        val first = text.indexOf(token)
                        if (first >= 0) {
                            val second = text.indexOf(token, first + token.length)
                            if (second > first) {
                                val tail = text.substring(second)
                                val match = markerRegex.find(tail)
                                if (match != null) {
                                    output = text.substring(first + token.length, second)
                                    exitCode = match.groupValues[1].toIntOrNull() ?: -1
                                    finished = true
                                }
                            }
                        }
                        if (raw.length > 200_000) {
                            // Guard against unexpectedly large output.
                            raw.delete(0, raw.length - 100_000)
                        }
                    }
                }
            }

            runCatching { sendInput(ws, "exit\n") }
            runCatching { ws.close(1000, "done") }
            return ShellResult(output = cleanOutput(output), exitCode = exitCode)
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            runCatching { socket?.cancel() }
        }
    }

    private fun sendInput(webSocket: WebSocket, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        webSocket.send("0:${bytes.size}:$text")
    }

    private fun cleanOutput(raw: String): String =
        ANSI_REGEX.replace(raw, "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(CTRL_REGEX, "")
            .trim('\n')

    private sealed interface ShellEvent {
        data object Opened : ShellEvent
        class Data(val bytes: ByteArray) : ShellEvent
        data object Closed : ShellEvent
        class Failed(val message: String) : ShellEvent
    }

    private companion object {
        val ANSI_REGEX = Regex(
            "\\x1B(?:\\[[0-?]*[ -/]*[@-~]|\\][^\\x07]*(?:\\x07|\\x1B\\\\)|[@-_])"
        )
        val CTRL_REGEX = Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]")
    }
}
