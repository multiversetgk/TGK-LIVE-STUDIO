# TGK STUDIO — Android Build & Signed Release Guide

## Prerequisites

- **JDK**: Temurin / OpenJDK **17** (`JAVA_HOME` pointing to JDK 17).
- **Android SDK**: Platform API **35** (`compileSdk = 35`, `targetSdk = 35`, `minSdk = 29`), Build-Tools `35.0.0`.
- **Gradle**: `8.11.1` (configured in `gradle/wrapper/gradle-wrapper.properties`, or run `gradle wrapper` once if exporting from source zip).

## 1. Local Debug APK Build

```bash
cd tgk-studio-android
./gradlew :app:assembleDebug
```

Output:
`app/build/outputs/apk/debug/app-debug.apk`

## 2. Running the Full Android Test Suite

```bash
# Pure JVM + MockWebServer + Unit & Integration tests across all 23 modules
./gradlew testDebugUnitTest

# Static Android Lint checks
./gradlew lintDebug

# Instrumented Jetpack Compose UI tests (requires connected Android 10–15 device/emulator)
./gradlew :app:connectedDebugAndroidTest
```

## 3. Generating a Production Signing Keystore (One-Time)

Never commit `.jks` keystores or `keystore.properties` to source control.

```bash
keytool -genkeypair -v \
  -keystore tgk-studio-release.jks \
  -alias tgk-studio-upload \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000
```

## 4. Building a Signed Release APK & Play App Bundle (AAB)

### Option A: Environment Variables (Recommended for CI/CD)

```bash
export TGK_KEYSTORE_PATH="/secure/path/tgk-studio-release.jks"
export TGK_KEYSTORE_PASSWORD="<store-password>"
export TGK_KEY_ALIAS="tgk-studio-upload"
export TGK_KEY_PASSWORD="<key-password>"
export TGK_VERSION_CODE=1
export TGK_VERSION_NAME="1.0.0"

./gradlew :app:assembleRelease :app:bundleRelease
```

### Option B: Local `keystore.properties` (Gitignored)

Copy `keystore.properties.example` to `keystore.properties`, fill in your values, and run:

```bash
./gradlew :app:assembleRelease :app:bundleRelease
```

Outputs:
- Signed APK (V2/V3/V4): `app/build/outputs/apk/release/app-release.apk`
- Google Play Bundle: `app/build/outputs/bundle/release/app-release.aab`
- R8 Mapping File (upload to Play Console for crash symbolication): `app/build/outputs/mapping/release/mapping.txt`

## 5. GitHub Actions CI/CD Secrets

Configure these repository secrets before triggering `.github/workflows/android-ci-release.yml`:

| GitHub Secret | Description |
| --- | --- |
| `TGK_KEYSTORE_BASE64` | Base64-encoded contents of `tgk-studio-release.jks` (`base64 -w 0 tgk-studio-release.jks`) |
| `TGK_KEYSTORE_PASSWORD` | Keystore password |
| `TGK_KEY_ALIAS` | Signing key alias |
| `TGK_KEY_PASSWORD` | Signing key password |
