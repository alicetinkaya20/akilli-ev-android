package com.akilliev.app.ui.add

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceType
import com.akilliev.app.model.Protocol
import com.akilliev.app.ui.HomeViewModel
import java.util.UUID

/** Cihaz ekleme / düzenleme. Üstte ağ taraması, altta form. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddDeviceScreen(vm: HomeViewModel, editing: Device?, onDone: () -> Unit) {
    val found by vm.found.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()

    var name by remember { mutableStateOf(editing?.name ?: "") }
    var room by remember { mutableStateOf(editing?.room ?: "Salon") }
    var type by remember { mutableStateOf(editing?.type ?: DeviceType.PLUG) }
    var protocol by remember { mutableStateOf(editing?.protocol ?: Protocol.TUYA) }
    var host by remember { mutableStateOf(editing?.host ?: "") }
    var token by remember { mutableStateOf(editing?.token ?: "") }
    var localKey by remember { mutableStateOf(editing?.localKey ?: "") }
    var deviceId by remember { mutableStateOf(editing?.deviceId ?: "") }
    var model by remember { mutableStateOf(editing?.model ?: "") }
    var streamUrl by remember { mutableStateOf(editing?.streamUrl ?: "") }
    var version by remember { mutableStateOf(editing?.protocolVersion ?: "3.3") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (editing == null) "Cihaz ekle" else "Cihazı düzenle") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // --- Ağ taraması ---
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { vm.scan() }, enabled = !scanning) { Text("Yerel ağı tara") }
                if (scanning) CircularProgressIndicator(Modifier.padding(start = 12.dp).size(20.dp))
            }
            found.forEach { f ->
                Card(Modifier.fillMaxWidth().clickable {
                    host = f.ip; protocol = f.protocol; deviceId = f.deviceId
                    if (f.version.isNotBlank()) version = f.version
                }) {
                    Text("${f.ip} — ${f.hint}", Modifier.padding(12.dp))
                }
            }
            HorizontalDivider()

            // --- Form ---
            OutlinedTextField(name, { name = it }, label = { Text("Ad (örn. Salon Kliması)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(room, { room = it }, label = { Text("Oda") }, modifier = Modifier.fillMaxWidth())

            Text("Tür", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DeviceType.entries.forEach { t ->
                    FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label) })
                }
            }
            Text("Bağlantı yöntemi", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Protocol.entries.forEach { p ->
                    FilterChip(selected = protocol == p, onClick = { protocol = p }, label = { Text(p.label) })
                }
            }

            OutlinedTextField(host, { host = it }, label = { Text(hostLabel(protocol)) }, modifier = Modifier.fillMaxWidth())

            when (protocol) {
                Protocol.MIIO -> {
                    Secret(token, { token = it }, "Token (32 karakter)")
                    OutlinedTextField(model, { model = it }, label = { Text("Model (örn. zhimi.airp.mb4)") }, modifier = Modifier.fillMaxWidth())
                }
                Protocol.TUYA -> {
                    OutlinedTextField(deviceId, { deviceId = it }, label = { Text("Device ID") }, modifier = Modifier.fillMaxWidth())
                    Secret(localKey, { localKey = it }, "Local key (16 karakter)")
                    OutlinedTextField(version, { version = it }, label = { Text("Sürüm (3.3 / 3.4 / 3.5)") }, modifier = Modifier.fillMaxWidth())
                }
                Protocol.MIDEA -> {
                    OutlinedTextField(deviceId, { deviceId = it }, label = { Text("Cihaz ID") }, modifier = Modifier.fillMaxWidth())
                    Secret(token, { token = it }, "Token")
                    Secret(localKey, { localKey = it }, "Key")
                }
                Protocol.HOME_ASSISTANT -> {
                    OutlinedTextField(deviceId, { deviceId = it }, label = { Text("entity_id (örn. climate.salon)") }, modifier = Modifier.fillMaxWidth())
                    Secret(token, { token = it }, "Uzun ömürlü erişim jetonu")
                }
                Protocol.RTSP -> OutlinedTextField(
                    streamUrl, { streamUrl = it },
                    label = { Text("RTSP adresi (rtsp://192.168.1.10:8554/kamera1)") }, modifier = Modifier.fillMaxWidth(),
                )
                Protocol.TPLINK_HTTP -> Unit
                Protocol.ANDROID_TV -> Text(
                    "Not: Android TV'ler kapalıyken bile bekleme (standby) modunda ağda kalabilir; bu yöntem TV'nin ağda uyanık olup olmadığını gösterir. Modemden sabit IP vermeniz önerilir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = name.isNotBlank() && (host.isNotBlank() || streamUrl.isNotBlank()),
                onClick = {
                    vm.save(
                        Device(
                            id = editing?.id ?: UUID.randomUUID().toString(),
                            name = name.trim(), room = room.trim().ifBlank { "Salon" },
                            type = type, protocol = protocol,
                            host = host.trim(), token = token.trim(), localKey = localKey.trim(),
                            deviceId = deviceId.trim(), protocolVersion = version.trim(),
                            model = model.trim(), streamUrl = streamUrl.trim(),
                        ),
                    )
                    onDone()
                },
            ) { Text("Kaydet") }
        }
    }
}

private fun hostLabel(p: Protocol) = when (p) {
    Protocol.HOME_ASSISTANT -> "Home Assistant adresi (http://192.168.1.10:8123)"
    Protocol.RTSP -> "IP (isteğe bağlı)"
    else -> "IP adresi (örn. 192.168.1.42)"
}

@Composable
private fun Secret(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value, onChange, label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth(),
    )
}
