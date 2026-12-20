package dev.vlad.pvecontrol.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import dev.vlad.pvecontrol.ui.components.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import dev.vlad.pvecontrol.ui.components.OutlinedButton
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.vlad.pvecontrol.data.ProfileStore
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.model.AuthType
import dev.vlad.pvecontrol.data.model.ServerProfile
import dev.vlad.pvecontrol.ui.components.ConfirmDialog
import dev.vlad.pvecontrol.ui.components.HeroCard
import dev.vlad.pvecontrol.ui.components.IconTile
import dev.vlad.pvecontrol.ui.components.PveTopBar
import dev.vlad.pvecontrol.ui.components.SectionCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    store: ProfileStore,
    session: SessionManager,
    profileId: String?,
    autoConnect: Boolean = false,
    onBack: () -> Unit,
    onConnected: () -> Unit
) {
    val vm: LoginViewModel = viewModel(
        key = "login-${profileId ?: "new"}",
        factory = vmFactory { LoginViewModel(store, session) }
    )
    val state by vm.state.collectAsStateWithLifecycle()

    var loaded by remember { mutableStateOf<ServerProfile?>(null) }
    var initializing by rememberSaveable { mutableStateOf(profileId != null) }
    var autoStarted by rememberSaveable { mutableStateOf(false) }

    var name by rememberSaveable { mutableStateOf("") }
    var host by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf("8006") }
    var username by rememberSaveable { mutableStateOf("root") }
    var realm by rememberSaveable { mutableStateOf("pam") }
    var authType by rememberSaveable { mutableStateOf(AuthType.PASSWORD) }
    var password by rememberSaveable { mutableStateOf("") }
    var tokenId by rememberSaveable { mutableStateOf("") }
    var tokenSecret by rememberSaveable { mutableStateOf("") }
    var allowInsecure by rememberSaveable { mutableStateOf(true) }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.reset()
    }

    LaunchedEffect(profileId) {
        if (profileId != null) {
            val profile = vm.loadProfile(profileId)
            loaded = profile
            profile?.let {
                name = it.name
                host = it.host
                port = it.port.toString()
                username = it.username
                realm = it.realm
                authType = it.authType
                tokenId = it.tokenId.orEmpty()
                allowInsecure = it.allowInsecure
            }
        }
        initializing = false
    }

    LaunchedEffect(loaded) {
        val profile = loaded
        if (autoConnect && profile != null && !autoStarted) {
            autoStarted = true
            vm.connect(profile.toDraft())
        }
    }

    LaunchedEffect(state.connected) {
        if (state.connected) onConnected()
    }

    Scaffold(
        topBar = {
            PveTopBar(
                title = if (profileId == null) "Новый сервер" else "Подключение",
                subtitle = "Proxmox VE",
                onBack = onBack,
                actions = {
                    if (profileId != null) {
                        IconButton(onClick = { showDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Удалить сервер")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp)
        ) {
            if (initializing) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator()
                }
                return@Column
            }

            HeroCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        Icons.Default.Dns,
                        size = 40.dp,
                        tint = Color.White,
                        container = Color.White.copy(alpha = 0.08f)
                    )
                    Spacer(Modifier.size(12.dp))
                    Column {
                        Text(
                            "Proxmox VE",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        Text(
                            "Данные входа хранятся на устройстве в зашифрованном виде",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.Dns, size = 34.dp)
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Сервер",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Адрес панели Proxmox VE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название (необязательно)") },
                    placeholder = { Text("Домашний кластер") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Адрес сервера") },
                    placeholder = { Text("192.168.1.10 или pve.example.com") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )

                AnimatedVisibility(visible = host.trim().startsWith("http://", ignoreCase = true)) {
                    Text(
                        "Без HTTPS логин и пароль передаются по сети открыто. Используйте HTTP только в доверенной сети.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = port,
                        onValueChange = { input -> port = input.filter { it.isDigit() }.take(5) },
                        label = { Text("Порт") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(0.35f)
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Пользователь") },
                        placeholder = { Text("root или user@ldap") },
                        singleLine = true,
                        modifier = Modifier.weight(0.65f)
                    )
                }
                Spacer(Modifier.height(12.dp))

                RealmField(
                    realm = realm,
                    onRealmChange = { realm = it },
                    isUserWithRealm = username.contains('@')
                )
            }

            Spacer(Modifier.height(12.dp))

            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.Lock, size = 34.dp)
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Доступ",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Способ авторизации в Proxmox",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = authType == AuthType.PASSWORD,
                        onClick = { authType = AuthType.PASSWORD },
                        label = { Text("Пароль") }
                    )
                    FilterChip(
                        selected = authType == AuthType.TOKEN,
                        onClick = { authType = AuthType.TOKEN },
                        label = { Text("API-токен") }
                    )
                }
                Spacer(Modifier.height(12.dp))

                if (authType == AuthType.PASSWORD) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Пароль") },
                        placeholder = {
                            Text(if (loaded?.passwordEnc != null && password.isBlank()) "Сохранён — оставьте пустым" else "Пароль")
                        },
                        singleLine = true,
                        visualTransformation = if (passwordVisible) VisualTransformation.None
                        else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = tokenId,
                        onValueChange = { tokenId = it },
                        label = { Text("ID токена") },
                        placeholder = { Text("mobile") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = tokenSecret,
                        onValueChange = { tokenSecret = it },
                        label = { Text("Секрет токена") },
                        placeholder = {
                            Text(
                                if (loaded?.tokenSecretEnc != null && tokenSecret.isBlank())
                                    "Сохранён — оставьте пустым"
                                else
                                    "xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"
                            )
                        },
                        singleLine = true,
                        visualTransformation = if (passwordVisible) VisualTransformation.None
                        else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ) {
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                Icons.Default.Info,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "Токен создаётся в PVE: Datacenter → Permissions → API Tokens. " +
                                    "Для консоли нужен вход по паролю.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Самоподписанный сертификат",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "Разрешить подключение к серверу с самоподписанным TLS-сертификатом.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.size(10.dp))
                    Switch(
                        checked = allowInsecure,
                        onCheckedChange = { allowInsecure = it }
                    )
                }
            }

            AnimatedVisibility(visible = state.error != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = state.error.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            Button(
                onClick = {
                    vm.connect(
                        ServerDraft(
                            id = profileId,
                            name = name,
                            host = host,
                            port = port,
                            username = username,
                            realm = realm,
                            authType = authType,
                            password = password,
                            tokenId = tokenId,
                            tokenSecret = tokenSecret,
                            allowInsecure = allowInsecure
                        )
                    )
                },
                enabled = !state.loading && !initializing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (state.loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.size(10.dp))
                    Text("Подключение…")
                } else {
                    Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Подключиться", fontWeight = FontWeight.SemiBold)
                }
            }

            if (profileId != null) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showDelete = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Удалить сервер")
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    "Укажите адрес без порта — порт задаётся отдельно (по умолчанию 8006).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showDelete && profileId != null) {
        ConfirmDialog(
            title = "Удалить сервер?",
            text = "Сохранённые данные входа будут удалены.",
            confirmLabel = "Удалить",
            destructive = true,
            onConfirm = {
                vm.deleteProfile(profileId) { onBack() }
                showDelete = false
            },
            onDismiss = { showDelete = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RealmField(
    realm: String,
    onRealmChange: (String) -> Unit,
    isUserWithRealm: Boolean
) {
    val options = listOf("pam", "pve")
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = {
            if (!isUserWithRealm) expanded = !expanded
        }
    ) {
        OutlinedTextField(
            value = if (isUserWithRealm) "указан в логине" else realm,
            onValueChange = {},
            readOnly = true,
            enabled = !isUserWithRealm,
            label = { Text("Realm") },
            trailingIcon = {
                if (!isUserWithRealm) {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded && !isUserWithRealm,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onRealmChange(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

private fun ServerProfile.toDraft(): ServerDraft = ServerDraft(
    id = id,
    name = name,
    host = host,
    port = port.toString(),
    username = username,
    realm = realm,
    authType = authType,
    password = "",
    tokenId = tokenId.orEmpty(),
    tokenSecret = "",
    allowInsecure = allowInsecure
)
