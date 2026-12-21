# گزارش تحلیل معماری اپلیکیشن مرجع (`itell-1.9-58.apk`) — فاز ۱

**هدف تحلیل:** بررسی مستقل، قانونی و معماریِ فایل `itell-1.9-58.apk` (نسخه `1.9`، `versionCode = 58`) جهت درک سازوکارهای فنی، APIهای رسمی اندروید، کتابخانه‌های صوتی و دلیل نیاز آن به Wireless Debugging — بدون کپی‌برداری از کد اختصاصی، استخراج کلید/اطلاعات محرمانه یا دور زدن سازوکارهای امنیتی سیستم‌عامل.

---

## ۱. شواهد قطعی (Confirmed Evidence)

تمامی موارد زیر مستقیماً از بررسی `AndroidManifest.xml`، فراداده‌های بیلد (`kotlin-tooling-metadata.json` و `app-metadata.properties`)، فهرست فایل‌های ZIP، هدر ELF کتابخانه بومی و ارجاعات APIهای رسمی اندروید در `classes.dex` تایید شده‌اند:

### ۱.۱ زبان، ابزار بیلد و نسخه‌های اندروید
- **زبان اصلی:** Kotlin (`2.1.0`) با هدف JVM 17
- **سیستم بیلد:** Gradle `8.7` + Android Gradle Plugin `8.6.0`
- **بسته (Package):** `com.itellapp.android`
- **نسخه‌های اندروید:** `minSdkVersion = 31` (اندروید ۱۲)، `compileSdkVersion = 35` (اندروید ۱۵)، `targetSdkVersion = 36` (اندروید ۱۶)
- **چارچوب رابط کاربری:** Viewهای استاندارد اندروید (ارجاعی به `androidx/compose` وجود ندارد) + کدها در یک فایل `classes.dex` با R8/ProGuard فشرده و مبهم‌سازی (obfuscated) شده‌اند.
- **پشتیبانی از حالت Picture-in-Picture (PiP):** دو اکتیویتی راهنمای تصویری (`GuidePip` و `TestCallPip`) همراه با ویدیوهای آموزشی فارسی/انگلیسی در `assets/guide/` برای مراحل Developer Options، Wireless Debugging، جفت‌سازی ۶ رقمی، Restricted Settings و بهینه‌سازی باتری.

### ۱.۲ کتابخانه بومی و معماری صوتی
- **کتابخانه بومی:** تنها دو فایل باینری در `lib/` وجود دارد:
  - `lib/arm64-v8a/libitellpcm.so` (۲۰٬۴۲۴ بایت)
  - `lib/armeabi-v7a/libitellpcm.so` (۱۸٬۹۴۴ بایت)
- **یافته بسیار مهم درباره `libitellpcm.so`:** بررسی هدر ELF نشان می‌دهد این فایل دارای `PT_INTERP = /system/bin/linker64` است؛ یعنی **یک فایل اجرایی مستقل (Standalone PIE Executable)** است که برای استخراج شدن در مسیر اجرایی `nativeLibraryDir` با پسوند `.so` بسته‌بندی شده، نه یک کتابخانه JNI معمولی! این فایل فقط به `libc.so`، `libm.so` و `libdl.so` لینک شده و رشته‌هایی نظیر `Incall_Music`، `pipe:` و `in-call` در آن دیده می‌شود.
- **نبود WebRTC و Oboe:** هیچ کتابخانه `libwebrtc.so` یا `oboe` در APK وجود ندارد.
- **کدک صوتی:** در `classes.dex` استفاده از `android.media.MediaCodec` با MIME Type **`audio/opus`** تایید شده است. علاوه بر آن، فایل‌های صوتی راهنمای ارقام (`assets/digits/{fa,en,ar,tr,ur,id,zh}/1..9.ul`) با فرمت G.711 μ-law برای تست صوتی تماس (`TestCallPip`) قرار دارند.
- **APIهای صوتی اندروید:** `AudioRecord`، `AudioTrack`، `AudioManager`، `AudioAttributes`، `AudioDeviceInfo`، `AudioFocusRequest`، `AudioRouting` و `AudioRecordingConfiguration`.

