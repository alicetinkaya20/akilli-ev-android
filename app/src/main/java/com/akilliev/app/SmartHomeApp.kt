package com.akilliev.app

import android.app.Application
import com.akilliev.app.background.HomeMonitorWorker
import com.akilliev.app.data.DeviceRepository
import com.akilliev.app.data.DeviceSeed
import com.akilliev.app.data.RuleRepository
import com.akilliev.app.data.SceneRepository
import com.akilliev.app.data.TelemetryRepository
import com.akilliev.app.discovery.LanScanner
import com.akilliev.app.driver.DriverRegistry
import com.akilliev.app.driver.homeassistant.HomeAssistantDriver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Basit bağımlılık kabı (Hilt'e gerek kalmadan). */
class SmartHomeApp : Application() {
    lateinit var repository: DeviceRepository
        private set
    lateinit var sceneRepository: SceneRepository
        private set
    lateinit var ruleRepository: RuleRepository
        private set
    lateinit var telemetryRepository: TelemetryRepository
        private set
    lateinit var drivers: DriverRegistry
        private set
    lateinit var scanner: LanScanner
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        repository = DeviceRepository(this)
        sceneRepository = SceneRepository(this)
        ruleRepository = RuleRepository(this)
        telemetryRepository = TelemetryRepository(this)
        drivers = DriverRegistry(HomeAssistantDriver())
        scanner = LanScanner(this)
        // Sıcaklık/enerji takibi için 30 dk'da bir çalışan arka plan işi.
        HomeMonitorWorker.schedule(this)
        // Örnek cihaz listesini ilk açılışta bir kez ekle (varsayılan: boş).
        appScope.launch { DeviceSeed.seedIfNeeded(this@SmartHomeApp, repository) }
    }
}
