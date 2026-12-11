package com.akilliev.app.driver.miio

import com.akilliev.app.model.DeviceType

/** MIoT özellik (siid/piid) veya eylem (siid/aiid) adresi. */
data class Prop(val siid: Int, val piid: Int)
data class Action(val siid: Int, val aiid: Int)

/**
 * Bir Xiaomi modelinin hangi özelliği hangi adreste tuttuğu (https://home.miot-spec.com).
 */
data class MiotSpec(
    val power: Prop? = null,
    val mode: Prop? = null,
    val modeValues: Map<String, Int> = emptyMap(),
    val pm25: Prop? = null,
    val currentTemperature: Prop? = null,
    val humidity: Prop? = null,
    val battery: Prop? = null,
    val status: Prop? = null,
    val statusTexts: Map<Int, String> = emptyMap(),
    val targetTemperature: Prop? = null,
    val start: Action? = null,
    val pause: Action? = null,
    val dock: Action? = null,
    val cookStart: Action? = null,
    val cookStop: Action? = null,
    val cookTemperature: Prop? = null,
    val cookMinutes: Prop? = null,
)

object MiotSpecs {

    private val purifierModesStandard = mapOf("Otomatik" to 0, "Uyku" to 1, "Favori" to 2)
    private val purifierModesWithManual = mapOf("Otomatik" to 0, "Uyku" to 1, "Favori" to 2, "Manuel" to 3)

    private val vacuumStatusStandard = mapOf(
        1 to "Beklemede",
        2 to "Temizliyor",
        3 to "İstasyona dönüyor",
        4 to "Duraklatıldı",
        5 to "Şarj oluyor",
        6 to "Uyuyor",
        7 to "Hata",
    )

    private val vacuumStatusDreame = mapOf(
        1 to "Süpürüyor",
        2 to "Beklemede",
        3 to "Duraklatıldı",
        4 to "Hata",
        5 to "İstasyona dönüyor",
        6 to "Şarj oluyor",
        7 to "Paspaslıyor",
        8 to "Kurutuyor",
        13 to "Şarj tamamlandı",
        14 to "Güncelleniyor",
    )

    private val vacuumStatusRoborock = mapOf(
        2 to "Şarjda beklemede",
        3 to "Beklemede",
        5 to "Temizliyor",
        6 to "İstasyona dönüyor",
        8 to "Şarj oluyor",
        10 to "Duraklatıldı",
        12 to "Hata",
        15 to "İstasyona yanaşıyor",
        18 to "Bölge temizliği",
    )

    private val fryerStatusStandard = mapOf(
        0 to "Kapalı",
        1 to "Beklemede",
        2 to "Randevulu",
        3 to "Pişiriyor",
        4 to "Duraklatıldı",
        5 to "Tamamlandı",
        6 to "Sıcak tutma",
        7 to "Ön ısıtma",
        8 to "Hata",
    )

