package com.akilliev.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.akilliev.app.SmartHomeApp
import com.akilliev.app.background.MonitorForegroundService
import com.akilliev.app.background.NotificationHelper
import com.akilliev.app.background.ScheduledRuleWorker
import com.akilliev.app.data.BackupCrypto
import com.akilliev.app.data.BackupPayload
import com.akilliev.app.discovery.FoundDevice
import com.akilliev.app.model.AppSettings
import com.akilliev.app.model.AutomationRule
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceCommand
import com.akilliev.app.model.DeviceState
import com.akilliev.app.model.DeviceType
import com.akilliev.app.model.EnergySample
import com.akilliev.app.model.RuleEvaluator
import com.akilliev.app.model.Scene
import com.akilliev.app.model.SceneIcon
import com.akilliev.app.model.TemperatureSample
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val container = app as SmartHomeApp
    private val repo = container.repository
    private val sceneRepo = container.sceneRepository
    private val ruleRepo = container.ruleRepository
    private val telemetryRepo = container.telemetryRepository
    private val ruleEvaluator = RuleEvaluator()
    private val refreshJobs = ConcurrentHashMap<String, Job>()
    private val lastActiveJobStatus = ConcurrentHashMap<String, Boolean>()

    val devices: StateFlow<List<Device>> =
        repo.devices.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val scenes: StateFlow<List<Scene>> =
        sceneRepo.scenes.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val rules: StateFlow<List<AutomationRule>> =
        ruleRepo.rules.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val temperatureSamples: StateFlow<List<TemperatureSample>> =
        telemetryRepo.temperatureSamples.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val energySamples: StateFlow<List<EnergySample>> =
        telemetryRepo.energySamples.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val appSettings: StateFlow<AppSettings> =
        telemetryRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _states = MutableStateFlow<Map<String, DeviceState>>(emptyMap())
    val states: StateFlow<Map<String, DeviceState>> = _states.asStateFlow()

    private val _found = MutableStateFlow<List<FoundDevice>>(emptyList())
    val found: StateFlow<List<FoundDevice>> = _found.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    init {
        viewModelScope.launch { devices.collect { refreshAll() } }
    }

    /**
     * Uygulama ön plandayken her 15 sn'de bir cihazları yeniler ve saat tabanlı kuralları kontrol eder.
     * Arka planda iptal edildiği için pili yormaz.
     */
    suspend fun pollWhileForeground() {
        while (true) {
            refreshAll()
            checkTimeRules()
            delay(POLL_INTERVAL_MS)
        }
    }

    fun refreshAll() {
        devices.value.forEach { d -> refresh(d) }
    }

    fun refresh(device: Device) {
        refreshJobs[device.id]?.cancel()
        refreshJobs[device.id] = viewModelScope.launch {
            val state = fetchWithRetry(device)
            _states.update { it + (device.id to state) }
            checkCompletionNotification(device, state)
            checkDeviceRules()
        }
    }

    fun send(device: Device, command: DeviceCommand) = viewModelScope.launch {
        val state = executeCommand(device, command)
        _states.update { it + (device.id to state) }
    }

    // --- Sahneler (Öncelik A) ---

    fun saveScene(scene: Scene) = viewModelScope.launch {
        sceneRepo.upsert(scene)
        postMessage("\"${scene.name}\" sahnesi kaydedildi")
    }

    fun deleteScene(scene: Scene) = viewModelScope.launch {
        sceneRepo.remove(scene.id)
        postMessage("\"${scene.name}\" sahnesi silindi")
    }

    fun runScene(scene: Scene) = viewModelScope.launch {
        val deviceMap = devices.value.associateBy { it.id }
        if (scene.actions.isEmpty()) {
            postMessage("\"${scene.name}\": aksiyon tanımlı değil")
            return@launch
        }
        var ok = 0
        var fail = 0
        for (action in scene.actions) {
            val target = deviceMap[action.deviceId]
            if (target == null) {
                fail++
                continue
            }
            val result = executeCommand(target, action.command.toDeviceCommand())
            _states.update { it + (target.id to result) }
            if (result.error == null && result.online) ok++ else fail++
        }
        val summary = if (fail == 0) {
            "\"${scene.name}\" tamamlandı ($ok/${scene.actions.size} başarılı)"
        } else {
            "\"${scene.name}\": $ok başarılı, $fail başarısız"
        }
        postMessage(summary)
    }

    fun runSceneByIcon(iconName: String) {
        val icon = runCatching { SceneIcon.valueOf(iconName) }.getOrNull() ?: return
        val match = scenes.value.firstOrNull { it.icon == icon }
        if (match != null) runScene(match)
    }

    // --- Kurallar (Öncelik B & Görev H) ---

    fun saveRule(rule: AutomationRule) = viewModelScope.launch {
        ruleEvaluator.resetRule(rule.id)
        ruleRepo.upsert(rule)
        postMessage("\"${rule.name}\" kuralı kaydedildi")
    }

    fun deleteRule(rule: AutomationRule) = viewModelScope.launch {
        ruleEvaluator.resetRule(rule.id)
        ruleRepo.remove(rule.id)
        postMessage("\"${rule.name}\" kuralı silindi")
    }

    fun toggleRule(rule: AutomationRule, enabled: Boolean) = viewModelScope.launch {
        ruleEvaluator.resetRule(rule.id)
        ruleRepo.setEnabled(rule.id, enabled)
    }

    private fun checkDeviceRules() {
        val triggered = ruleEvaluator.evaluateDeviceRules(rules.value, _states.value)
        triggered.forEach { fireRule(it) }
    }

    private fun checkTimeRules() {
        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val dayStamp = "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
        val dayOfWeek = ScheduledRuleWorker.calendarDayToIso(cal.get(Calendar.DAY_OF_WEEK))
        val triggered = ruleEvaluator.evaluateTimeRules(rules.value, hour, minute, dayStamp, dayOfWeek)
        triggered.forEach { fireRule(it) }
    }

    private fun fireRule(rule: AutomationRule) = viewModelScope.launch {
        val target = devices.value.firstOrNull { it.id == rule.action.deviceId } ?: return@launch
        val result = executeCommand(target, rule.action.command.toDeviceCommand())
        _states.update { it + (target.id to result) }
        postMessage("Kural çalıştı: ${rule.name}")
    }

    // --- Ayarlar, Sıcaklık Takibi ve Şifreli Yedekleme (Görev F, G, I, K, L) ---

    fun updateSettings(transform: (AppSettings) -> AppSettings) = viewModelScope.launch {
        telemetryRepo.updateSettings(transform)
    }

    fun toggleNightTracking(enabled: Boolean) = viewModelScope.launch {
        telemetryRepo.updateSettings { it.copy(nightTrackingEnabled = enabled) }
        if (enabled) {
            MonitorForegroundService.start(container)
            postMessage("Gece sıcaklık takibi başlatıldı")
        } else {
            MonitorForegroundService.stop(container)
            postMessage("Gece sıcaklık takibi durduruldu")
        }
    }

    fun exportBackup(password: String, onReady: (String) -> Unit) = viewModelScope.launch {
        runCatching {
            val payload = BackupPayload(
                devices = devices.value,
                scenes = scenes.value,
                rules = rules.value,
                settings = appSettings.value,
            )
            BackupCrypto.encryptBackup(payload, password)
        }.onSuccess { encrypted ->
            onReady(encrypted)
            postMessage("Şifreli yedek hazırlandı")
        }.onFailure {
            postMessage("Yedekleme hatası: ${it.message}")
        }
    }

    fun importBackup(envelopeJson: String, password: String) = viewModelScope.launch {
        runCatching {
            val payload = BackupCrypto.decryptBackup(envelopeJson, password)
            payload.devices.forEach { repo.upsert(it) }
            payload.scenes.forEach { sceneRepo.upsert(it) }
            payload.rules.forEach { ruleRepo.upsert(it) }
            telemetryRepo.updateSettings { payload.settings }
            payload
        }.onSuccess { payload ->
            postMessage("Yedek geri yüklendi (${payload.devices.size} cihaz, ${payload.scenes.size} sahne)")
        }.onFailure {
            postMessage("Geri yükleme başarısız (parola hatalı veya dosya bozuk)")
        }
    }

    // --- Cihazlar & Ağ Taraması ---

    fun save(device: Device) = viewModelScope.launch {
        repo.upsert(device)
        refresh(device)
    }

    fun delete(device: Device) = viewModelScope.launch {
        refreshJobs.remove(device.id)?.cancel()
        repo.remove(device.id)
    }

    fun scan() = viewModelScope.launch {
        _scanning.value = true
        _found.value = runCatching { container.scanner.scan() }.getOrDefault(emptyList())
        _scanning.value = false
    }

    fun clearMessage() {
        _snackbarMessage.value = null
    }

    private fun postMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    /** Görev L: Robot süpürge veya fritöz çalışırken bitiş durumuna geçince bildirim gönderir. */
    private fun checkCompletionNotification(device: Device, state: DeviceState) {
        if (device.type != DeviceType.VACUUM && device.type != DeviceType.AIR_FRYER) return
        val status = state.statusText.orEmpty().lowercase()
        val isActive = status.contains("temizli") || status.contains("süpürü") ||
            status.contains("paspas") || status.contains("pişir")
        val wasActive = lastActiveJobStatus.put(device.id, isActive) ?: false
        if (wasActive && !isActive && state.online) {
            val msg = if (device.type == DeviceType.VACUUM) {
                "${device.name} temizliği tamamladı."
            } else {
                "${device.name} pişirmeyi tamamladı."
            }
            NotificationHelper.showDeviceEvent(container, device.name, msg)
        }
    }

    private suspend fun executeCommand(device: Device, command: DeviceCommand): DeviceState =
        withTimeoutOrNull(COMMAND_TIMEOUT_MS) {
            container.drivers.driverFor(device).send(device, command)
        } ?: DeviceState(online = false, error = "Komut zaman aşımına uğradı")

    private suspend fun fetchWithRetry(device: Device): DeviceState {
        var lastState = DeviceState(online = false, error = "Zaman aşımı")
        repeat(MAX_RETRIES) { attempt ->
            val result = withTimeoutOrNull(DEVICE_TIMEOUT_MS) {
                container.drivers.driverFor(device).fetchState(device)
            }
            if (result != null && result.online) return result
            if (result != null) lastState = result
            if (attempt < MAX_RETRIES - 1) delay(RETRY_BACKOFF_MS)
        }
        return lastState
    }

    companion object {
        const val POLL_INTERVAL_MS = 15_000L
        const val DEVICE_TIMEOUT_MS = 4_000L
        const val COMMAND_TIMEOUT_MS = 5_000L
        const val MAX_RETRIES = 2
        const val RETRY_BACKOFF_MS = 350L
    }
}
