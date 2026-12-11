package com.akilliev.app.ui.device

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.akilliev.app.driver.miio.MiotSpecs
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceCommand
import com.akilliev.app.model.DeviceState
import com.akilliev.app.model.DeviceType
import com.akilliev.app.ui.camera.CameraPlayer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceDetailScreen(
    device: Device,
    state: DeviceState?,
    onCommand: (DeviceCommand) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(device.name) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
                actions = {
                    IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "Düzenle") }
                    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Sil") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("${device.type.label} • ${device.room} • ${device.protocol.label}", style = MaterialTheme.typography.bodySmall)
            state?.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state?.statusText?.let { Text("Durum: $it") }

            if (state?.power != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Güç", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(checked = state.power == true, onCheckedChange = { onCommand(DeviceCommand.SetPower(it)) })
                }
            }

            when (device.type) {
                DeviceType.VACUUM -> VacuumControls(state, onCommand)
                DeviceType.AIR_PURIFIER -> PurifierControls(device, state, onCommand)
                DeviceType.AIR_CONDITIONER -> AcControls(state, onCommand)
                DeviceType.AIR_FRYER -> FryerControls(onCommand)
                DeviceType.PLUG -> state?.powerWatts?.let { Text("Anlık tüketim: $it W") }
                DeviceType.CAMERA -> CameraPlayer(url = device.streamUrl, cameraName = device.name)
                DeviceType.RANGE_EXTENDER -> ExtenderControls(device)
                DeviceType.TV -> TvInfoCard(state)
                DeviceType.OTHER -> Unit
            }
        }
    }
}

@Composable
private fun VacuumControls(state: DeviceState?, onCommand: (DeviceCommand) -> Unit) {
    state?.battery?.let { Text("Pil: %$it") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onCommand(DeviceCommand.StartCleaning) }) { Text("Temizle") }
        OutlinedButton(onClick = { onCommand(DeviceCommand.PauseCleaning) }) { Text("Duraklat") }
        OutlinedButton(onClick = { onCommand(DeviceCommand.ReturnToDock) }) { Text("İstasyona") }
    }
}

@Composable
private fun PurifierControls(device: Device, state: DeviceState?, onCommand: (DeviceCommand) -> Unit) {
    state?.pm25?.let { Text("PM2.5: $it µg/m³", style = MaterialTheme.typography.headlineSmall) }
    val envParts = buildList {
        state?.currentTemperature?.let { add("Sıcaklık: %.1f °C".format(it)) }
        state?.humidity?.let { add("Nem: %$it") }
    }
    if (envParts.isNotEmpty()) {
        Text(envParts.joinToString(" • "), style = MaterialTheme.typography.bodyMedium)
    }
    val modes = MiotSpecs.forDevice(device.model, device.type).modeValues.keys
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        modes.forEach { m ->
            FilterChip(selected = state?.mode == m, onClick = { onCommand(DeviceCommand.SetMode(m)) }, label = { Text(m) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AcControls(state: DeviceState?, onCommand: (DeviceCommand) -> Unit) {
    state?.currentTemperature?.let { Text("Oda: $it °C") }
    var target by remember(state?.targetTemperature) { mutableFloatStateOf((state?.targetTemperature ?: 24.0).toFloat()) }
    Text("Hedef: ${target.toInt()} °C", style = MaterialTheme.typography.headlineSmall)
    Slider(
        value = target, onValueChange = { target = it },
        valueRange = 16f..30f, steps = 13,
        onValueChangeFinished = { onCommand(DeviceCommand.SetTemperature(target.toInt().toDouble())) },
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("cool" to "Soğut", "heat" to "Isıt", "dry" to "Nem al", "fan_only" to "Fan", "auto" to "Oto").forEach { (k, label) ->
            FilterChip(selected = state?.mode == k, onClick = { onCommand(DeviceCommand.SetMode(k)) }, label = { Text(label) })
        }
    }
    Text("Fan hızı", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Otomatik", "Sessiz", "Düşük", "Orta", "Yüksek").forEach { speed ->
            FilterChip(
                selected = state?.fanSpeed == speed,
                onClick = { onCommand(DeviceCommand.SetFanSpeed(speed)) },
                label = { Text(speed) },
            )
        }
    }
}

@Composable
private fun FryerControls(onCommand: (DeviceCommand) -> Unit) {
    var temp by remember { mutableFloatStateOf(180f) }
    var minutes by remember { mutableFloatStateOf(15f) }
    Text("Sıcaklık: ${temp.toInt()} °C")
    Slider(value = temp, onValueChange = { temp = it }, valueRange = 40f..200f)
    Text("Süre: ${minutes.toInt()} dk")
    Slider(value = minutes, onValueChange = { minutes = it }, valueRange = 1f..60f)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onCommand(DeviceCommand.StartCooking(temp.toInt(), minutes.toInt())) }) { Text("Pişirmeye başla") }
        OutlinedButton(onClick = { onCommand(DeviceCommand.StopCooking) }) { Text("Durdur") }
    }
}

@Composable
private fun ExtenderControls(device: Device) {
    val context = LocalContext.current
    Button(
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("http://${device.host}")))
        },
    ) { Text("Yönetim arayüzünü aç") }
}

@Composable
private fun TvInfoCard(state: DeviceState?) {
    Text(
        text = if (state?.online == true) "TV ağda uyanık görünüyor." else "TV kapalı ya da derin uykuda.",
        style = MaterialTheme.typography.titleMedium,
    )
    Text(
        text = "Not: Android TV'ler kumandadan kapatılsa bile bekleme (standby) modunda ağda kalabilir; bu yöntem kesin ekran aç/kapa yerine ağda uyanıklık durumunu gösterir. İsteğe bağlı ADB ekran yoklaması Ayarlar ekranından açılabilir.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
