package com.akilliev.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceType
import com.akilliev.app.model.Protocol
import kotlinx.coroutines.flow.first

private val Context.seedStore by preferencesDataStore(name = "seed")

/**
 * Uygulama ilk açıldığında örnek cihaz listesini bir kez ekler.
 * repository.upsert() kullanıldığı için token/localKey otomatik şifrelenir.
 * Kullanıcı bir cihazı silerse geri gelmez (seeded bayrağı).
 *
 * Gerçek cihaz bilgileri (IP, token, local key) GitHub'a konmaz; cihazlar
 * uygulama içinden "Cihaz ekle" ekranıyla girilir. Kendi kurulumun için
 * aşağıdaki örneği çoğaltabilirsin.
 */
object DeviceSeed {
    private val seededKey = booleanPreferencesKey("seeded_v2")

    suspend fun seedIfNeeded(context: Context, repo: DeviceRepository) {
        if (context.seedStore.data.first()[seededKey] == true) return
        defaultDevices().forEach { repo.upsert(it) }
        context.seedStore.edit { it[seededKey] = true }
    }

    private fun defaultDevices(): List<Device> = emptyList()

    /*
     * Örnek (değerleri kendi cihazlarınla değiştir):
     *
     * Device(
     *     id = "vacuum-1", name = "Robot Süpürge", room = "Salon",
     *     type = DeviceType.VACUUM, protocol = Protocol.MIIO,
     *     host = "192.168.1.50", token = "<32 haneli miIO token>",
     *     deviceId = "<cihaz id>", model = "dreame.vacuum.mc1808",
     * ),
     * Device(
     *     id = "camera-1", name = "Kamera (Salon)", room = "Salon",
     *     type = DeviceType.CAMERA, protocol = Protocol.RTSP,
     *     host = "192.168.1.51", model = "mxiang.camera.c301",
     *     streamUrl = "rtsp://<go2rtc bilgisayar IP>:8554/kamera_salon",
     * ),
     */
}
