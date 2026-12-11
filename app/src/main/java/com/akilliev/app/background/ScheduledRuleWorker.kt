package com.akilliev.app.background

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.akilliev.app.SmartHomeApp
import com.akilliev.app.model.TriggerType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Zaman tabanlı kuralları (Görev H) arka planda da yürüten WorkManager işçisi.
 * Pil dostudur (15 dk pencere); uygulama açıkken HomeViewModel dakika hassasiyetiyle ayrıca kontrol eder.
 */
class ScheduledRuleWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? SmartHomeApp ?: return Result.success()
        val rules = app.ruleRepository.rules.first()
        val devices = app.repository.devices.first().associateBy { it.id }

        val cal = Calendar.getInstance()
        val nowMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val dayOfWeek = calendarDayToIso(cal.get(Calendar.DAY_OF_WEEK))

        for (rule in rules) {
            if (!rule.enabled || rule.triggerType != TriggerType.TIME_OF_DAY) continue
            if (dayOfWeek !in rule.daysOfWeek) continue
            val targetMinutes = rule.hour * 60 + rule.minute
            // 15 dakikalık WorkManager penceresine denk gelen kuralları çalıştır
            if (nowMinutes in targetMinutes..(targetMinutes + 14)) {
                val target = devices[rule.action.deviceId] ?: continue
                withTimeoutOrNull(5_000L) {
                    app.drivers.driverFor(target).send(target, rule.action.command.toDeviceCommand())
                }
            }
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK = "akilliev_scheduled_rules"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<ScheduledRuleWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }

        /** Calendar.MONDAY(2)..SUNDAY(1) -> ISO 1(Pzt)..7(Paz). */
        fun calendarDayToIso(calendarDay: Int): Int = when (calendarDay) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            else -> 7
        }
    }
}
