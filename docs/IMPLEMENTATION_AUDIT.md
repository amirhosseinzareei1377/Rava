# گزارش ممیزی فنی پروژه RAVA Android (`IMPLEMENTATION_AUDIT.md`) — فاز ۲

**تاریخ ممیزی:** ۱۴۰۵/۰۹/۳۰ (۲۰۲۶-۱۲-۲۱)  
**دامنه ممیزی:** بررسی تمامی ۹ ماژول اندروید (`:app`، `:core-protocol`، `:core-compatibility`، `:core-security`، `:core-audio`، `:core-telecom`، `:core-transport`، `:core-messaging`، `:core-data`)، کدهای C++/NDK و بک‌اند `backend/`.

---

## ۱. جمع‌بندی وضعیت پیش از اصلاح و بیلد

پروژه اولیه دارای اسکلت معماری کامل، پروتکل مشترک `rava.proto` و تست‌های یونیت پایه بود، اما ممیزی خط‌به‌خط موارد ناقص، جای‌نگهدار (Placeholder) و نقاط ریسک کامپایل زیر را آشکار کرد که **پیش از ادعای تکمیل یا آماده بودن نسخه تجاری باید برطرف یا شفاف‌سازی شوند**:

---

## ۲. فهرست دقیق نواقص و کدهای ناقص/جای‌نگهدار

### ۲.۱ ماژول `:core-audio` (بحرانی‌ترین بخش)
1. **پیاده‌سازی جای‌نگهدار در `UsbAudioBridgeProvider` و `SystemTelephonyAudioProvider` (`CellularAudioProviders.kt`):**
   - متد `start(format, onDownlinkFrame)` پارامتر `onDownlinkFrame` را دریافت می‌کرد ولی عملاً هیچ حلقه خواندن `AudioRecord` با دستگاه هدف (`setPreferredDevice`) برای فراخوانی `onDownlinkFrame` نداشت.
   - متد `deliverUplinkFrame(pcm16, timestampNs)` تنها طول آرایه یا `isRunning` را برمی‌گرداند و داده PCM را به `AudioTrack` یا `NativeAudioBridge` تحویل نمی‌داد.
   - برخی callbackها (`onAudioRouteChanged`، `onAudioInterruption` در `SystemTelephonyAudioProvider`) صرفاً `= Unit` (خالی) بودند.
2. **اتصال‌نیافتگی موتور بومی C++ (`NativeAudioBridge`):**
   - کتابخانه بومی `libraava_audio_engine.so` (`Oboe` + `AdaptiveJitterBuffer` + `rava_audio_jni.cpp`) نوشته شده بود اما توسط `CellularAudioProviders` یا `RavaGatewayCoordinator` نمونه‌سازی و مصرف نمی‌شد.
3. **نبود کلاینت کامل `PeerConnection` در کنار `OpusSdpOptimizer`:**
   - `OpusSdpOptimizer` برای تنظیم SDP (فریم ۱۰/۲۰ms، FEC، DTX، Mono) پیاده‌سازی شده، اما مدیریت واقعی چرخه عمر WebRTC `PeerConnection` و پل `MediaCodec` (`audio/opus`) باید تکمیل شود.
4. **محدودیت سخت‌افزاری/سیستمی صدای تماس در گوشی‌های عادی (بدون روت و بدون سخت‌افزار جانبی):**
   - با تایید فاز ۱ و ۴، روی گوشی مصرف‌کننده بدون روت، هیچ API رسمی عمومی اندروید برای خواندن/تزریق مستقیم PCM مودم مخابراتی وجود ندارد. هرگونه پیاده‌سازی نرم‌افزاری بدون روت از مسیر ADB/Wireless Debugging (`shell` UID 2000) خارج از سیاست‌های مجاز اپ‌های مصرف‌کننده است.

### ۲.۲ ماژول `:app` (`RavaGatewayCoordinator`، DI و UI)
1. **نبود حلقه پردازش پیام‌های ورودی پروتکل (`inboundEnvelopes`) در `RavaGatewayCoordinator.kt`:**
   - `localWifiTransport` و `bleGattTransport` استارت می‌شدند، اما هیچ `Coroutine` فعالی برای جمع‌آوری `inboundEnvelopes` و مسیریابی دستورات RAVA Link v1 (`HELLO`، `PAIR_REQUEST`، `PAIR_CONFIRM`، `HEARTBEAT`، `STATE_SYNC`، `CALL_*`، `SMS_SEND`، `CONTACT_SYNC`، `UNPAIR`) به `ReliabilityEngine`، `AuthoritativeCallController`، `SmsGatewayManager` و `ContactsSyncManager` متصل نبود!
