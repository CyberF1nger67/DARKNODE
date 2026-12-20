package dev.vlad.pvecontrol.ui.screens

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.model.ServerProfile
import dev.vlad.pvecontrol.ui.components.PveTopBar

private val TerminalBackground = Color(0xFF0A0E13)
private val TerminalBar = Color(0xFF0F151C)
private val TerminalBorder = Color(0xFF26303C)
private val TerminalKey = Color(0xFFD3DCE7)

@Composable
fun ConsoleScreen(
    session: SessionManager,
    node: String,
    type: String,
    vmid: Int,
    guestName: String,
    onBack: () -> Unit
) {
    val profile = session.profile
    val ticket = session.ticket
    val url = remember(node, type, vmid) {
        profile?.let { consoleUrl(it, node, type, vmid) }
    }

    var loading by remember { mutableStateOf(true) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var keyboardRequest by remember { mutableIntStateOf(0) }
    var sslBlocked by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var showKeyBar by rememberSaveable { mutableStateOf(true) }
    Box(Modifier.fillMaxSize()) {
        // In landscape orientation with the keyboard open, the window becomes
        // very short; we hide the app bar and special keys panel to give space to the terminal.
        val compactForIme = LocalConfiguration.current.orientation ==
            Configuration.ORIENTATION_LANDSCAPE &&
            WindowInsets.ime.getBottom(LocalDensity.current) > 0

        Scaffold(
            topBar = {
                if (!compactForIme) {
                    PveTopBar(
                        title = guestName,
                        subtitle = if (type == "upgrade") {
                            "Обновление пакетов · $node"
                        } else {
                            "${if (type == "qemu") "ВМ" else "Консоль"} · $node"
                        },
                        onBack = onBack,
                        actions = {
                            IconButton(
                                onClick = {
                                    keyboardRequest++
                                    webView?.requestFocus()
                                }
                            ) {
                                Icon(
                                    Icons.Default.Keyboard,
                                    contentDescription = "Показать клавиатуру"
                                )
                            }
                            IconButton(onClick = { reloadKey++ }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Перезагрузить")
                            }
                        }
                    )
                }
            }
        ) { padding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
            ) {
                if (profile == null || ticket == null || url == null) {
                    ConsoleUnavailable()
                } else if (sslBlocked) {
                    Text(
                        "Сертификат сервера не принят. Включите «Самоподписанный сертификат» в настройках сервера.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                    )
                } else {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .background(TerminalBackground)
                    ) {
                        Box(Modifier.weight(1f)) {
                            ConsoleWebView(
                                url = url,
                                ticket = ticket,
                                allowInsecure = profile.allowInsecure,
                                reloadKey = reloadKey,
                                keyboardRequest = keyboardRequest,
                                onLoading = { loading = it },
                                onSslBlocked = { sslBlocked = true },
                                onReady = { webView = it }
                            )
                            if (loading) {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .align(Alignment.TopCenter)
                                )
                            }
                        }
                        if (showKeyBar && !compactForIme) {
                            ConsoleKeyBar(
                                onKey = { key -> sendConsoleKey(webView, key) },
                                onHide = { showKeyBar = false }
                            )
                        } else if (!compactForIme) {
                            Surface(
                                color = TerminalBar,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(34.dp)
                                        .clickable { showKeyBar = true }
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Спецклавиши",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TerminalKey.copy(alpha = 0.65f)
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Icon(
                                        Icons.Default.KeyboardArrowUp,
                                        contentDescription = "Показать спецклавиши",
                                        tint = TerminalKey.copy(alpha = 0.65f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConsoleUnavailable() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(56.dp)
                .background(
                    MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(12.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Terminal,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Консоль недоступна",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            "Вход в веб-консоль возможен только при авторизации по паролю. " +
                "При использовании API-токена Proxmox не выдаёт сессионный ticket для WebView.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ConsoleWebView(
    url: String,
    ticket: String,
    allowInsecure: Boolean,
    reloadKey: Int,
    keyboardRequest: Int,
    onLoading: (Boolean) -> Unit,
    onSslBlocked: () -> Unit,
    onReady: (WebView?) -> Unit
) {
    var lastReloadKey by remember { mutableIntStateOf(reloadKey) }
    var lastKeyboardRequest by remember { mutableIntStateOf(keyboardRequest) }
    var createdWebView by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            createdWebView?.stopLoading()
            createdWebView?.destroy()
            createdWebView = null
            onReady(null)
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                // The Proxmox console page has no meta viewport. In overview mode
                // WebView stretches it to 980 CSS pixels, so
                // html/body with height:100% get zero height and the terminal
                // stays blank. We load the page at the device width.
                settings.loadWithOverviewMode = false
                settings.useWideViewPort = false
                settings.setSupportZoom(false)
                settings.mediaPlaybackRequiresUserGesture = false
                setBackgroundColor(android.graphics.Color.rgb(10, 14, 19))
                isFocusable = true
                isFocusableInTouchMode = true

                CookieManager.getInstance().apply {
                    setAcceptCookie(true)
                    setCookie(url, "PVEAuthCookie=$ticket; path=/")
                    flush()
                }

                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        onLoading(true)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        onLoading(false)
                        view?.evaluateJavascript(CONSOLE_INIT_JS, null)
                    }

                    override fun onReceivedSslError(
                        view: WebView?,
                        handler: SslErrorHandler?,
                        error: SslError?
                    ) {
                        if (allowInsecure) {
                            handler?.proceed()
                        } else {
                            handler?.cancel()
                            onSslBlocked()
                        }
                    }
                }
                webChromeClient = WebChromeClient()
                loadUrl(url)
                createdWebView = this
                onReady(this)
            }
        },
        update = { view ->
            if (reloadKey != lastReloadKey) {
                lastReloadKey = reloadKey
                view.loadUrl(url)
            }
            if (keyboardRequest != lastKeyboardRequest) {
                lastKeyboardRequest = keyboardRequest
                view.requestFocus()
                val imm = view.context
                    .getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                    as android.view.inputmethod.InputMethodManager
                imm.showSoftInput(view, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                view.evaluateJavascript(
                    "window.__pveFocusConsole && window.__pveFocusConsole(true)",
                    null
                )
            }
        }
    )
}

/** Special keys that are missing from the Android on-screen keyboard. */
@Composable
private fun ConsoleKeyBar(
    onKey: (ConsoleKey) -> Unit,
    onHide: () -> Unit
) {
    Column {
        HorizontalDivider(color = TerminalBorder)
        Surface(color = TerminalBar, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .padding(start = 8.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ConsoleKey.entries.forEach { key ->
                        KeyCap(key.label) { onKey(key) }
                    }
                }
                IconButton(
                    onClick = onHide,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = "Скрыть спецклавиши",
                        tint = TerminalKey.copy(alpha = 0.65f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyCap(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(30.dp)
            .widthIn(min = 30.dp)
            .background(Color(0xFF1A222C), RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            ),
            color = TerminalKey,
            maxLines = 1
        )
    }
}

private enum class ConsoleKey(
    val label: String,
    val key: String,
    val code: String,
    val keyCode: Int,
    val ctrl: Boolean = false
) {
    Esc("Esc", "Escape", "Escape", 27),
    Tab("Tab", "Tab", "Tab", 9),
    CtrlC("Ctrl+C", "c", "KeyC", 67, ctrl = true),
    Left("←", "ArrowLeft", "ArrowLeft", 37),
    Up("↑", "ArrowUp", "ArrowUp", 38),
    Down("↓", "ArrowDown", "ArrowDown", 40),
    Right("→", "ArrowRight", "ArrowRight", 39),
    Enter("↵", "Enter", "Enter", 13)
}

private fun sendConsoleKey(webView: WebView?, key: ConsoleKey) {
    if (webView == null) return
    val js = """
        (function() {
          var key = '${key.key}';
          var code = '${key.code}';
          var keyCode = ${key.keyCode};
          var ctrl = ${key.ctrl};
          var el = document.querySelector('.xterm-helper-textarea');
          if (!el) el = document.activeElement;
          if (!el || el === document.body) {
            el = document.querySelector('textarea, input, canvas') || document.body;
          }
          if (el && el.focus) el.focus();
          function fire(type) {
            var ev = new KeyboardEvent(type, {
              key: key,
              code: code,
              keyCode: keyCode,
              which: keyCode,
              bubbles: true,
              cancelable: true,
              ctrlKey: ctrl
            });
            try {
              Object.defineProperty(ev, 'keyCode', { get: function() { return keyCode; } });
              Object.defineProperty(ev, 'which', { get: function() { return keyCode; } });
            } catch (e) {}
            (el || document).dispatchEvent(ev);
          }
          fire('keydown');
          fire('keyup');
        })();
    """.trimIndent()
    webView.evaluateJavascript(js, null)
}

private const val CONSOLE_INIT_JS = """
(function() {
  if (window.__pveConsoleMobile) return;
  window.__pveConsoleMobile = true;

  // The xterm.js/noVNC page has no meta viewport, and html/body use
  // height:100%. In Android WebView, percentage height may evaluate to 0,
  // so we set the height explicitly in pixels and notify xterm.js about the resize.
  var lastViewportHeight = -1;
  function fixViewport(force) {
    var h = window.innerHeight || document.documentElement.clientHeight;
    if (!h) return;
    var changed = h !== lastViewportHeight;
    if (changed) {
      lastViewportHeight = h;
      document.documentElement.style.height = h + 'px';
      if (document.body) document.body.style.height = h + 'px';
      var wrap = document.getElementById('wrap');
      if (wrap) wrap.style.height = h + 'px';
    }
    if (changed || force) {
      window.scrollTo(0, 0);
      window.dispatchEvent(new Event('resize'));
    }
  }
  fixViewport(true);
  window.addEventListener('resize', function() { fixViewport(false); });
  setTimeout(function() { fixViewport(true); }, 250);
  setTimeout(function() { fixViewport(true); }, 1000);

  // The terminal is too large by default on a phone: we reduce the
  // xterm.js font size and save it in localStorage so it applies immediately
  // when the terminal is created, including after reloading the console.
  var COMPACT_FONT_SIZE = 11;
  var COMPACT_LINE_HEIGHT = 1.05;
  function applyCompactTerminal() {
    try {
      localStorage.setItem('pve-xterm-fontSize', String(COMPACT_FONT_SIZE));
      localStorage.setItem('pve-xterm-lineHeight', String(COMPACT_LINE_HEIGHT));
    } catch (e) {}
    var t = window.term;
    if (!t || !t.options) return;
    var changed = false;
    if (Number(t.options.fontSize) !== COMPACT_FONT_SIZE) {
      t.options.fontSize = COMPACT_FONT_SIZE;
      changed = true;
    }
    if (Number(t.options.lineHeight) !== COMPACT_LINE_HEIGHT) {
      t.options.lineHeight = COMPACT_LINE_HEIGHT;
      changed = true;
    }
    if (changed) {
      try {
        var addons = t._addonManager && t._addonManager._addons;
        if (addons) {
          for (var i = 0; i < addons.length; i++) {
            var inst = addons[i] && addons[i].instance;
            if (inst && typeof inst.fit === 'function') inst.fit();
          }
        }
      } catch (e) {}
      window.dispatchEvent(new Event('resize'));
    }
  }
  applyCompactTerminal();
  setTimeout(applyCompactTerminal, 300);
  setTimeout(applyCompactTerminal, 1200);

  // xterm.js in PVE enables the WebGL renderer if WebView reports support
  // for WebGL. On some Android devices and in software rendering this produces
  // a blank black terminal, so we switch to the DOM renderer.
  function preferDomRenderer() {
    if (window.__pveDomRendererPreferred) return;
    try {
      var t = window.term;
      var addons = t && t._addonManager && t._addonManager._addons;
      if (!addons) return;
      for (var i = 0; i < addons.length; i++) {
        var inst = addons[i] && addons[i].instance;
        if (inst && inst._renderer) {
          inst.dispose();
          window.__pveDomRendererPreferred = true;
          window.dispatchEvent(new Event('resize'));
          return;
        }
      }
    } catch (e) {}
  }
  preferDomRenderer();
  setTimeout(preferDomRenderer, 250);
  setTimeout(preferDomRenderer, 1000);

  // The LXC console connects to an existing tty: without input, getty does not
  // redraw the login prompt and the terminal looks empty. We send
  // one Enter after connecting (we do not touch upgrade/cmd consoles).
  var nudgeAttempts = 0;
  var nudgeDone = false;
  function nudgeLxcConsole() {
    if (nudgeDone || nudgeAttempts++ > 20) return;
    if (!/[?&]console=lxc(&|$)/.test(location.search)) return;
    try {
      if (window.state === 3 && window.socket && window.socket.readyState === 1) {
        window.socket.send('0:1:\r');
        nudgeDone = true;
        return;
      }
    } catch (e) {}
    setTimeout(nudgeLxcConsole, 500);
  }
  setTimeout(nudgeLxcConsole, 500);

  function consoleInput() {
    return document.querySelector('.xterm-helper-textarea')
      || document.querySelector('textarea')
      || document.querySelector('input');
  }

  window.__pveFocusConsole = function(force) {
    var el = consoleInput();
    if (!el) {
      var canvas = document.querySelector('canvas');
      if (canvas) {
        canvas.setAttribute('tabindex', '0');
        canvas.focus();
        return true;
      }
      return false;
    }
    if (force) {
      try { el.blur(); } catch (e) {}
    }
    el.focus();
    if (force && el.click) el.click();
    return true;
  };

  function focusOnTap(event) {
    var target = event.target;
    if (!target) return;
    var tag = target.tagName;
    if (tag === 'TEXTAREA' || tag === 'INPUT' || tag === 'SELECT') return;
    if (target.closest && target.closest('button, a, select, .xterm-helper-textarea')) return;
    setTimeout(function() {
      var active = document.activeElement;
      if (active && (active.tagName === 'TEXTAREA' || active.tagName === 'INPUT')) return;
      window.__pveFocusConsole(false);
    }, 60);
  }

  document.addEventListener('touchend', focusOnTap, { passive: true });
})();
"""

private fun consoleUrl(profile: ServerProfile, node: String, type: String, vmid: Int): String {
    val scheme = if (profile.host.startsWith("http://", ignoreCase = true)) "http" else "https"
    val host = profile.host
        .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
        .trimEnd('/')
        .substringBefore('/')
    if (type == "upgrade") {
        return "$scheme://$host:${profile.port}/?console=upgrade&xtermjs=1&node=$node&cmd=upgrade"
    }
    val console = if (type == "qemu") {
        "console=kvm&novnc=1"
    } else {
        "console=lxc&xtermjs=1"
    }
    return "$scheme://$host:${profile.port}/?$console&vmid=$vmid&node=$node&resize=off&cmd="
}
