# Akıllı Evim — Tüm cihazlar tek uygulamada (Android, yerel ağ)

Kotlin + Jetpack Compose ile yazılmış; Xiaomi (miIO/MIoT), Tuya, Midea, TP-Link, Android TV ve RTSP kameraları bulutsuz, yerel ağ üzerinden kontrol eden Android uygulaması. Sahneler, otomasyon kuralları, enerji ve sıcaklık takibi, ana ekran widget'ı ve konuma göre (geofence) tetikleme içerir.

<p align="center"><img src="docs/store/screenshot_01_dashboard_1080x1920.png" width="30%"> <img src="docs/store/screenshot_02_ac_detail_1080x1920.png" width="30%"> <img src="docs/store/screenshot_03_camera_1080x1920.png" width="30%"></p>

Uygulama, evdeki cihazlarla **doğrudan yerel ağ (Wi-Fi) üzerinden** konuşur. Bulut hesabına
her komutta ihtiyaç yoktur; internet kesilse bile ev içinde çalışır.

## Projeyi açma

1. Android Studio → **Open** → bu klasör.
   > Not: Klasör yolunda Türkçe karakter veya boşluk olmamasına dikkat et; Gradle bazen buna takılır.
2. Gradle senkronizasyonu bitince telefonu bağla → ▶ Run.
3. Telefon **evin Wi-Fi'ına bağlı** olmalı (mobil veride yerel cihazlar görünmez).

## Mimari (kemik)

```
model/        Device, DeviceState, DeviceCommand  → markadan bağımsız ortak dil
driver/       Her protokol için bir DeviceDriver
  miio/       Xiaomi (süpürge, hava temizleyici, fritöz)   UDP 54321, AES-CBC  ✅ yazıldı
  tuya/       Günsan priz (GG Smart = Tuya)                TCP 6668, v3.3     ✅ yazıldı
  midea/      Kaira klima (NetHome Plus = Midea)           TCP 6444           ✅ yazıldı
  tplink/     Tether menzil genişletici                   HTTP 80            ✅ durum + web arayüzü
  rtsp/       Kameralar (go2rtc üzerinden)                 RTSP               ✅ canlı görüntü
  homeassistant/  İsteğe bağlı köprü (REST)               HTTP 8123          ✅ yazıldı
discovery/    Ağ taraması (Xiaomi hello yayını + Tuya duyuru dinleme)
data/         Cihaz listesinin telefonda saklanması (DataStore)
ui/           Jetpack Compose ekranları: Ana panel, Cihaz detayı, Cihaz ekle
```

Yeni bir marka eklemek = `DeviceDriver` arayüzünü uygulayan yeni bir sınıf yazmak.

## Cihaz cihaz yöntem

| Cihaz | Uygulama | Altyapı | Yerel yöntem | Gereken bilgi |
|---|---|---|---|---|
| Robot süpürge, hava temizleyici, fritöz | Xiaomi Home | miIO / MIoT | UDP 54321 | IP + **token** + model |
| 2 kamera | Xiaomi Home | Mi kamera P2P | **go2rtc** köprüsü → RTSP | go2rtc'nin verdiği rtsp:// adresi |
| Kaira klima | NetHome Plus | Midea | TCP 6444 (V3) | IP + id + **token + key** |
| Günsan akıllı priz | GG Smart | Tuya | TCP 6668 (v3.3) | IP + device id + **local key** |
| Menzil genişletici | Tether | TP-Link | HTTP | Sadece IP |

### Gizli anahtarları bir kez alma (bilgisayarda, Python ile)

Bu anahtarlar cihaz ilk kurulurken bulutta oluşur; **bir kez** alınıp uygulamaya yazılır,
sonra her şey yerelde çalışır. Cihazı sıfırlayıp yeniden eşlersen anahtar değişir.