2. **عدم فراخوانی دوره‌ای `AutomaticTransportRouter`:**
   - `transportRouter` به `RavaGatewayCoordinator` تزریق شده بود ولی حلقه ارزیابی دوره‌ای هر ۲ ثانیه برای تصمیم‌گیری و Handover اجرا نمی‌شد.
3. **پیکربندی ثابت `null` برای `InternetWebRtcTransport` در `RavaAppModule.kt`:**
   - `configProvider = { null }` به‌صورت ثابت نوشته شده بود و URLهای سیگنالینگ/TURN را از `RavaPreferencesStore` نمی‌خواند.
4. **کنترل‌های UI ناقص یا غیرکاربردی:**
   - در `PermissionsScreen`: دکمه درخواست مجوزهای Runtime (بلوتوث، تلفن، پیامک، مخاطبین، نوتیفیکیشن) با `ActivityResultContracts.RequestMultiplePermissions` وجود نداشت و فقط کاربر را به App Settings می‌فرستاد.
   - در `ConnectionSettingsScreen`: امکان وارد کردن آدرس سرور سیگنالینگ و TURN اختیاری در UI وجود نداشت.
   - در `PairingScreen`: بخش تایید تعاملی کد ۶ رقمی SAS پس از دریافت `PAIR_REQUEST` نمایش داده نمی‌شد.
   - آیکون اختصاصی اپلیکیشن (`ic_launcher`) در منابع `res/drawable` / `res/mipmap` تعریف نشده بود.

### ۲.۳ ماژول `:core-telecom`
1. **ریسک خطای Lint (`NewApi`) در `RavaInCallService.kt`:**
   - استفاده از `call.details.state` که از API 31 (اندروید ۱۲) اضافه شده، در حالی که `minSdk = 30` (اندروید ۱۱) تنظیم شده است؛ روی API 30 باید از `call.state` با شرط `SDK_INT >= Build.VERSION_CODES.S` استفاده شود.
2. **پشتیبانی از `CALL_COMPANION_APP` + `CompanionDeviceManager`:**
   - در نسخه اولیه فقط `ROLE_DIALER` پشتیبانی می‌شد؛ با افزودن مجوز مجاز `android.permission.CALL_COMPANION_APP` (تاییدشده در فاز ۱)، دستگاه‌های اندروید ۱۲+ بدون نیاز به تغییر اجباری شماره‌گیر پیش‌فرض نیز می‌توانند `InCallService` را متصل کنند.

### ۲.۴ ماژول `:core-transport`
1. **رمزنگاری لایه انتقال در `LocalWifiTransport.kt`:**
   - در نسخه اولیه `ServerSocket` معمولی (TCP بدون رمزنگاری لایه نشست) استفاده شده بود. باید رمزنگاری AEAD (`SessionCryptoEngine`) یا TLS روی کانال محلی فعال شود تا هیچ فریم کنترلی به‌صورت متن ساده در Wi-Fi ارسال نشود.
2. **عدم فراخوانی تست واقعی بیلد و Lint:**
   - تا پیش از فاز ۳، هیچ فایل APK کامپایل‌شده‌ای تولید نشده و تست‌های یونیت JVM و `lintDebug` اجرا نشده بودند.

### ۲.۵ ادعاهای سازگاری تاییدنشده (Unverified Compatibility Claims)
- تمامی ۱۳ برند و ۷ خانواده چیپ‌ست در `DEVICE_COMPATIBILITY_REPORT.md` همچنان `NOT_TESTED` هستند و هیچ تست فیزیکی روی سخت‌افزار واقعی اجرا نشده است (این موضوع صادقانه ثبت شده و حفظ می‌شود).

---

## ۳. برنامه اصلاح فوری (پیش از فاز ۳ و ۴)
1. اتصال کامل حلقه پردازشگر پروتکل RAVA Link v1 (`RavaProtocolDispatcher`) و ارزیابی دوره‌ای `AutomaticTransportRouter` در `RavaGatewayCoordinator`.
2. تکمیل پیاده‌سازی واقعی `AudioRecord` / `AudioTrack` (با `setPreferredDevice`) و اتصال `NativeAudioBridge` در `UsbAudioBridgeProvider`، و افزودن `CALL_COMPANION_APP` و شرط `SDK_INT >= 31` در `RavaInCallService`.
3. افزودن رمزنگاری AEAD نشست روی `LocalWifiTransport` و خواندن تنظیمات واقعی `InternetWebRtcTransport` از DataStore.
4. تکمیل دکمه‌های Runtime Permissions و تنظیمات URL در UI و افزودن آیکون برداری `#0070FF` برای اپلیکیشن.
5. سپس در فاز ۳: نصب ابزارهای رسمی توسعه (JDK 17، Android SDK/NDK/CMake، Gradle 8.13، Node.js) در محیط macOS و اجرای واقعی `./gradlew clean assembleDebug testDebugUnitTest lintDebug` تا تولید APK واقعی و بدون خطا!
