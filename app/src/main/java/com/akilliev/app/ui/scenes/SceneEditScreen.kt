package com.akilliev.app.ui.scenes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akilliev.app.model.CommandKind
import com.akilliev.app.model.Device
import com.akilliev.app.model.Scene
import com.akilliev.app.model.SceneAction
import com.akilliev.app.model.SceneIcon
import com.akilliev.app.model.SerializableCommand
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SceneEditScreen(
    devices: List<Device>,
    editing: Scene?,
    onSave: (Scene) -> Unit,
    onBack: () -> Unit,
) {
    var name by remember { mutableStateOf(editing?.name ?: "") }
    var icon by remember { mutableStateOf(editing?.icon ?: SceneIcon.LEAVE) }
    val actions = remember { mutableStateListOf<SceneAction>().apply { editing?.actions?.let { addAll(it) } } }

    // Yeni aksiyon ekleme formu durumu
    var selectedDeviceId by remember { mutableStateOf(devices.firstOrNull()?.id ?: "") }
    var commandKind by remember { mutableStateOf(CommandKind.SET_POWER) }
    var powerOn by remember { mutableStateOf(false) }
    var modeText by remember { mutableStateOf("cool") }
    var temperature by remember { mutableFloatStateOf(23f) }
    var fanSpeed by remember { mutableStateOf("Otomatik") }
    var cookTemp by remember { mutableFloatStateOf(180f) }
    var cookMin by remember { mutableFloatStateOf(15f) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (editing == null) "Yeni sahne" else "Sahneyi düzenle") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Sahne adı (örn. Evden çıkıyorum)") },
                modifier = Modifier.fillMaxWidth(),
            )

            Text("İkon", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SceneIcon.entries.forEach { ic ->
                    FilterChip(
                        selected = icon == ic,
                        onClick = { icon = ic },
                        label = { Text(ic.label) },
                        leadingIcon = { Icon(ic.vector(), null, modifier = Modifier.size(16.dp)) },
                    )
                }
            }

            HorizontalDivider()

            Text("Sıralı aksiyonlar (${actions.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (actions.isEmpty()) {
                Text(
                    "Aşağıdan cihaz ve komut seçerek aksiyon ekle.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val deviceMap = devices.associateBy { it.id }
                actions.forEachIndexed { idx, act ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${idx + 1}. ${deviceMap[act.deviceId]?.name ?: "Cihaz"} → ${act.command.summaryLabel()}",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            IconButton(onClick = { actions.removeAt(idx) }) {
                                Icon(Icons.Filled.Close, "Kaldır")
                            }
                        }
                    }
                }
            }

            // --- Aksiyon ekleme kutusu ---
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Aksiyon ekle", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (devices.isEmpty()) {
                        Text(
                            "Önce ana ekrandan en az bir cihaz eklemelisin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        Text("Cihaz", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            devices.forEach { d ->
                                FilterChip(
                                    selected = selectedDeviceId == d.id,
                                    onClick = { selectedDeviceId = d.id },
                                    label = { Text(d.name) },
                                )
                            }
                        }

                        Text("Komut", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CommandKind.entries.forEach { ck ->
                                FilterChip(
                                    selected = commandKind == ck,
                                    onClick = { commandKind = ck },
                                    label = { Text(ck.label) },
                                )
                            }
                        }

                        when (commandKind) {
                            CommandKind.SET_POWER -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = powerOn, onClick = { powerOn = true }, label = { Text("Aç") })
                                FilterChip(selected = !powerOn, onClick = { powerOn = false }, label = { Text("Kapat") })
                            }
                            CommandKind.SET_MODE -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("cool", "heat", "dry", "fan_only", "auto", "Otomatik", "Uyku", "Favori").forEach { m ->
                                    FilterChip(selected = modeText == m, onClick = { modeText = m }, label = { Text(m) })
                                }
                            }
                            CommandKind.SET_TEMPERATURE -> {
                                Text("Hedef sıcaklık: ${temperature.toInt()} °C")
                                Slider(value = temperature, onValueChange = { temperature = it }, valueRange = 16f..30f, steps = 13)
                            }
                            CommandKind.SET_FAN_SPEED -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Otomatik", "Sessiz", "Düşük", "Orta", "Yüksek").forEach { sp ->
                                    FilterChip(selected = fanSpeed == sp, onClick = { fanSpeed = sp }, label = { Text(sp) })
                                }
                            }
                            CommandKind.START_COOKING -> {
                                Text("Sıcaklık: ${cookTemp.toInt()} °C")
                                Slider(value = cookTemp, onValueChange = { cookTemp = it }, valueRange = 40f..200f)
                                Text("Süre: ${cookMin.toInt()} dk")
                                Slider(value = cookMin, onValueChange = { cookMin = it }, valueRange = 1f..60f)
                            }
                            else -> Unit
                        }

                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = selectedDeviceId.isNotBlank(),
                            onClick = {
                                actions += SceneAction(
                                    deviceId = selectedDeviceId,
                                    command = SerializableCommand(
                                        type = commandKind,
                                        powerOn = powerOn,
                                        mode = modeText,
                                        temperature = temperature.toInt().toDouble(),
                                        fanSpeed = fanSpeed,
                                        cookTemp = cookTemp.toInt(),
                                        cookMinutes = cookMin.toInt(),
                                    ),
                                )
                            },
                        ) { Text("Aksiyonu listeye ekle") }
                    }
                }
            }

            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = name.isNotBlank() && actions.isNotEmpty(),
                onClick = {
                    onSave(
                        Scene(
                            id = editing?.id ?: UUID.randomUUID().toString(),
                            name = name.trim(),
                            icon = icon,
                            actions = actions.toList(),
                        ),
                    )
                },
            ) { Text("Sahneyi kaydet") }
        }
    }
}