### ۱.۳ دلیل واقعی نیاز به Developer Options، Wireless Debugging و کد ۶ رقمی (یافته کلیدی)
شواهد قطعی در مانیفست و `classes.dex`:
- کشف سرویس‌های **`_adb-tls-pairing._tcp`** و **`_adb-tls-connect._tcp`** از طریق `NsdManager`.
- اجزای اختصاصی در مانیفست:
  - `com.itellapp.android.adb.GuidePip`، `SetupGuide$Receiver`، `UsbSetup$Receiver` (با مجوز `WRITE_SECURE_SETTINGS`)
  - `com.itellapp.android.shell.ShellBinderProvider` (با مجوز `INTERACT_ACROSS_USERS_FULL`)
  - ارجاع به **`app_process`**، **`CAPTURE_AUDIO_OUTPUT`**، **`CALL_AUDIO_INTERCEPTION`**، **`VOICE_DOWNLINK`** و **`VOICE_UPLINK`**.
  - در بخش `<queries>` مانیفست، بسته‌های مدیریت روت **`com.topjohnwu.magisk`** و **`com.rifsxd.ksunext`** (KernelSU Next) نیز بررسی می‌شوند.

**نتیجه قطعی:** اپلیکیشن مرجع برای دسترسی به صدای تماس مخابراتی روی گوشی‌های بدون روت، از API عمومی اپلیکیشن‌های عادی اندروید استفاده نمی‌کند؛ بلکه از طریق **جفت‌سازی ADB Wireless Debugging (کد ۶ رقمی)** به سرویس `adbd` متصل می‌شود و یک فرایند کمکی (`app_process` / `ShellBinderProvider`) را تحت **کاربر `shell` (UID 2000)** اجرا می‌کند (الگوی مشابه Shizuku) و در صورت وجود روت (Magisk/KernelSU) یا دسترسی ALSA، فایل اجرایی `libitellpcm.so` (`Incall_Music`) را به‌کار می‌گیرد.

### ۱.۴ معماری مدیریت تماس، بلوتوث، وای‌فای و سرویس پس‌زمینه
- **کنترل تماس (کاملاً مجاز و رسمی):**
  - سرویس `com.itellapp.android.call.CompanionCalls` از نوع `android.telecom.InCallService` با مجوز `BIND_INCALL_SERVICE` و **`android.permission.CALL_COMPANION_APP`** به همراه **`CompanionDeviceManager`** (`android.software.companion_device_setup`).
  - این الگو به اپ اجازه می‌دهد بدون مجبور کردن کاربر به تغییر شماره‌گیر پیش‌فرض (`ROLE_DIALER`)، وضعیت تماس‌ها را بخواند و کنترل کند.
  - استفاده از `TelephonyManager.UssdResponseCallback` و `android.telephony.emergency.EmergencyNumber`.
- **بلوتوث:**
  - `BluetoothGattServer`، `BluetoothLeAdvertiser`، `AdvertisingSet` و `CompanionDeviceManager` (ارتباط BLE GATT — نه Bluetooth HFP HF).
- **وای‌فای و شبکه:**
  - `NsdManager` (کشف شبکه محلی)، `WifiManager.LocalOnlyHotspotCallback` (هات‌اسپات محلی مستقیم)، `ConnectivityManager.NetworkCallback`، `SSLSockets` (ارتباط رمزنگاری‌شده TLS)، و یک `VpnService` به همراه فهرست دامنه‌ها و IPهای ایران (`assets/direct/ir-domains.txt` و `ir-v4.txt`).
