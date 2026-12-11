package com.akilliev.app.ui.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.akilliev.app.background.GeofenceManager
import com.akilliev.app.model.AppSettings
import com.akilliev.app.model.Scene
import com.akilliev.app.model.ThemeMode

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    scenes: List<Scene>,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onExportBackup: (password: String, onReady: (String) -> Unit) -> Unit,
    onImportBackup: (json: String, password: String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var backupPassword by remember { mutableStateOf("") }
    var pendingExportJson by remember { mutableStateOf<String?>(null) }
    var latText by remember(settings.homeLatitude) { mutableStateOf(if (settings.homeLatitude == 0.0) "" else settings.homeLatitude.toString()) }
    var lonText by remember(settings.homeLongitude) { mutableStateOf(if (settings.homeLongitude == 0.0) "" else settings.homeLongitude.toString()) }

    val locPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && settings.geofenceEnabled) {
            GeofenceManager.register(context, settings.homeLatitude, settings.homeLongitude, settings.homeRadiusMeters)
        }
    }

    val createDocLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val data = pendingExportJson ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(data.toByteArray(Charsets.UTF_8)) }
            }
        }
        pendingExportJson = null
    }

    val openDocLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && backupPassword.length >= 4) {
            runCatching {
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (content != null) onImportBackup(content, backupPassword)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ayarlar", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // --- Tema (Görev L) ---
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Görünüm / Tema", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                                label = { Text(mode.label) },
                            )
                        }
                    }
                }
            }

            // --- TV ADB ekran yoklaması (Görev E - opsiyonel, varsayılan kapalı) ---
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Android TV ADB ekran yoklaması", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "İsteğe bağlı (varsayılan kapalı): TV'de 5555 ADB açıksa ekranın gerçekten ON/OFF olduğunu dener.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.tvAdbProbeEnabled,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(tvAdbProbeEnabled = enabled) } },
                    )
                }
            }

            // --- Konum tabanlı otomasyon / Geofence (Görev I) ---
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Konum Otomasyonu (Geofence)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Eve yaklaşınca/uzaklaşınca seçili sahneyi otomatik tetikler.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.geofenceEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateSettings { it.copy(geofenceEnabled = enabled) }
                                if (enabled) {
                                    if (!GeofenceManager.hasLocationPermission(context)) {
                                        locPermLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                                    } else {
                                        GeofenceManager.register(context, settings.homeLatitude, settings.homeLongitude, settings.homeRadiusMeters)
                                    }
                                } else {
                                    GeofenceManager.unregister(context)
                                }
                            },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = latText,
                            onValueChange = { v ->
                                latText = v
                                v.replace(',', '.').toDoubleOrNull()?.let { lat ->
                                    onUpdateSettings { it.copy(homeLatitude = lat) }
                                }
                            },
                            label = { Text("Enlem (örn. 41.01)") },
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = lonText,
                            onValueChange = { v ->
                                lonText = v
                                v.replace(',', '.').toDoubleOrNull()?.let { lon ->
                                    onUpdateSettings { it.copy(homeLongitude = lon) }
                                }
                            },
                            label = { Text("Boylam (örn. 28.97)") },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (scenes.isNotEmpty()) {
                        Text("Eve girince çalışacak sahne", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            scenes.forEach { s ->
                                FilterChip(
                                    selected = settings.enterHomeSceneId == s.id,
                                    onClick = { onUpdateSettings { it.copy(enterHomeSceneId = s.id) } },
                                    label = { Text(s.name) },
                                )
                            }
                        }
                        Text("Evden çıkınca çalışacak sahne", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            scenes.forEach { s ->
                                FilterChip(
                                    selected = settings.exitHomeSceneId == s.id,
                                    onClick = { onUpdateSettings { it.copy(exitHomeSceneId = s.id) } },
                                    label = { Text(s.name) },
                                )
                            }
                        }
                    }
                }
            }

            // --- Şifreli Yedekleme / Geri Yükleme (Görev K) ---
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Şifreli Yedekleme / Geri Yükleme", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Tüm cihazlar (token/anahtarlar dahil), sahneler, kurallar ve ayarlar parolanla AES-256-GCM şifrelenerek .json dosyasına aktarılır.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = backupPassword,
                        onValueChange = { backupPassword = it },
                        label = { Text("Yedek parolası (en az 4 karakter)") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HorizontalDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            modifier = Modifier.weight(1f),
                            enabled = backupPassword.length >= 4,
                            onClick = {
                                onExportBackup(backupPassword) { encryptedJson ->
                                    pendingExportJson = encryptedJson
                                    createDocLauncher.launch("akilli_ev_yedek.json")
                                }
                            },
                        ) { Text("Dışa aktar") }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            enabled = backupPassword.length >= 4,
                            onClick = { openDocLauncher.launch(arrayOf("application/json", "text/*")) },
                        ) { Text("İçe aktar") }
                    }
                }
            }
        }
    }
}
