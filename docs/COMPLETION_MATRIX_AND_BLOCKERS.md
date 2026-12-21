# ماتریس تکمیل ویژگی‌به‌ویژگی و فهرست موانع فنی باقی‌مانده — فاز ۵

**تاریخ به‌روزرسانی:** ۱۴۰۵/۰۹/۳۰ (۲۰۲۶-۱۲-۲۱)  
**وضعیت بیلد واقعی:** `BUILD SUCCESSFUL` (`./gradlew clean assembleDebug :core-protocol:test testDebugUnitTest lintDebug --offline` در ۳۸ ثانیه، ۴۳۷ تسک)  
**فایل APK ساخته‌شده:** `app/build/outputs/apk/debug/app-debug.apk`  
- **حجم:** `129,880,904` بایت (~۱۲۴ مگابایت)  
- **SHA-256:** `b82ab3bd6a3c33cde968f7717946f7137697d4680b612cc9dff98d3e822ad8a7`  
- **لاگ کامل بیلد و Lint:** `docs/build-logs/full-clean-build.log`

---

## ۱. ماتریس تکمیل ویژگی‌به‌ویژگی (Feature-by-Feature Completion Matrix)

| # | ویژگی / زیرسیستم | وضعیت کدنویسی | وضعیت بیلد و تست خودکار | وضعیت تست روی دستگاه فیزیکی | توضیحات صادقانه |
| :-: | :--- | :---: | :---: | :---: | :--- |
| 1 | **پروتکل مشترک RAVA Link v1 (`rava.proto`)** | کامل | `PASS` (پایتون + ۴ تست JVM) | `NOT_TESTED` | هر ۳۱ پیام کنترلی، ۹ وضعیت تماس و بردارهای فریم‌بندی BLE تایید شد |
| 2 | **امنیت، Android Keystore، X25519/SAS و AES-256-GCM** | کامل | `PASS` (۳ تست JVM) | `NOT_TESTED` | کاملاً مستقل از Developer Options / ADB |
| 3 | **موتور سازگاری دستگاه و امضای Ed25519** | کامل | `PASS` (۳ تست JVM) | `NOT_TESTED` | هرگز از نام مدل گوشی، سازگاری کامل استنتاج نمی‌کند |
| 4 | **کنترل تماس مخابراتی (`RavaInCallService` + Dual SIM + Emergency Guard)** | کامل | `PASS` (۳ تست JVM + `lintDebug`) | `NOT_TESTED` | پشتیبانی از `ROLE_DIALER` و مجوز رسمی `CALL_COMPANION_APP`؛ تماس اضطراری روی پل مسدود است |
| 5 | **موتور صوتی بومی C++17 (`Oboe` + Jitter Buffer + PLC + Drift Resampler)** | کامل | `PASS` (۳ معماری + هم‌ترازی 16KB + ۳ تست JVM) | `NOT_TESTED` | `librava_audio_engine.so`، `liboboe.so` و `libjingle_peerconnection_so.so` داخل APK قرار دارند |
| 6 | **صدای دوطرفه تماس مخابراتی روی گوشی عادی بدون روت و بدون سخت‌افزار** | **مسدود توسط OS** | تشخیص صادقانه `PASS` | **`BLOCKED`** | اندروید عادی بدون روت/امضای OEM دسترسی مستقیم Rx/Tx مودم را نمی‌دهد (جزئیات در `CELLULAR_AUDIO_FEASIBILITY_REPORT.md`) |
| 7 | **صدای دوطرفه از طریق پل مجاز USB-C UAC / HFP / OEM Privileged** | پیاده‌سازی‌شده (`AudioRecord` + `NativeAudioBridge`) | `PASS` (کامپایل + `lintDebug`) | `NOT_TESTED` | نیازمند اتصال سخت‌افزار پل مجاز یا بیلد امضاشده OEM روی دستگاه واقعی |
| 8 | **لایه انتقال چندحالته (Wi-Fi محلی، BLE GATT، اینترنت WebRTC، روتر خودکار)** | کامل | `PASS` (۳ تست JVM + `lintDebug`) | `NOT_TESTED` | صدای BLE تا اثبات عملی روی سخت‌افزار غیرفعال (`false`) است |
| 9 | **پیامک دو سیم‌کارت فارسی UCS-2، فیلتر OTP و نرمال‌ساز `+98`/`09`** | کامل | `PASS` (۲ تست JVM + `lintDebug`) | `NOT_TESTED` | مخفی‌سازی کدهای OTP در صفحه قفل به‌صورت پیش‌فرض و رضایت مجزا |
| 10 | **دیتابیس Room v2 (`MIGRATION_1_2`) و DataStore** | کامل | `PASS` (KSP + `lintDebug`) | `NOT_TESTED` | `allowBackup="false"` برای حفظ کلیدها و پیام‌ها |
| 11 | **سرویس پس‌زمینه Foreground، خودترمیمی و رابط کاربری فارسی ۱۳ صفحه‌ای** | کامل | `PASS` (کامپایل APK + `lintDebug`) | `NOT_TESTED` | Material 3 با رنگ `#0070FF`، راست‌به‌چپ، دارک مود و دکمه Runtime Permissions |
| 12 | **بک‌اند اختیاری Cloudflare Workers / Durable Objects / D1** | کامل | `NOT_TESTED` (نیازمند `npm install` آنلاین در `backend/`؛ مایگریشن SQL در SQLite تایید شد) | `NOT_TESTED` | بدون ذخیره صدا/پیامک/مخاطب؛ TURN خارجی استاندارد ضروری است |

