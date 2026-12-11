package com.akilliev.app.model

import kotlinx.serialization.Serializable

/** Kural tetikleyici türü: cihaz durumu veya günün saati. */
@Serializable
enum class TriggerType(val label: String) {
    DEVICE_STATE("Cihaz durumu"),
    TIME_OF_DAY("Saat"),
}

/** Cihaz durumundan izlenebilen metrikler. */
@Serializable
enum class TriggerMetric(val label: String, val unit: String) {
    PM25("PM2.5", "µg/m³"),
    TEMPERATURE("Oda sıcaklığı", "°C"),
    BATTERY("Pil seviyesi", "%"),
    POWER_WATTS("Güç tüketimi", "W"),
    POWER_ON("Açık / Kapalı (1/0)", ""),
}

@Serializable
enum class CompareOperator(val symbol: String, val label: String) {
    GREATER_THAN(">", "büyükse"),
    LESS_THAN("<", "küçükse"),
    EQUALS("=", "eşitse"),
}

/**
 * Basit "şu olursa bunu yap" otomasyon kuralı.
 * Örn: "Hava temizleyici PM2.5 > 100 ise prizi aç" veya "23:00'te prizi kapat".
 */
@Serializable
data class AutomationRule(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val triggerType: TriggerType = TriggerType.DEVICE_STATE,
    // Cihaz durumu tetikleyicisi alanları
    val triggerDeviceId: String = "",
    val metric: TriggerMetric = TriggerMetric.PM25,
    val operator: CompareOperator = CompareOperator.GREATER_THAN,
    val threshold: Double = 100.0,
    // Saat tetikleyicisi alanları
    val hour: Int = 23,
    val minute: Int = 0,
    val daysOfWeek: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7), // 1=Pzt .. 7=Paz
    // Hedef aksiyon
    val action: SceneAction,
) {
    fun triggerSummary(devices: List<Device>): String = when (triggerType) {
        TriggerType.TIME_OF_DAY -> {
            val dayLabel = when {
                daysOfWeek.size == 7 -> "Her gün"
                daysOfWeek == setOf(1, 2, 3, 4, 5) -> "Hafta içi"
                daysOfWeek == setOf(6, 7) -> "Hafta sonu"
                else -> daysOfWeek.sorted().joinToString(",") { DAY_SHORT_NAMES[it] ?: "" }
            }
            "$dayLabel %02d:%02d".format(hour, minute)
        }
        TriggerType.DEVICE_STATE -> {
            val devName = devices.firstOrNull { it.id == triggerDeviceId }?.name ?: "Cihaz"
            if (metric == TriggerMetric.POWER_ON) {
                val target = if (threshold >= 0.5) "açıldığında" else "kapandığında"
                "$devName $target"
            } else {
                val valStr = if (threshold % 1.0 == 0.0) threshold.toInt().toString() else threshold.toString()
                "$devName • ${metric.label} ${operator.symbol} $valStr ${metric.unit}".trim()
            }
        }
    }

    companion object {
        val DAY_SHORT_NAMES = mapOf(
            1 to "Pzt", 2 to "Sal", 3 to "Çar", 4 to "Per", 5 to "Cum", 6 to "Cmt", 7 to "Paz",
        )
    }
}

/**
 * Kural değerlendirici: tekrar tetiklemeyi önlemek için her kuralın son eşleşme durumunu hatırlar.
 * Cihaz durumu kuralları yalnızca yanlış -> doğru geçişinde tetiklenir;
 * saat kuralları ise ilgili dakika içinde yalnızca bir kez çalışır.
 */
class RuleEvaluator {
    private val lastConditionMet = mutableMapOf<String, Boolean>()
    private val lastTimeFiredStamp = mutableMapOf<String, String>()

    /** Cihaz durumu değiştiğinde tetiklenmesi gereken kuralları döner. */
    fun evaluateDeviceRules(
        rules: List<AutomationRule>,
        states: Map<String, DeviceState>,
    ): List<AutomationRule> {
        val triggered = mutableListOf<AutomationRule>()
        for (rule in rules) {
            if (!rule.enabled || rule.triggerType != TriggerType.DEVICE_STATE) continue
            val state = states[rule.triggerDeviceId]
            val currentValue = extractMetric(state, rule.metric)
            val isMet = currentValue != null && compare(currentValue, rule.operator, rule.threshold)
            val wasMet = lastConditionMet[rule.id] ?: false
            lastConditionMet[rule.id] = isMet
            if (isMet && !wasMet) {
                triggered += rule
            }
        }
        return triggered
    }

    /** Belirtilen saat/dakika, gün damgası ve haftanın günü (1=Pzt..7=Paz) için saat kurallarını döner. */
    fun evaluateTimeRules(
        rules: List<AutomationRule>,
        hour: Int,
        minute: Int,
        dayStamp: String,
        dayOfWeek: Int = 1,
    ): List<AutomationRule> {
        val stamp = "$dayStamp-%02d:%02d".format(hour, minute)
        val triggered = mutableListOf<AutomationRule>()
        for (rule in rules) {
            if (!rule.enabled || rule.triggerType != TriggerType.TIME_OF_DAY) continue
            if (dayOfWeek !in rule.daysOfWeek) continue
            if (rule.hour == hour && rule.minute == minute && lastTimeFiredStamp[rule.id] != stamp) {
                lastTimeFiredStamp[rule.id] = stamp
                triggered += rule
            }
        }
        return triggered
    }

    fun resetRule(ruleId: String) {
        lastConditionMet.remove(ruleId)
        lastTimeFiredStamp.remove(ruleId)
    }

    companion object {
        fun extractMetric(state: DeviceState?, metric: TriggerMetric): Double? {
            if (state == null || !state.online) return null
            return when (metric) {
                TriggerMetric.PM25 -> state.pm25?.toDouble()
                TriggerMetric.TEMPERATURE -> state.currentTemperature
                TriggerMetric.BATTERY -> state.battery?.toDouble()
                TriggerMetric.POWER_WATTS -> state.powerWatts
                TriggerMetric.POWER_ON -> state.power?.let { if (it) 1.0 else 0.0 }
            }
        }

        fun compare(value: Double, op: CompareOperator, threshold: Double): Boolean = when (op) {
            CompareOperator.GREATER_THAN -> value > threshold
            CompareOperator.LESS_THAN -> value < threshold
            CompareOperator.EQUALS -> kotlin.math.abs(value - threshold) < 0.01
        }
    }
}
