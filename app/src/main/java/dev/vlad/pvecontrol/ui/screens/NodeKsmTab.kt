package dev.vlad.pvecontrol.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.vlad.pvecontrol.data.model.KsmConfig
import dev.vlad.pvecontrol.data.model.KsmData
import dev.vlad.pvecontrol.ui.components.Button
import dev.vlad.pvecontrol.ui.components.ErrorState
import dev.vlad.pvecontrol.ui.components.IconTile
import dev.vlad.pvecontrol.ui.components.LoadingState
import dev.vlad.pvecontrol.ui.components.OutlinedButton
import dev.vlad.pvecontrol.ui.components.SectionCard
import dev.vlad.pvecontrol.ui.components.StatusBadge
import dev.vlad.pvecontrol.ui.components.TextButton
import dev.vlad.pvecontrol.ui.formatBytes
import dev.vlad.pvecontrol.ui.formatPercent
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun KsmTab(
    vm: KsmViewModel,
    state: KsmUiState,
    modifier: Modifier = Modifier
) {
    var showEdit by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.refresh()
        while (true) {
            delay(20_000)
            vm.poll()
        }
    }

    val data = state.data
    when {
        !state.canShell -> KsmLockedCard(modifier)

        state.loading && data == null -> LoadingState(modifier)

        state.error != null && data == null -> ErrorState(
            message = state.error,
            modifier = modifier,
            onRetry = { vm.refresh() }
        )

        data == null -> LoadingState(modifier)

        else -> LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            state.error?.let { message ->
                item {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            message,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            item {
                KsmStatusCard(data)
            }

            item {
                KsmThresholdCard(data)
            }

            item {
                KsmParamsCard(
                    data = data,
                    saving = state.saving,
                    canEdit = state.busyAction == null && !state.saving,
                    onEdit = { showEdit = true }
                )
            }

            item {
                KsmServiceCard(
                    data = data,
                    state = state,
                    onAction = { action, title -> vm.serviceAction(action, title) }
                )
            }
        }
    }

    if (showEdit && data != null) {
        KsmEditDialog(
            initial = data.config,
            onDismiss = { showEdit = false },
            onSave = { config ->
                vm.saveConfig(config)
                showEdit = false
            }
        )
    }
}

