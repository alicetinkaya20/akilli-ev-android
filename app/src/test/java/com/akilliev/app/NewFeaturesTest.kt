package com.akilliev.app

import com.akilliev.app.data.BackupCrypto
import com.akilliev.app.data.BackupPayload
import com.akilliev.app.driver.miio.MiotSpecs
import com.akilliev.app.driver.miio.Prop
import com.akilliev.app.model.AppSettings
import com.akilliev.app.model.AutomationRule
import com.akilliev.app.model.CombiAlertAction
import com.akilliev.app.model.CombiAlertState
import com.akilliev.app.model.CombiThresholdMachine
import com.akilliev.app.model.CommandKind
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceType
import com.akilliev.app.model.EnergySample
import com.akilliev.app.model.Protocol
import com.akilliev.app.model.RuleEvaluator
import com.akilliev.app.model.SceneAction
import com.akilliev.app.model.SerializableCommand
import com.akilliev.app.model.TriggerType
import com.akilliev.app.ui.energy.aggregateLast7Days
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewFeaturesTest {

    @Test
    fun `zhimi airp rmb1 maps environment temperature and humidity correctly`() {
        val spec = MiotSpecs.forDevice("zhimi.airp.rmb1", DeviceType.AIR_PURIFIER)
        assertEquals(Prop(3, 7), spec.currentTemperature)
        assertEquals(Prop(3, 1), spec.humidity)
        assertEquals(Prop(3, 4), spec.pm25)
    }

    @Test
    fun `combi threshold state machine fires once per transition and resets in normal band`() {
        val t1 = CombiThresholdMachine.evaluate(19.5, 20.0, 23.0, CombiAlertState.NORMAL, false)
        assertEquals(CombiAlertAction.TURN_ON_COMBI, t1.alert)
        assertEquals(CombiAlertState.COLD_ALERTED, t1.newState)

        // Hâlâ soğuk -> tekrar uyarmaz
        val t2 = CombiThresholdMachine.evaluate(19.0, 20.0, 23.0, t1.newState, true)
        assertEquals(CombiAlertAction.NONE, t2.alert)

        // Normal banda döndü -> sıfırlanır
        val t3 = CombiThresholdMachine.evaluate(21.5, 20.0, 23.0, t2.newState, true)
        assertEquals(CombiAlertState.NORMAL, t3.newState)
        assertFalse(t3.newAcknowledged)

        // Üst eşiği aştı -> tek seferlik kombiyi kapat uyarısı
        val t4 = CombiThresholdMachine.evaluate(23.6, 20.0, 23.0, t3.newState, false)
        assertEquals(CombiAlertAction.TURN_OFF_COMBI, t4.alert)
        assertEquals(CombiAlertState.HOT_ALERTED, t4.newState)
    }

    @Test
    fun `night window handles midnight wrap-around`() {
        assertTrue(CombiThresholdMachine.isWithinWindow(23, 22, 8))
        assertTrue(CombiThresholdMachine.isWithinWindow(3, 22, 8))
        assertFalse(CombiThresholdMachine.isWithinWindow(14, 22, 8))
    }

    @Test
    fun `energy aggregation calculates kWh from 30-min watt samples`() {
        val now = System.currentTimeMillis()
        // 2 adet 1000W ölçüm (her biri 0.5 saat) = 1.0 kWh
        val samples = listOf(
            EnergySample(now - 60_000, "p1", 1000.0),
            EnergySample(now - 120_000, "p1", 1000.0),
        )
        val daily = aggregateLast7Days(samples, now)
        assertEquals(7, daily.size)
        assertEquals(1.0, daily.last().kwh, 0.001)
    }

    @Test
    fun `scheduled rule respects daysOfWeek filter`() {
        val evaluator = RuleEvaluator()
        val weekdayRule = AutomationRule(
            id = "w1",
            name = "Hafta içi 23:00",
            enabled = true,
            triggerType = TriggerType.TIME_OF_DAY,
            hour = 23,
            minute = 0,
            daysOfWeek = setOf(1, 2, 3, 4, 5),
            action = SceneAction("p1", SerializableCommand(CommandKind.SET_POWER, powerOn = false)),
        )
        // Pazar (7) -> çalışmaz
        assertTrue(evaluator.evaluateTimeRules(listOf(weekdayRule), 23, 0, "2026-331", dayOfWeek = 7).isEmpty())
        // Pazartesi (1) -> çalışır
        assertEquals(1, evaluator.evaluateTimeRules(listOf(weekdayRule), 23, 0, "2026-332", dayOfWeek = 1).size)
    }

    @Test
    fun `encrypted backup roundtrips with password and fails with wrong password`() {
        val payload = BackupPayload(
            devices = listOf(
                Device("d1", "Salon TV", "Salon", DeviceType.TV, Protocol.ANDROID_TV, "192.168.1.107", token = "secret123"),
            ),
            scenes = emptyList(),
            rules = emptyList(),
            settings = AppSettings(minTempThreshold = 19.5, maxTempThreshold = 23.5),
        )
        val encrypted = BackupCrypto.encryptBackup(payload, "gizli1234")
        assertFalse(encrypted.contains("secret123"))

        val restored = BackupCrypto.decryptBackup(encrypted, "gizli1234")
        assertEquals("secret123", restored.devices.first().token)
        assertEquals(19.5, restored.settings.minTempThreshold, 0.01)

        var wrongFailed = false
        try {
            BackupCrypto.decryptBackup(encrypted, "yanlis")
        } catch (_: Exception) {
            wrongFailed = true
        }
        assertTrue(wrongFailed)
    }
}
