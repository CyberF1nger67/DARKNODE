package dev.vlad.pvecontrol.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import dev.vlad.pvecontrol.ui.components.Button
import dev.vlad.pvecontrol.ui.components.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vlad.pvecontrol.data.SettingsStore
import dev.vlad.pvecontrol.data.ThemeMode
import dev.vlad.pvecontrol.data.monitor.AlertMonitor
import dev.vlad.pvecontrol.data.monitor.AlertMonitorScheduler
import dev.vlad.pvecontrol.ui.theme.AccentPalettes
import dev.vlad.pvecontrol.ui.components.HeroCard
import dev.vlad.pvecontrol.ui.components.IconTile
import dev.vlad.pvecontrol.ui.components.PveTopBar
import dev.vlad.pvecontrol.ui.components.SectionCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AboutScreen(settings: SettingsStore, onBack: () -> Unit) {
    val context = LocalContext.current
    val appSettings by settings.settings.collectAsStateWithLifecycle()
    var permissionRequested by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var checkResult by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun checkPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    var hasNotificationPermission by remember { mutableStateOf(checkPermission()) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
        if (granted) {
            settings.setNotificationsEnabled(true)
            AlertMonitorScheduler.schedule(context)
        } else {
            settings.setNotificationsEnabled(false)
            AlertMonitorScheduler.cancel(context)
        }
    }
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
    Scaffold(
        topBar = {
            PveTopBar(
                title = "Настройки",
                subtitle = "Оформление, уведомления, о приложении",
                onBack = onBack
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HeroCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        Icons.Default.Dns,
                        size = 48.dp,
                        tint = Color.White,
                        container = Color.White.copy(alpha = 0.08f)
                    )
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "DARKNODE",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        Text(
                            "Неофициальный клиент Proxmox VE",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                    Text(
                        if (versionName.isBlank()) "PVE" else "v$versionName",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                        ),
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }
            }

            SectionCard {
                SectionTitle(Icons.Default.Palette, "Оформление")
                Spacer(Modifier.size(12.dp))
                Text(
                    "Тема",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.size(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        ThemeMode.SYSTEM to "Системная",
                        ThemeMode.LIGHT to "Светлая",
                        ThemeMode.DARK to "Тёмная"
                    ).forEach { (mode, title) ->
                        FilterChip(
                            selected = appSettings.themeMode == mode,
                            onClick = { settings.setThemeMode(mode) },
                            label = { Text(title) }
                        )
                    }
                }
                Spacer(Modifier.size(12.dp))
                Text(
                    "Акцентный цвет",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.size(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AccentPalettes.forEach { palette ->
                        FilterChip(
                            selected = appSettings.accent == palette.id,
                            onClick = { settings.setAccent(palette.id) },
                            label = { Text(palette.title) },
                            leadingIcon = {
                                Box(
                                    Modifier
                                        .size(14.dp)
                                        .background(palette.swatch, CircleShape)
                                )
                            }
                        )
                    }
                }
            }

            SectionCard {
                SectionTitle(Icons.Default.Notifications, "Уведомления")
                Spacer(Modifier.size(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Оповещать о проблемах",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "Падение узла или гостя, заполнение диска от 90%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.size(10.dp))
                    Switch(
                        checked = appSettings.notificationsEnabled && hasNotificationPermission,
                        onCheckedChange = { checked ->
                            when {
                                !checked -> {
                                    settings.setNotificationsEnabled(false)
                                    AlertMonitorScheduler.cancel(context)
                                }
                                hasNotificationPermission -> {
                                    settings.setNotificationsEnabled(true)
                                    AlertMonitorScheduler.schedule(context)
                                }
                                else -> {
                                    permissionRequested = true
                                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                        }
                    )
                }
                if (permissionRequested && !hasNotificationPermission) {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        "Без разрешения на уведомления оповещения не будут приходить.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.size(8.dp))
                    Button(
                        onClick = {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Разрешить уведомления")
                    }
                }
                if (appSettings.notificationsEnabled && hasNotificationPermission) {
                    Spacer(Modifier.size(10.dp))
                    OutlinedButton(
                        onClick = {
                            checking = true
                            checkResult = null
                            scope.launch {
                                checkResult = try {
                                    withContext(Dispatchers.IO) { AlertMonitor.check(context) }
                                } catch (e: Throwable) {
                                    "Не удалось проверить: ${e.message ?: "сетевая ошибка"}"
                                }
                                checking = false
                            }
                        },
                        enabled = !checking,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (checking) "Проверка…" else "Проверить сейчас")
                    }
                    checkResult?.let { result ->
                        Spacer(Modifier.size(6.dp))
                        Text(
                            result,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    "Проверка раз в 15 минут для последнего открытого сервера. " +
                        "Нужен доступ к серверу без ручного запуска приложения.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SectionCard {
                SectionTitle(Icons.Default.CheckCircle, "Возможности")
                Spacer(Modifier.size(10.dp))
                Feature("Несколько серверов с сохранением данных входа")
                Feature("Обзор узлов кластера: CPU, память, диски, uptime")
                Feature("Автообновление открытых экранов и статусов после действий")
                Feature("Виртуальные машины и LXC-контейнеры")
                Feature("Создание ВМ и контейнеров: VMID, ресурсы, шаблон или ISO, сеть")
                Feature("Загрузка шаблонов LXC из каталога Proxmox, ISO и облачных образов ВМ")
                Feature("Запуск, выключение, перезагрузка и принудительная остановка гостей")
                Feature("Выключение и перезагрузка самого сервера Proxmox")
                Feature(
                    "Таймер выключения узла на сервере (systemd по SSH) — " +
                        "срабатывает, даже если телефон выключен или недоступен"
                )
                Feature("Wake on LAN: включение сервера magic-пакетом")
                Feature("Изменение параметров ВМ и контейнеров: имя, память, ядра, метки")
                Feature("Понятный мастер параметров: поиск, категории и подсказки")
                Feature("Отдельное окно настройки IP, bridge, VLAN и MAC")
                Feature("Мастер дисков и точек монтирования: хранилище, размер, путь и опции")
                Feature("Полное редактирование всех параметров LXC: сеть, mp, DNS, features, lxc.*")
                Feature("Изменение размера дисков")
                Feature("Клонирование, миграция между узлами и резервные копии")
                Feature("Удаление гостей с подтверждением по VMID")
                Feature("Консоль noVNC / xterm.js с экранной клавиатурой и спецклавишами")
                Feature("Снимки: создание, откат, удаление")
                Feature("Список задач узла и хранилищ")
                Feature("Настройки сервера: описание, DNS, часовой пояс")
                Feature("Сеть узла: bridge, VLAN, IP, MTU и применение конфигурации")
                Feature("Управление службами Proxmox и ключом подписки")
                Feature("KSM на узле: пороги включения, параметры ksmtuned и управление службой")
                Feature("Тёмная тема и выбор акцентного цвета")
                Feature("Уведомления о падении узла или гостя и заполнении диска")
                Feature(
                    "Обновления системы: список пакетов, проверка репозиториев и " +
                        "автоматическая установка без терминала и подтверждений"
                )
            }

            SectionCard {
                SectionTitle(Icons.Default.Lock, "Безопасность")
                Spacer(Modifier.size(10.dp))
                Text(
                    "Пароли и секреты API-токенов шифруются ключом Android Keystore и сохраняются только на этом устройстве. " +
                        "Подключение идёт напрямую к вашему серверу Proxmox по HTTPS. Приложение не отправляет данные третьим лицам.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SectionCard {
                SectionTitle(Icons.AutoMirrored.Filled.Login, "Как подключиться")
                Spacer(Modifier.size(10.dp))
                Text(
                    "1. Укажите IP-адрес или домен сервера Proxmox и порт (по умолчанию 8006).\n" +
                        "2. Войдите как пользователь PVE, например root@pam, либо создайте API-токен: " +
                        "Datacenter → Permissions → API Tokens.\n" +
                        "3. Если используется самоподписанный сертификат, оставьте соответствующий переключатель включённым.\n" +
                        "4. Для веб-консоли нужен вход по паролю — API-токен не создаёт сессию для браузера.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ) {
                Text(
                    "Proxmox VE — товарный знак Proxmox Server Solutions GmbH. " +
                        "Приложение не связано с Proxmox и использует официальный HTTP API.",
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon, size = 32.dp, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun Feature(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Icon(
            Icons.Default.Check,
            contentDescription = null,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(14.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
