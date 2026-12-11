package com.akilliev.app.driver.miio

import com.akilliev.app.model.AutomationRule
import com.akilliev.app.model.CommandKind
import com.akilliev.app.model.CompareOperator
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceCommand
import com.akilliev.app.model.DeviceState
import com.akilliev.app.model.DeviceType
import com.akilliev.app.model.Protocol
import com.akilliev.app.model.RuleEvaluator
import com.akilliev.app.model.SceneAction
import com.akilliev.app.model.SceneIcon
import com.akilliev.app.model.SceneTemplates
import com.akilliev.app.model.SerializableCommand
import com.akilliev.app.model.TriggerMetric
import com.akilliev.app.model.TriggerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MiotAndScenesTest {

    @Test
    fun `known Xiaomi models resolve expected specs and Turkish status texts`() {
        val vacuum = MiotSpecs.forDevice("xiaomi.vacuum.c107", DeviceType.VACUUM)
        assertNotNull(vacuum.start)
        assertNotNull(vacuum.dock)
        assertEquals("Süpürüyor", MiotSpecs.formatStatus(vacuum, 1))
        assertEquals("Şarj oluyor", MiotSpecs.formatStatus(vacuum, 6))

        val purifier = MiotSpecs.forDevice("zhimi.airp.mb5", DeviceType.AIR_PURIFIER)
        assertEquals(Prop(2, 1), purifier.power)
        assertEquals(Prop(3, 4), purifier.pm25)
        assertTrue("Uyku" in purifier.modeValues)

        val fryer = MiotSpecs.forDevice("careli.fryer.maf05a", DeviceType.AIR_FRYER)
        assertEquals("Pişiriyor", MiotSpecs.formatStatus(fryer, 3))
        assertEquals(Action(2, 3), fryer.cookStop)
    }

    @Test
    fun `leave home scene template turns off AC and plug and starts vacuum`() {
        val devices = listOf(
            Device("1", "Salon Kliması", "Salon", DeviceType.AIR_CONDITIONER, Protocol.MIDEA, "192.168.1.10"),
            Device("2", "TV Prizi", "Salon", DeviceType.PLUG, Protocol.TUYA, "192.168.1.11"),
            Device("3", "Robot", "Salon", DeviceType.VACUUM, Protocol.MIIO, "192.168.1.12"),
        )
        val leave = SceneTemplates.buildForDevices(SceneIcon.LEAVE, devices)
        val actions = leave.actions.associate { it.deviceId to it.command.toDeviceCommand() }

        assertEquals(DeviceCommand.SetPower(false), actions["1"])
        assertEquals(DeviceCommand.SetPower(false), actions["2"])
        assertEquals(DeviceCommand.StartCleaning, actions["3"])
    }

    @Test
    fun `rule evaluator fires once on threshold crossing and prevents re-trigger`() {
        val evaluator = RuleEvaluator()
        val rule = AutomationRule(
            id = "r1",
            name = "PM2.5 yükselince prizi aç",
            enabled = true,
            triggerType = TriggerType.DEVICE_STATE,
            triggerDeviceId = "purifier1",
            metric = TriggerMetric.PM25,
            operator = CompareOperator.GREATER_THAN,
            threshold = 100.0,
            action = SceneAction("plug1", SerializableCommand(CommandKind.SET_POWER, powerOn = true)),
        )

        // 1. Eşik altında -> tetiklenmez
        assertTrue(evaluator.evaluateDeviceRules(listOf(rule), mapOf("purifier1" to DeviceState(online = true, pm25 = 80))).isEmpty())
        // 2. Eşik aşıldı -> tetiklenir
        assertEquals(1, evaluator.evaluateDeviceRules(listOf(rule), mapOf("purifier1" to DeviceState(online = true, pm25 = 120))).size)
        // 3. Hâlâ eşik üstünde -> tekrar tetiklenmez
        assertTrue(evaluator.evaluateDeviceRules(listOf(rule), mapOf("purifier1" to DeviceState(online = true, pm25 = 135))).isEmpty())
        // 4. Eşik altına düşüp tekrar çıkınca -> yeniden tetiklenir
        assertTrue(evaluator.evaluateDeviceRules(listOf(rule), mapOf("purifier1" to DeviceState(online = true, pm25 = 50))).isEmpty())
        assertEquals(1, evaluator.evaluateDeviceRules(listOf(rule), mapOf("purifier1" to DeviceState(online = true, pm25 = 110))).size)
    }

    @Test
    fun `time rule fires once per matching minute`() {
        val evaluator = RuleEvaluator()
        val rule = AutomationRule(
            id = "t1",
            name = "23:00 priz kapat",
            enabled = true,
            triggerType = TriggerType.TIME_OF_DAY,
            hour = 23,
            minute = 0,
            action = SceneAction("plug1", SerializableCommand(CommandKind.SET_POWER, powerOn = false)),
        )

        assertTrue(evaluator.evaluateTimeRules(listOf(rule), 22, 59, "2026-331").isEmpty())
        assertEquals(1, evaluator.evaluateTimeRules(listOf(rule), 23, 0, "2026-331").size)
        // Aynı dakika içinde tekrar tetiklenmez
        assertTrue(evaluator.evaluateTimeRules(listOf(rule), 23, 0, "2026-331").isEmpty())
        // Ertesi gün aynı saatte tekrar tetiklenir
        assertEquals(1, evaluator.evaluateTimeRules(listOf(rule), 23, 0, "2026-332").size)
    }
}