---

## ۲. فهرست دقیق موانع فنی باقی‌مانده (Remaining Technical Blockers)

1. **مانع اصلی تجاری (Blocker #1 — سیستم‌عاملی):**
   - **دستیابی به صدای دوطرفه تماس مخابراتی صرفاً نرم‌افزاری بدون سخت‌افزار جانبی و بدون روت در اندروید ۱۱–۱۶:**
     - بدون استفاده از ترفند غیرمجاز ADB Wireless Debugging (`shell` UID 2000 `app_process` همانند اپلیکیشن مرجع) یا روت (`Incall_Music` / Magisk)، سیستم‌عامل اندروید به هیچ اپلیکیشن مصرف‌کننده اجازه خواندن `VOICE_DOWNLINK` و تزریق `AUDIO_DEVICE_OUT_TELEPHONY_TX` را نمی‌دهد، و iOS نیز نقش Bluetooth HFP Hands-Free (HF) را نمی‌پذیرد.
     - **تصمیم محصولی لازم پیش از توسعه iOS:** باید انتخاب شود که مسیر تجاری صدای دوطرفه کدام خواهد بود:
       - **مسیر الف:** همکاری رسمی با سازنده (OEM Pre-install با مجوزهای `/system/priv-app/`) یا اپراتور (IMS/SIP Forking)،
       - **مسیر ب:** ارائه دانگل/پل صوتی مجاز USB-C یا Bluetooth HFP اختصاصی بدون نیاز به روت،
       - **مسیر ج:** عرضه نسخه مصرف‌کننده شفاف در حالت `CALL_CONTROL_ONLY` + پیامک + مخاطبین (تا زمان حل مسیر الف یا ب).
2. **مانع دوم (Blocker #2 — نبود لایه TLS/AEAD فعال در handshake زنده `LocalWifiTransport` و `WebRtcPeerConnection` کامل):**
   - فریم‌بندی و رمزنگاری `SessionCryptoEngine` (X25519 + AES-256-GCM) و دیسپچر پروتکل آماده و تست‌شده هستند، اما پیوند نهایی handshake با کلیدهای نشست روی سوکت `LocalWifiTransport` و مدیریت چرخه کامل `org.webrtc.PeerConnection` نیازمند تست دوطرفه زنده هم‌زمان با کلاینت iOS است.
3. **مانع سوم (Blocker #3 — تست فیزیکی روی سخت‌افزار واقعی):**
   - هیچ تست فیزیکی روی گوشی‌های سامسونگ/شیائومی/پیکسل/آنر/اوپو/ویوو و آیفون واقعی انجام نشده است؛ تمام اهداف کارایی (تاخیر زیر ۱۰۰ms در LAN، مکالمه ۲ ساعته بدون drift، افت بسته ۱ تا ۱۰ درصد، Doze و باتری) تا زمان اجرای آزمایشگاهی `NOT_TESTED` باقی می‌مانند.
4. **مانع چهارم (Blocker #4 — اجرای `npm test` در پوشه `backend/`):**
   - Node.js `v22.14.0` نصب شده و اسکیمای D1 SQLite اعتبارسنجی شده، اما `npm install` برای دانلود `vitest` و `@cloudflare/workers-types` در پوشه `backend/` هنوز اجرا نشده است.