@Composable
private fun KsmLockedCard(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Default.Lock, size = 42.dp)
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "KSM недоступен",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Для просмотра и настройки KSM войдите под root@pam с паролем. " +
                            "С API-токеном эти данные недоступны.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SectionCard {
            Text(
                "Что такое KSM",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "KSM объединяет одинаковые участки памяти виртуальных машин и экономит ОЗУ. " +
                    "Служба ksmtuned сама включает его, когда памяти не хватает, " +
                    "и выключает, когда её снова достаточно.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KsmStatusCard(data: KsmData) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.Memory, size = 40.dp)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "KSM — экономия памяти",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Объединение одинаковых страниц памяти виртуальных машин",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StatusBadge(
                status = if (data.running) "running" else "stopped",
                label = if (data.running) "KSM включён" else "KSM выключен"
            )
            StatusBadge(
                status = if (data.serviceActive) "running" else "stopped",
                label = when {
                    !data.installed -> "Служба не найдена"
                    data.serviceActive -> "Служба работает"
                    else -> "Служба остановлена"
                }
            )
        }
        if (!data.installed) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Служба KSM не установлена на узле — изменить настройки нельзя.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KsmStat(
                label = "Сэкономлено памяти",
                value = formatBytes(data.savingsBytes),
                modifier = Modifier.weight(1f)
            )
            KsmStat(
                label = "Объединено страниц",
                value = formatCount(data.pagesSharing),
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KsmStat(
                label = "Уникальных страниц",
                value = formatCount(data.pagesShared),
                modifier = Modifier.weight(1f)
            )
            KsmStat(
                label = "Проходов сканера",
                value = formatCount(data.fullScans),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun KsmThresholdCard(data: KsmData) {
    val totalBytes = data.memTotalKb * 1024L
    val thresBytes = data.thresKb * 1024L
    val freeBytes = data.freeKb * 1024L
    val committedBytes = data.committedKb * 1024L

    val message = when {
        data.shouldRun && data.running -> "KSM включён — свободной памяти мало"
        data.shouldRun -> "KSM должен включиться — свободной памяти мало"
        data.running -> "KSM скоро выключится — памяти уже достаточно"
        else -> "KSM не нужен — свободной памяти достаточно"
    }

    SectionCard {
        Text(
            "Когда включается KSM",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "KSM включается, когда свободной памяти меньше порога " +
                "или виртуальные машины заняли почти всю память.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        KsmInfoRow("Всего памяти", formatBytes(totalBytes))
        KsmInfoRow(
            "Порог включения",
            "${formatBytes(thresBytes)} (${formatPercent(data.thresPercent)} памяти)"
        )
        KsmInfoRow(
            "Свободно сейчас",
            "${formatBytes(freeBytes)} (${formatPercent(data.freePercent)} памяти)"
        )
        KsmInfoRow("Занято виртуальными машинами", formatBytes(committedBytes))
        Spacer(Modifier.height(10.dp))
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (data.shouldRun) {
                Color(0xFF2E9E6B).copy(alpha = 0.14f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            }
        ) {
            Text(
                message,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = if (data.shouldRun) Color(0xFF2E9E6B) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun KsmParamsCard(
    data: KsmData,
    saving: Boolean,
    canEdit: Boolean,
    onEdit: () -> Unit
) {
    val config = data.config
    val params = listOf(
        KsmParam(
            title = "Порог свободной памяти",
            value = "${config.thresCoef}%",
            hint = "Доля памяти, при которой включается KSM. Чем больше — тем раньше он запустится."
        ),
        KsmParam(
            title = "Минимальный порог",
            value = formatBytes(config.thresConst * 1024L),
            hint = "Порог не может быть меньше этого значения."
        ),
        KsmParam(
            title = "Базовая пауза сканирования",
            value = "${config.sleepMsec} мс",
            hint = "Для сервера с 16 ГБ памяти. На этом узле — ${data.effectiveSleepMs} мс."
        ),
        KsmParam(
            title = "Интервал проверки",
            value = "${config.monitorInterval} с",
            hint = "Как часто служба проверяет, хватает ли памяти."
        ),
        KsmParam(
            title = "Минимум страниц за проход",
            value = config.npagesMin.toString(),
            hint = "Сколько страниц минимум просматривать за один раз."
        ),
        KsmParam(
            title = "Максимум страниц за проход",
            value = config.npagesMax.toString(),
            hint = "Сколько страниц максимум просматривать за один раз."
        ),
        KsmParam(
            title = "Ускорение при нехватке памяти",
            value = "+${config.npagesBoost}",
            hint = "На сколько увеличить проход, если памяти мало."
        ),
        KsmParam(
            title = "Замедление при избытке памяти",
            value = config.npagesDecay.toString(),
            hint = "На сколько уменьшить проход, если памяти достаточно."
        )
    )

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.Tune, size = 32.dp)
            Spacer(Modifier.size(8.dp))
            Text(
                "Настройки KSM",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            if (data.configExists) {
                "Файл /etc/ksmtuned.conf на узле"
            } else {
                "Файл настроек не найден — используются значения по умолчанию"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        params.forEachIndexed { index, param ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 2.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        param.title,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.size(12.dp))
                    Text(
                        param.value,
                        modifier = Modifier.padding(top = 1.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    param.hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        if (saving) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text(
                    "Сохранение…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            OutlinedButton(
                onClick = onEdit,
                enabled = canEdit && data.installed,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Text(
                    "Изменить настройки",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun KsmServiceCard(
    data: KsmData,
    state: KsmUiState,
    onAction: (String, String) -> Unit
) {
    SectionCard {
        Text(
            "Служба KSM",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Сама включает KSM при нехватке памяти. Если её остановить, " +
                "уже запущенный KSM продолжит работать.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        KsmInfoRow(
            "Служба",
            when {
                !data.installed -> "не найдена"
                data.serviceActive -> "работает"
                else -> "остановлена"
            }
        )
        KsmInfoRow(
            "Автозапуск",
            when (data.serviceEnabledState) {
                "enabled" -> "включён"
                "disabled" -> "выключен"
                "static" -> "статический"
                else -> data.serviceEnabledState.ifBlank { "—" }
            }
        )
        if (state.busyAction != null) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    "Выполняется…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        val busy = state.busyAction != null || state.saving || !data.installed
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (data.serviceActive) {
                OutlinedButton(
                    onClick = { onAction("restart", "Перезапуск службы KSM") },
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text(
                        "Перезапустить",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                        fontWeight = FontWeight.Medium
                    )
                }
                OutlinedButton(
                    onClick = { onAction("stop", "Остановка службы KSM") },
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(
                        "Остановить",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                        fontWeight = FontWeight.Medium
                    )
                }
            } else {
                Button(
                    onClick = { onAction("start", "Запуск службы KSM") },
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text(
                        "Запустить",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                        fontWeight = FontWeight.Medium
                    )
                }
                OutlinedButton(
                    onClick = { onAction("restart", "Перезапуск службы KSM") },
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text(
                        "Перезапустить",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

private data class KsmParam(
    val title: String,
    val value: String,
    val hint: String
)

@Composable
private fun KsmStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.heightIn(min = 84.dp),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun KsmInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            modifier = Modifier.weight(1.15f),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun KsmEditDialog(
    initial: KsmConfig,
    onDismiss: () -> Unit,
    onSave: (KsmConfig) -> Unit
) {
    var interval by remember(initial) { mutableStateOf(initial.monitorInterval.toString()) }
    var sleep by remember(initial) { mutableStateOf(initial.sleepMsec.toString()) }
    var boost by remember(initial) { mutableStateOf(initial.npagesBoost.toString()) }
    var decay by remember(initial) { mutableStateOf(initial.npagesDecay.toString()) }
    var minPages by remember(initial) { mutableStateOf(initial.npagesMin.toString()) }
    var maxPages by remember(initial) { mutableStateOf(initial.npagesMax.toString()) }
    var thresCoef by remember(initial) { mutableStateOf(initial.thresCoef.toString()) }
    var thresConst by remember(initial) { mutableStateOf(initial.thresConst.toString()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Настройки KSM") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "После сохранения служба KSM перезапустится и применит новые значения.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                KsmNumberField(
                    label = "Порог памяти, %",
                    hint = "От 1 до 90%. Чем больше, тем раньше включается KSM",
                    value = thresCoef,
                    onValueChange = { thresCoef = it; error = null }
                )
                KsmNumberField(
                    label = "Минимальный порог, КБ",
                    hint = "2048 КБ = 2 МБ",
                    value = thresConst,
                    onValueChange = { thresConst = it; error = null }
                )
                KsmNumberField(
                    label = "Пауза сканирования, мс",
                    hint = "Для сервера с 16 ГБ ОЗУ",
                    value = sleep,
                    onValueChange = { sleep = it; error = null }
                )
                KsmNumberField(
                    label = "Интервал проверки, с",
                    hint = "Как часто проверять память",
                    value = interval,
                    onValueChange = { interval = it; error = null }
                )
                KsmNumberField(
                    label = "Минимум страниц",
                    hint = "За один проход",
                    value = minPages,
                    onValueChange = { minPages = it; error = null }
                )
                KsmNumberField(
                    label = "Максимум страниц",
                    hint = "За один проход",
                    value = maxPages,
                    onValueChange = { maxPages = it; error = null }
                )
                KsmNumberField(
                    label = "Ускорение сканирования",
                    hint = "Прибавка при нехватке памяти",
                    value = boost,
                    onValueChange = { boost = it; error = null }
                )
                KsmNumberField(
                    label = "Замедление сканирования",
                    hint = "Отрицательное число",
                    value = decay,
                    onValueChange = { decay = it; error = null },
                    allowNegative = true
                )
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val coef = thresCoef.trim().toIntOrNull()
                    val cst = thresConst.trim().toIntOrNull()
                    val sl = sleep.trim().toIntOrNull()
                    val iv = interval.trim().toIntOrNull()
                    val minP = minPages.trim().toIntOrNull()
                    val maxP = maxPages.trim().toIntOrNull()
                    val bst = boost.trim().toIntOrNull()
                    val dcy = decay.trim().toIntOrNull()
                    val message = when {
                        coef == null || coef !in 1..90 ->
                            "Порог свободной памяти: целое число от 1 до 90"
                        cst == null || cst < 0 ->
                            "Минимальный порог: целое число не меньше 0"
                        sl == null || sl < 0 ->
                            "Базовая пауза: целое число не меньше 0"
                        iv == null || iv < 1 ->
                            "Интервал проверки: целое число не меньше 1"
                        minP == null || minP < 1 ->
                            "Минимум страниц: целое число не меньше 1"
                        maxP == null || maxP < minP ->
                            "Максимум страниц должен быть не меньше минимума"
                        bst == null || bst < 0 ->
                            "Ускорение: целое число не меньше 0"
                        dcy == null || dcy > 0 ->
                            "Замедление: целое число не больше 0"
                        else -> null
                    }
                    if (message != null) {
                        error = message
                    } else {
                        onSave(
                            KsmConfig(
                                monitorInterval = iv!!,
                                sleepMsec = sl!!,
                                npagesBoost = bst!!,
                                npagesDecay = dcy!!,
                                npagesMin = minP!!,
                                npagesMax = maxP!!,
                                thresCoef = coef!!,
                                thresConst = cst!!
                            )
                        )
                    }
                }
            ) { Text("Сохранить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

@Composable
private fun KsmNumberField(
    label: String,
    hint: String,
    value: String,
    onValueChange: (String) -> Unit,
    allowNegative: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            val allowed = if (allowNegative) {
                input.matches(Regex("^-?\\d*$"))
            } else {
                input.all { it.isDigit() }
            }
            if (allowed) onValueChange(input)
        },
        label = { Text(label) },
        supportingText = { Text(hint, style = MaterialTheme.typography.labelSmall) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(4.dp))
}

private fun formatCount(value: Long): String =
    String.format(Locale.getDefault(), "%,d", value).replace('\u00A0', ' ')
