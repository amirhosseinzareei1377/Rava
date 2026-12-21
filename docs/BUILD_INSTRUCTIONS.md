# RAVA Android — Reproducible Build Instructions

## 1. Prerequisites
- **JDK:** 17 (Temurin / JetBrains Runtime)
- **Android SDK:** Compile/Target SDK `35`, Build-Tools `35.0.0`, Minimum SDK `30` (Android 11)
- **Android NDK & CMake:** NDK `27.2.12479018`, CMake `3.22.1` (for `:core-audio` native C++ Oboe engine)
- **Gradle:** `8.13` (Android Studio Meerkat/Narwhal+ or CLI `gradle`)
- **Node.js (optional backend):** Node `22+` and Wrangler `4+`
- **Python 3:** Standard library only (for protocol test vector verification)

## 2. Validate Shared Protocol (No Android SDK Required)
```bash
python3 shared/protocol/test-vectors/validate_vectors.py
```

## 3. Bootstrap Gradle Wrapper (First-Time Source Clone)
If `gradle/wrapper/gradle-wrapper.jar` is not yet materialized locally:
```bash
gradle wrapper --gradle-version 8.13
```
Or open the project root directly in Android Studio, which automatically resolves Gradle `8.13`.

## 4. Run All Unit Tests & Build Debug APK
```bash
./gradlew testDebugUnitTest
./gradlew :app:assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

## 5. Build Release AAB (Without Committing Private Keys)
Provide signing credentials via environment variables (or a git-ignored `keystore.properties` in the repo root):
```bash
export RAVA_KEYSTORE_PATH="/path/to/rava-release.jks"
export RAVA_KEYSTORE_PASSWORD="***"
export RAVA_KEY_ALIAS="rava-upload"
export RAVA_KEY_PASSWORD="***"

./gradlew :app:bundleRelease
```
Output AAB: `app/build/outputs/bundle/release/app-release.aab`

## 6. Optional Cloudflare Workers Backend
```bash
cd backend
npm install
npm run types
npm run typecheck
npm test
npm run db:migrate:local
npm run dev
```
Before production deployment, set secrets via Wrangler (never commit secrets):
```bash
wrangler secret put APNS_PRIVATE_KEY_P8
wrangler secret put APNS_KEY_ID
wrangler secret put APNS_TEAM_ID
wrangler secret put TURN_API_TOKEN
wrangler secret put TURN_KEY_ID
```