    /**
     * Yaygın Xiaomi cihazları için home.miot-spec.com tabanlı doğrulanmış MIoT tabloları.
     * Kendi token çıkarıcı çıktındaki model adı burada yoksa aşağıya ekleyebilirsin.
     */
    private val knownModels: Map<String, MiotSpec> = mapOf(
        // --- Hava Temizleyiciler ---
        // Mi Air Purifier 4 Lite (home.miot-spec.com: environment siid=3 -> humidity=1, pm2.5=4, temp=7)
        "zhimi.airp.rmb1" to MiotSpec(
            power = Prop(2, 1),
            mode = Prop(2, 4),
            modeValues = purifierModesStandard,
            pm25 = Prop(3, 4),
            currentTemperature = Prop(3, 7),
            humidity = Prop(3, 1),
        ),
        // Mi Air Purifier 4 / 3C / 3H serisi
        "zhimi.airp.mb4" to MiotSpec(
            power = Prop(2, 1),
            mode = Prop(2, 4),
            modeValues = purifierModesStandard,
            pm25 = Prop(3, 4),
            currentTemperature = Prop(3, 7),
            humidity = Prop(3, 1),
        ),
        "zhimi.airp.mb4a" to MiotSpec(
            power = Prop(2, 1),
            mode = Prop(2, 4),
            modeValues = purifierModesStandard,
            pm25 = Prop(3, 4),
            currentTemperature = Prop(3, 7),
            humidity = Prop(3, 1),
        ),
        "zhimi.airp.mb5" to MiotSpec(
            power = Prop(2, 1),
            mode = Prop(2, 4),
            modeValues = purifierModesWithManual,
            pm25 = Prop(3, 4),
            currentTemperature = Prop(3, 7),
            humidity = Prop(3, 1),
        ),
        "zhimi.airp.mb5a" to MiotSpec(
            power = Prop(2, 1),
            mode = Prop(2, 4),
            modeValues = purifierModesWithManual,
            pm25 = Prop(3, 4),
        ),
        // Xiaomi Smart Air Purifier 4 Pro
        "zhimi.airp.va2" to MiotSpec(
            power = Prop(2, 1),
            mode = Prop(2, 4),
            modeValues = purifierModesStandard,
            pm25 = Prop(3, 4),
        ),
        // Xiaomi Smart Air Purifier 4 Compact
        "zhimi.airp.cpa4" to MiotSpec(
            power = Prop(2, 1),
            mode = Prop(2, 4),
            modeValues = purifierModesStandard,
            pm25 = Prop(3, 4),
        ),
        // Mi Air Purifier 3H
        "zhimi.airpurifier.mb3" to MiotSpec(
            power = Prop(2, 2),
            mode = Prop(2, 5),
            modeValues = purifierModesStandard,
            pm25 = Prop(3, 6),
        ),

        // --- Robot Süpürgeler ---
        // Xiaomi Robot Vacuum S10+ (c107) & X20+ (c102gl)
        "xiaomi.vacuum.c107" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = vacuumStatusDreame,
            battery = Prop(3, 1),
            start = Action(2, 1),
            pause = Action(2, 2),
            dock = Action(3, 1),
        ),
        "xiaomi.vacuum.c102gl" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = vacuumStatusDreame,
            battery = Prop(3, 1),
            start = Action(2, 1),
            pause = Action(2, 2),
            dock = Action(3, 1),
        ),
        // Xiaomi Robot Vacuum S10 / E10
        "xiaomi.vacuum.b106eu" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = vacuumStatusStandard,
            battery = Prop(3, 1),
            start = Action(2, 1),
            pause = Action(2, 2),
            dock = Action(3, 1),
        ),
        "xiaomi.vacuum.b112gl" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = vacuumStatusStandard,
            battery = Prop(3, 1),
            start = Action(2, 1),
            pause = Action(2, 2),
            dock = Action(3, 1),
        ),
        // Dreame / Mi Robot Vacuum-Mop 1C / 2 Pro+
        "dreame.vacuum.mc1808" to MiotSpec(
            status = Prop(3, 2),
            statusTexts = vacuumStatusDreame,
            battery = Prop(2, 1),
            start = Action(3, 1),
            pause = Action(3, 2),
            dock = Action(2, 1),
        ),
        "dreame.vacuum.p2009" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = vacuumStatusDreame,
            battery = Prop(3, 1),
            start = Action(2, 1),
            pause = Action(2, 2),
            dock = Action(3, 1),
        ),
        "dreame.vacuum.p2028" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = vacuumStatusDreame,
            battery = Prop(3, 1),
            start = Action(2, 1),
            pause = Action(2, 2),
            dock = Action(3, 1),
        ),
        // Mi Robot Vacuum-Mop 2 / 2 Pro (ijai)
        "ijai.vacuum.v3" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = vacuumStatusStandard,
            battery = Prop(3, 1),
            start = Action(2, 1),
            pause = Action(2, 2),
            dock = Action(3, 1),
        ),
        "ijai.vacuum.v18" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = vacuumStatusStandard,
            battery = Prop(3, 1),
            start = Action(2, 1),
            pause = Action(2, 2),
            dock = Action(3, 1),
        ),
        // Roborock S7 / S7 MaxV / S8
        "roborock.vacuum.a15" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = vacuumStatusRoborock,
            battery = Prop(3, 1),
            start = Action(2, 1),
            pause = Action(2, 2),
            dock = Action(3, 1),
        ),
        "roborock.vacuum.a27" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = vacuumStatusRoborock,
            battery = Prop(3, 1),
            start = Action(2, 1),
            pause = Action(2, 2),
            dock = Action(3, 1),
        ),
        "roborock.vacuum.a51" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = vacuumStatusRoborock,
            battery = Prop(3, 1),
            start = Action(2, 1),
            pause = Action(2, 2),
            dock = Action(3, 1),
        ),

        // --- Airfryer / Fritözler (Careli) ---
        // Mi Smart Air Fryer 3.5L
        "careli.fryer.maf01" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = fryerStatusStandard,
            cookTemperature = Prop(2, 3),
            cookMinutes = Prop(2, 4),
            cookStart = Action(2, 1),
            cookStop = Action(2, 3),
        ),
        "careli.fryer.maf02" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = fryerStatusStandard,
            cookTemperature = Prop(2, 3),
            cookMinutes = Prop(2, 4),
            cookStart = Action(2, 1),
            cookStop = Action(2, 3),
        ),
        // Xiaomi Smart Air Fryer Pro 4L
        "careli.fryer.maf05a" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = fryerStatusStandard,
            cookTemperature = Prop(2, 3),
            cookMinutes = Prop(2, 4),
            cookStart = Action(2, 1),
            cookStop = Action(2, 3),
        ),
        // Xiaomi Smart Air Fryer 4.5L
        "careli.fryer.maf07" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = fryerStatusStandard,
            cookTemperature = Prop(2, 3),
            cookMinutes = Prop(2, 4),
            cookStart = Action(2, 1),
            cookStop = Action(2, 3),
        ),
        // Xiaomi Smart Air Fryer 6.5L
        "careli.fryer.maf10a" to MiotSpec(
            status = Prop(2, 1),
            statusTexts = fryerStatusStandard,
            cookTemperature = Prop(2, 3),
            cookMinutes = Prop(2, 4),
            cookStart = Action(2, 1),
            cookStop = Action(2, 3),
        ),
    )

    /** Model bulunamazsa türüne göre en yaygın değerler. */
    private fun defaultFor(type: DeviceType): MiotSpec = when (type) {
        DeviceType.AIR_PURIFIER -> MiotSpec(
            power = Prop(2, 1), mode = Prop(2, 4),
            modeValues = purifierModesStandard,
            pm25 = Prop(3, 4),
        )
        DeviceType.VACUUM -> MiotSpec(
            status = Prop(2, 1), statusTexts = vacuumStatusStandard, battery = Prop(3, 1),
            start = Action(2, 1), pause = Action(2, 2), dock = Action(3, 1),
        )
        DeviceType.AIR_FRYER -> MiotSpec(
            status = Prop(2, 1), statusTexts = fryerStatusStandard,
            cookStart = Action(2, 1), cookStop = Action(2, 3),
            cookTemperature = Prop(2, 3), cookMinutes = Prop(2, 4),
        )
        else -> MiotSpec(power = Prop(2, 1))
    }

    fun forDevice(model: String, type: DeviceType): MiotSpec =
        knownModels[model.trim()] ?: defaultFor(type)

    /** Sayısal MIoT durum kodunu Türkçe metne çevirir. */
    fun formatStatus(spec: MiotSpec, rawCode: Int?): String? =
        rawCode?.let { spec.statusTexts[it] ?: "Durum #$it" }
}
