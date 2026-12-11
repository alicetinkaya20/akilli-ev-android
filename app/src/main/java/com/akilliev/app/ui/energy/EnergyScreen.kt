package com.akilliev.app.ui.energy

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akilliev.app.model.AppSettings
import com.akilliev.app.model.EnergySample
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DailyEnergy(val label: String, val kwh: Double)

/** Son 7 günün 30 dakikalık güç ölçümlerinden günlük kWh hesabını üretir. */
fun aggregateLast7Days(samples: List<EnergySample>, nowMs: Long = System.currentTimeMillis()): List<DailyEnergy> {
    val dayFmt = SimpleDateFormat("dd/MM", Locale("tr"))
    val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val byDay = samples.groupBy { keyFmt.format(Date(it.timestampMs)) }

    val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
    return (6 downTo 0).map { daysAgo ->
        val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
        val key = keyFmt.format(c.time)
        // Her ölçüm 30 dk (0.5 saat) aralığı temsil eder: kWh = W * 0.5 / 1000
        val kwh = byDay[key].orEmpty().sumOf { it.watts * 0.5 / 1000.0 }
        DailyEnergy(dayFmt.format(c.time), kwh)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnergyScreen(
    samples: List<EnergySample>,
    settings: AppSettings,
    onUpdateUnitPrice: (Double) -> Unit,
    onBack: () -> Unit,
) {
    val daily = remember(samples) { aggregateLast7Days(samples) }
    val todayKwh = daily.lastOrNull()?.kwh ?: 0.0
    val weekKwh = daily.sumOf { it.kwh }
    val unitPrice = settings.electricityPriceTlPerKwh
    var priceText by remember(unitPrice) { mutableStateOf("%.2f".format(Locale.US, unitPrice)) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Priz Enerji Takibi", fontWeight = FontWeight.Bold) },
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
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard(
                    title = "Bugün",
                    value = "%.2f kWh".format(todayKwh),
                    subtitle = "≈ %.2f TL".format(todayKwh * unitPrice),
                    modifier = Modifier.weight(1f),
                )
                MetricCard(
                    title = "Son 7 Gün",
                    value = "%.2f kWh".format(weekKwh),
                    subtitle = "≈ %.2f TL".format(weekKwh * unitPrice),
                    modifier = Modifier.weight(1f),
                )
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Haftalık Tüketim (kWh)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    val barColor = MaterialTheme.colorScheme.primary
                    val todayBarColor = MaterialTheme.colorScheme.secondary
                    val maxKwh = (daily.maxOfOrNull { it.kwh } ?: 1.0).coerceAtLeast(0.5)

                    Canvas(modifier = Modifier.fillMaxWidth().height(170.dp)) {
                        val slot = size.width / daily.size.coerceAtLeast(1)
                        val barW = slot * 0.56f
                        daily.forEachIndexed { idx, d ->
                            val barH = ((d.kwh / maxKwh).toFloat() * (size.height - 12f)).coerceAtLeast(6f)
                            val left = idx * slot + (slot - barW) / 2f
                            drawRoundRect(
                                color = if (idx == daily.lastIndex) todayBarColor else barColor,
                                topLeft = Offset(left, size.height - barH),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(10f, 10f),
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        daily.forEach { d ->
                            Text(
                                d.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Elektrik Birim Fiyatı", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { raw ->
                            priceText = raw
                            raw.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let(onUpdateUnitPrice)
                        },
                        label = { Text("Birim fiyat (TL / kWh)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "Tuya akıllı prizlerin anlık gücü (W) 30 dakikada bir otomatik kaydedilir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, subtitle: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        }
    }
}