- **سرویس پس‌زمینه و راه‌اندازی پس از ری‌استارت:**
  - `BridgeService` با `foregroundServiceType = 2064` (`0x0810` = `CONNECTED_DEVICE | SHORT_SERVICE`)
  - `LockedBootReceiver` و `LockedBeacon` با `directBootAware="true"` در فرایند مجزای `:locked` (برای آماده‌به‌کار بودن حتی قبل از باز شدن قفل صفحه پس از ری‌استارت!).

---

## ۲. تفکیک فرضیات از شواهد (Assumptions vs. Confirmed)

| مورد | وضعیت | توضیح |
| :--- | :---: | :--- |
| استفاده از ADB TLS Wireless Debugging برای اجرای `app_process` تحت UID 2000 (`shell`) | **تاییدشده (Confirmed)** | وجود `_adb-tls-pairing._tcp`، `_adb-tls-connect._tcp`، `app_process`، `ShellBinderProvider` و ویدیوهای `other-fa-wireless.mp4` |
| انتقال صدا با کدک Opus از طریق `MediaCodec` | **تاییدشده (Confirmed)** | وجود `android.media.MediaCodec` و `audio/opus` و عدم وجود `libwebrtc.so` |
| استفاده از `CompanionDeviceManager` + `CALL_COMPANION_APP` + `InCallService` | **تاییدشده (Confirmed)** | صراحتاً در `AndroidManifest.xml` و `classes.dex` ثبت شده است |
| نحوه دقیق تزریق Uplink روی تک‌تک مدل‌های سامسونگ/شیائومی/پیکسل در نسخه اندروید ۱۵ و ۱۶ | **فرضیه / نیازمند تست فیزیکی** | بدون اجرای روی دستگاه واقعی و بدون دیکامپایل کد اختصاصی، میزان موفقیت Uplink در برابر Downlink روی هر OEM قابل تایید تجربی نیست؛ اما وجود `Incall_Music` و کوئری Magisk/KernelSU نشان می‌دهد تزریق Uplink صرفاً از طریق `shell` روی همه دستگاه‌ها پایدار یا ممکن نیست |

---

## ۳. کدام بخش‌ها با APIهای مجاز و رسمی اندروید در RAVA قابل پیاده‌سازی مستقل هستند؟

| قابلیت مشاهده‌شده | وضعیت مجاز بودن در اندروید رسمی | تصمیم مهندسی برای RAVA |
| :--- | :---: | :--- |
| `CompanionDeviceManager` + `CALL_COMPANION_APP` + `InCallService` | **کاملاً مجاز و مستند (API 31+)** | **اضافه می‌شود به RAVA** تا کنار `ROLE_DIALER` کار کند |
| `WifiManager.LocalOnlyHotspot` + `NsdManager` + `SSLSockets` (TLS 1.3) | **کاملاً مجاز و مستند** | **تقویت می‌شود در `:core-transport`** |
| BLE GATT Server + `AdvertisingSet` + MTU Fragmentation | **کاملاً مجاز و مستند** | پیاده‌سازی‌شده در `BleGattTransport` |
| `MediaCodec` (`audio/opus`) + Oboe/WebRTC | **کاملاً مجاز و مستند** | موتور Opus/Oboe/WebRTC در `:core-audio` |
| `DirectBootAware` Receiver + `EmergencyNumber` API | **کاملاً مجاز و مستند** | اضافه می‌شود به `:app` و `:core-telecom` |
| **ADB Wireless Debugging + `app_process` (UID 2000 `shell`)** | **غیرمجاز برای محصول تجاری Google Play / خارج از مرز امنیتی اپ‌های مصرف‌کننده** | **در RAVA پیاده‌سازی نمی‌شود** (ناقض اصل عدم تکیه بر Developer Options/ADB و عدم دور زدن مرزهای امنیتی OS) |
| **تزریق روت / ALSA `Incall_Music` (Magisk/KernelSU)** | **نیازمند Root / خارج از نسخه مصرف‌کننده** | **در RAVA پیاده‌سازی نمی‌شود** |
