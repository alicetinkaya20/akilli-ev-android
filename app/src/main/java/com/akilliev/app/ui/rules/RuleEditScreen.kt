package com.akilliev.app.ui.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akilliev.app.model.AutomationRule
import com.akilliev.app.model.CommandKind
import com.akilliev.app.model.CompareOperator
import com.akilliev.app.model.Device
import com.akilliev.app.model.SceneAction
import com.akilliev.app.model.SerializableCommand
import com.akilliev.app.model.TriggerMetric
import com.akilliev.app.model.TriggerType
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RuleEditScreen(
    devices: List<Device>,
    editing: AutomationRule?,
    onSave: (AutomationRule) -> Unit,
    onBack: () -> Unit,
) {
    var name by remember { mutableStateOf(editing?.name ?: "") }
    var triggerType by remember { mutableStateOf(editing?.triggerType ?: TriggerType.DEVICE_STATE) }
    var triggerDeviceId by remember { mutableStateOf(editing?.triggerDeviceId ?: devices.firstOrNull()?.id ?: "") }
    var metric by remember { mutableStateOf(editing?.metric ?: TriggerMetric.PM25) }
    var operator by remember { mutableStateOf(editing?.operator ?: CompareOperator.GREATER_THAN) }
    var thresholdText by remember { mutableStateOf((editing?.threshold ?: 100.0).let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }) }
    var hourText by remember { mutableStateOf((editing?.hour ?: 23).toString().padStart(2, '0')) }
    var minuteText by remember { mutableStateOf((editing?.minute ?: 0).toString().padStart(2, '0')) }
    var daysOfWeek by remember { mutableStateOf(editing?.daysOfWeek ?: setOf(1, 2, 3, 4, 5, 6, 7)) }

    var targetDeviceId by remember { mutableStateOf(editing?.action?.deviceId ?: devices.lastOrNull()?.id ?: "") }
    var commandKind by remember { mutableStateOf(editing?.action?.command?.type ?: CommandKind.SET_POWER) }
    var powerOn by remember { mutableStateOf(editing?.action?.command?.powerOn ?: true) }
    var modeText by remember { mutableStateOf(editing?.action?.command?.mode ?: "cool") }
    var temperature by remember { mutableFloatStateOf((editing?.action?.command?.temperature ?: 24.0).toFloat()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (editing == null) "Yeni kural" else "Kuralı düzenle") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Kural adı (örn. Hava kirlenince fanı aç)") },
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Tetikleyici (Eğer…)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TriggerType.entries.forEach { t ->
                    FilterChip(selected = triggerType == t, onClick = { triggerType = t }, label = { Text(t.label) })
                }
            }

            if (triggerType == TriggerType.DEVICE_STATE) {
                Text("Kaynak cihaz", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    devices.forEach { d ->
                        FilterChip(
                            selected = triggerDeviceId == d.id,
                            onClick = { triggerDeviceId = d.id },
                            label = { Text(d.name) },
                        )
                    }
                }
                Text("Ölçüm", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TriggerMetric.entries.forEach { m ->
                        FilterChip(selected = metric == m, onClick = { metric = m }, label = { Text(m.label) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompareOperator.entries.forEach { op ->
                        FilterChip(selected = operator == op, onClick = { operator = op }, label = { Text("${op.symbol} (${op.label})") })
                    }
                }
                OutlinedTextField(
                    value = thresholdText,
                    onValueChange = { thresholdText = it },
                    label = { Text("Eşik değer ${if (metric.unit.isNotBlank()) "(${metric.unit})" else "(1=Açık, 0=Kapalı)"}") },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = hourText,
                        onValueChange = { hourText = it.filter(Char::isDigit).take(2) },
                        label = { Text("Saat (00-23)") },
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = minuteText,
                        onValueChange = { minuteText = it.filter(Char::isDigit).take(2) },
                        label = { Text("Dakika (00-59)") },
                        modifier = Modifier.weight(1f),
                    )
                }
                Text("Günler", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = daysOfWeek.size == 7,
                        onClick = { daysOfWeek = setOf(1, 2, 3, 4, 5, 6, 7) },
                        label = { Text("Her gün") },
                    )
                    FilterChip(
                        selected = daysOfWeek == setOf(1, 2, 3, 4, 5),
                        onClick = { daysOfWeek = setOf(1, 2, 3, 4, 5) },
                        label = { Text("Hafta içi") },
                    )
                    (1..7).forEach { day ->
                        val active = day in daysOfWeek
                        FilterChip(
                            selected = active,
                            onClick = {
                                daysOfWeek = if (active && daysOfWeek.size > 1) daysOfWeek - day else daysOfWeek + day
                            },
                            label = { Text(AutomationRule.DAY_SHORT_NAMES[day] ?: "") },
                        )
                    }
                }
            }

            HorizontalDivider()

            Text("Aksiyon (Bunu yap…)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                devices.forEach { d ->
                    FilterChip(
                        selected = targetDeviceId == d.id,
                        onClick = { targetDeviceId = d.id },
                        label = { Text(d.name) },
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    CommandKind.SET_POWER,
                    CommandKind.SET_MODE,
                    CommandKind.SET_TEMPERATURE,
                    CommandKind.START_CLEANING,
                    CommandKind.RETURN_TO_DOCK,
                ).forEach { ck ->
                    FilterChip(selected = commandKind == ck, onClick = { commandKind = ck }, label = { Text(ck.label) })
                }
            }

            when (commandKind) {
                CommandKind.SET_POWER -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = powerOn, onClick = { powerOn = true }, label = { Text("Aç") })
                    FilterChip(selected = !powerOn, onClick = { powerOn = false }, label = { Text("Kapat") })
                }
                CommandKind.SET_MODE -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("cool", "heat", "dry", "Otomatik", "Uyku", "Favori").forEach { m ->
                        FilterChip(selected = modeText == m, onClick = { modeText = m }, label = { Text(m) })
                    }
                }
                CommandKind.SET_TEMPERATURE -> {
                    Text("Hedef sıcaklık: ${temperature.toInt()} °C")
                    Slider(value = temperature, onValueChange = { temperature = it }, valueRange = 16f..30f, steps = 13)
                }
                else -> Unit
            }

            val parsedThreshold = thresholdText.replace(',', '.').toDoubleOrNull()
            val parsedHour = hourText.toIntOrNull()?.coerceIn(0, 23) ?: 23
            val parsedMinute = minuteText.toIntOrNull()?.coerceIn(0, 59) ?: 0
            val validTrigger = triggerType == TriggerType.TIME_OF_DAY ||
                (triggerDeviceId.isNotBlank() && parsedThreshold != null)

            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = name.isNotBlank() && validTrigger && targetDeviceId.isNotBlank(),
                onClick = {
                    onSave(
                        AutomationRule(
                            id = editing?.id ?: UUID.randomUUID().toString(),
                            name = name.trim(),
                            enabled = editing?.enabled ?: true,
                            triggerType = triggerType,
                            triggerDeviceId = triggerDeviceId,
                            metric = metric,
                            operator = operator,
                            threshold = parsedThreshold ?: 0.0,
                            hour = parsedHour,
                            minute = parsedMinute,
                            daysOfWeek = daysOfWeek,
                            action = SceneAction(
                                deviceId = targetDeviceId,
                                command = SerializableCommand(
                                    type = commandKind,
                                    powerOn = powerOn,
                                    mode = modeText,
                                    temperature = temperature.toInt().toDouble(),
                                ),
                            ),
                        ),
                    )
                },
            ) { Text("Kuralı kaydet") }
        }
    }
}