- **Xiaomi token**: `Xiaomi-cloud-tokens-extractor` (github.com/PiotrMachowski) — Xiaomi hesabınla
  girersin, her cihazın IP, token ve modelini listeler. Bölgeyi doğru seç (Türkiye hesapları genelde `de` veya `i2`/`sg`).
- **Günsan / Tuya local key**: `pip install tinytuya` → `python -m tinytuya wizard`.
  Tuya IoT geliştirici hesabı ister. GG Smart bir Tuya OEM uygulaması; hesabı Tuya IoT'ye bağlanamazsa
  prizi **Smart Life** uygulamasına yeniden eşle (aynı donanım çalışır), sonra wizard'ı Smart Life hesabıyla çalıştır.
  `python -m tinytuya scan` prizin sürümünü (3.3 / 3.4 / 3.5) gösterir.
- **Kaira (Midea) token + key**: `pip install msmart-ng` → `msmart-ng discover`.
  V3 cihazlar NetHome Plus bulutu üzerinden otomatik doğrulanır. Midea anahtar servislerini kademeli
  kapatıyor; **anahtarları bulduğun an bir yere kaydet.**

### Kameralar (Xiaomi)

Xiaomi kameralar RTSP vermez. Çözüm: evdeki bir bilgisayarda (Windows'ta da çalışır) **go2rtc**
(v1.9.13+) çalıştır, `xiaomi` kaynağıyla kameraları ekle. go2rtc kamerayı yerelden okur
(şifreleme anahtarı için her bağlantıda kısa bir internet erişimi gerekir) ve
`rtsp://BILGISAYAR_IP:8554/kamera1` olarak yayınlar. Bu adresi uygulamada RTSP cihazı olarak ekle.
Not: Her Xiaomi kamera modeli desteklenmiyor; go2rtc'nin destek listesine bak.

### Cihaz internete bağlı değilse ne olur?

Cihazın **evin Wi-Fi'ına** bağlı olması yeterli; internete çıkışı olmasa da yerel protokol çalışır.
İstersen modeminde bu cihazların internete çıkışını kapatabilirsin (gizlilik). İstisnalar:
- Anahtarları (token/key) almak için **bir kez** internet gerekir.
- Xiaomi kameralar go2rtc ile her bağlantıda anahtar almak için kısa süre internet ister.
- Cihazlar hiç Wi-Fi'a bağlı değilse (yalnızca Bluetooth/kızılötesi): bir **ESP32 + IR verici**
  (ESPHome) ile klima kumandası taklit edilir, ya da Zigbee'ye geçilir. Bu cihazlarda gerekmez.

**İpucu:** Modeminden her cihaza **sabit IP (DHCP rezervasyonu)** ver; yoksa IP değişince bağlantı kopar.

## Alternatif: Google Home

Hepsini Google Home'da da toplayabilirsin (Xiaomi Home ve Tuya/Smart Life tabanlı uygulamalar Google Home'a
bağlanabiliyor; NetHome Plus ve Tether için Google Home'daki "Works with Google" listesinden kontrol et), ama Google Home **bulut** üzerinden çalışır: internet giderse kontrol de gider ve
yerel ağ şartını karşılamaz. Bu yüzden ana çözüm bu uygulama; Google Home'u sesli komut için ek olarak kullanabilirsin.

## Alternatif köprü: Home Assistant

Evde sürekli açık bir bilgisayar / Raspberry Pi varsa Home Assistant kurmak, Kaira klima ve kameralar için
en hızlı yoldur. Uygulama `Home Assistant köprüsü` protokolüyle onlara bağlanır (entity_id + jeton).

## Güvenlik

- Token ve anahtarlar telefonda Android Keystore ile şifrelenerek saklanır (`data/SecretCipher.kt`).
- Yedekler parolayla AES-256-GCM şifrelenir (`data/BackupCrypto.kt`).
- Bu depoda hiçbir gerçek cihaz IP'si, token veya anahtar yoktur; cihazlar uygulama içinden eklenir.
