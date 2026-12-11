package com.akilliev.app.ui.temperature

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akilliev.app.background.NotificationHelper
import com.akilliev.app.model.AppSettings
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceType
import com.akilliev.app.model.TemperatureSample
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TemperatureScreen(
    samples: List<TemperatureSample>,
    settings: AppSettings,
    devices: List<Device>,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToggleNightTracking: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var hasNotifPerm by remember { mutableStateOf(NotificationHelper.canPostNotifications(context)) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasNotifPerm = granted
    }

    val dayFormat = remember { SimpleDateFormat("dd MMM", Locale("tr")) }
    val hourFormat = remember { SimpleDateFormat("HH:mm", Locale("tr")) }
    val grouped = remember(samples) {
        samples.sortedBy { it.timestampMs }.groupBy { dayFormat.format(Date(it.timestampMs)) }
    }
    val nights = remember(grouped) { grouped.keys.toList().reversed() }
    var selectedNight by remember(nights) { mutableStateOf(nights.firstOrNull() ?: "") }
    val activeSamples = grouped[selectedNight].orEmpty()

    val tempDevices = remember(devices) {
        devices.filter { it.type == DeviceType.AIR_PURIFIER || it.type == DeviceType.AIR_CONDITIONER }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Oda Sıcaklığı ve Kombi", fontWeight = FontWeight.Bold) },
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
            // --- Sıcaklık grafiği ---
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Gece Sıcaklık Grafiği",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        activeSamples.lastOrNull()?.let { last ->
                            Text(
                                "%.1f°C".format(last.temperatureC) + (last.humidity?.let { " • %$it nem" } ?: ""),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }

                    if (nights.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            nights.take(7).forEach { night ->
                                FilterChip(
                                    selected = selectedNight == night,
                                    onClick = { selectedNight = night },
                                    label = { Text(night) },
                                )
                            }
                        }
                    }

                    if (activeSamples.isEmpty()) {
                        Text(
                            "Henüz kaydedilmiş sıcaklık verisi yok. Gece takibini açtığında 30 dakikada bir otomatik kaydedilir.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        TemperatureLineChart(
                            samples = activeSamples,
                            minThreshold = settings.minTempThreshold,
                            maxThreshold = settings.maxTempThreshold,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                hourFormat.format(Date(activeSamples.first().timestampMs)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "Alt: ${settings.minTempThreshold.toInt()}°C • Üst: ${settings.maxTempThreshold.toInt()}°C",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                hourFormat.format(Date(activeSamples.last().timestampMs)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                ) {
                    Text("Kombi uyarıları için bildirim izni ver")
                }
            }

            // --- Gece takibi ayarları ---
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Gece takibi (30 dk)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Seçili saat aralığında sıcaklığı kaydeder ve eşik aşılınca uyarır.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.nightTrackingEnabled,
                            onCheckedChange = onToggleNightTracking,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = settings.nightStartHour.toString().padStart(2, '0'),
                            onValueChange = { v ->
                                v.filter(Char::isDigit).toIntOrNull()?.coerceIn(0, 23)?.let { h ->
                                    onUpdateSettings { it.copy(nightStartHour = h) }
                                }
                            },
                            label = { Text("Başlangıç saati") },
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = settings.nightEndHour.toString().padStart(2, '0'),
                            onValueChange = { v ->
                                v.filter(Char::isDigit).toIntOrNull()?.coerceIn(0, 23)?.let { h ->
                                    onUpdateSettings { it.copy(nightEndHour = h) }
                                }
                            },
                            label = { Text("Bitiş saati") },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    HorizontalDivider()

                    Text("Alt eşik (Kombiyi aç): %.1f °C".format(settings.minTempThreshold))
                    Slider(
                        value = settings.minTempThreshold.toFloat(),
                        onValueChange = { v ->
                            val rounded = (v * 2).toInt() / 2.0
                            onUpdateSettings { it.copy(minTempThreshold = rounded.coerceAtMost(it.maxTempThreshold - 0.5)) }
                        },
                        valueRange = 14f..24f,
                    )

                    Text("Üst eşik (Kombiyi kapat): %.1f °C".format(settings.maxTempThreshold))
                    Slider(
                        value = settings.maxTempThreshold.toFloat(),
                        onValueChange = { v ->
                            val rounded = (v * 2).toInt() / 2.0
                            onUpdateSettings { it.copy(maxTempThreshold = rounded.coerceAtLeast(it.minTempThreshold + 0.5)) }
                        },
                        valueRange = 18f..29f,
                    )

                    if (tempDevices.isNotEmpty()) {
                        Text("Sıcaklık kaynağı", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            tempDevices.forEach { d ->
                                val selected = settings.temperatureDeviceId == d.id ||
                                    (settings.temperatureDeviceId.isBlank() && d.type == DeviceType.AIR_PURIFIER)
                                FilterChip(
                                    selected = selected,
                                    onClick = { onUpdateSettings { it.copy(temperatureDeviceId = d.id) } },
                                    label = { Text(d.name) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TemperatureLineChart(
    samples: List<TemperatureSample>,
    minThreshold: Double,
    maxThreshold: Double,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val pointColor = MaterialTheme.colorScheme.secondary
    val minLineColor = Color(0xFF4FA3FF)
    val maxLineColor = Color(0xFFFF6B6B)

    val allVals = samples.map { it.temperatureC } + listOf(minThreshold, maxThreshold)
    val yMin = (allVals.minOrNull() ?: 15.0) - 1.5
    val yMax = (allVals.maxOrNull() ?: 26.0) + 1.5
    val yRange = (yMax - yMin).coerceAtLeast(1.0)

    Canvas(modifier = Modifier.fillMaxWidth().height(180.dp)) {
        fun yFor(temp: Double): Float =
            size.height - (((temp - yMin) / yRange).toFloat() * size.height)

        val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
        val minY = yFor(minThreshold)
        val maxY = yFor(maxThreshold)
        drawLine(minLineColor.copy(alpha = 0.7f), Offset(0f, minY), Offset(size.width, minY), strokeWidth = 2f, pathEffect = dash)
        drawLine(maxLineColor.copy(alpha = 0.7f), Offset(0f, maxY), Offset(size.width, maxY), strokeWidth = 2f, pathEffect = dash)

        if (samples.size == 1) {
            drawCircle(pointColor, radius = 6f, center = Offset(size.width / 2f, yFor(samples[0].temperatureC)))
            return@Canvas
        }

        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
        val path = Path()
        samples.forEachIndexed { idx, s ->
            val x = idx * stepX
            val y = yFor(s.temperatureC)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = lineColor, style = Stroke(width = 5f, cap = StrokeCap.Round))
        samples.forEachIndexed { idx, s ->
            drawCircle(pointColor, radius = 5f, center = Offset(idx * stepX, yFor(s.temperatureC)))
        }
    }
}
