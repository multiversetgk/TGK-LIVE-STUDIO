# TGK STUDIO — Production Release Checklist

Every box below must be verified on real hardware and CI before promoting a release build to production on Google Play.

## 1. Security Verification
- [ ] **OAuth 2.0 + PKCE**: Verify YouTube multi-account OAuth login uses AppAuth PKCE (`com.tgk.studio.oauth:/callback`) with zero client secrets in the APK or `BuildConfig`.
- [ ] **Android Keystore Encryption**: Confirm `AndroidKeystoreSecretStore` and `AndroidKeystorePlatformTokenStore` encrypt stream keys and OAuth tokens using Tink `AES256_GCM` hardware-backed keys.
- [ ] **Zero Log Leaks**: Run `adb logcat` during a failed RTMP connection and verify zero raw stream keys, Bearer tokens, or refresh tokens appear (all scrubbed by `StreamKeyRedactor` / `SecureStructuredLogger`).
- [ ] **Input & API Validation**: Verify `ApiRequestGuardInterceptor` blocks cleartext HTTP, private/metadata SSRF hosts, oversized payloads, and enforces per-host rate limits (`429`).
- [ ] **Backend-Only Payment Verification**: Confirm no paid feature unlocks from client-side flags; verify `/api/v1/billing/verify-entitlement` returns a signed backend `BackendEntitlementVerdict`.
- [ ] **Manifest Hardening**: Confirm `android:allowBackup="false"`, `android:debuggable="false"` (release), and `network_security_config.xml` has `cleartextTrafficPermitted="false"`.

## 2. Reliability & Stress Verification (Real Physical Android Devices)
- [ ] **Network Loss Recovery**: Toggle Airplane Mode mid-stream for 15 seconds -> verify `BroadcastReliabilityCoordinator` pauses cleanly and `OutputSessionManager` reconnects automatically when Wi-Fi/5G returns.
- [ ] **Audio Device Disconnect Recovery**: Unplug USB-C microphone and wired headphones mid-stream -> verify capture falls back to internal mic and direct monitoring immediately disables to prevent acoustic feedback.
- [ ] **Encoder Failure Recovery**: Verify `MediaCodec` transient fault steps down resolution/bitrate cleanly without crashing `BroadcastForegroundService`.
- [ ] **Thermal & Battery Protection**: Verify `PowerManager` thermal `MODERATE`/`SEVERE`/`CRITICAL` and low battery (`<= 10%` / `<= 5%` unplugged) trigger step-down and graceful shutdown.
- [ ] **Low Memory Handling**: Trigger `adb shell am send-trim-memory com.tgk.studio RUNNING_CRITICAL` -> verify overlay caches trim and broadcast stays stable.
- [ ] **Graceful Shutdown**: Press notification "Stop Broadcast" and verify RTMP socket teardown, MediaCodec release, EGL14 teardown, MP4 MediaMuxer finalization, and Foreground Service removal.

## 3. Platform App Review & Compliance
- [ ] **Google / YouTube OAuth Verification**: Complete Google OAuth consent screen verification for `youtube` and `youtube.force-ssl` scopes and register release SHA-256 fingerprint.
- [ ] **Meta App Review**: Complete Meta App Review approval for `pages_show_list`, `pages_read_engagement`, and `publish_video` before enabling Facebook Live publishing for general users.
- [ ] **Google Play FGS Review**: Submit video proof for `camera`, `microphone`, and `mediaProjection` foreground service types.

## 4. Build, Signing & Automated Tests
- [ ] `./gradlew testDebugUnitTest` — 100% passing (Unit, Security, Rate Limit, MockWebServer OAuth, Reliability, Multi-Output Stress, Audio DSP).
- [ ] `./gradlew lintDebug` — Zero critical/security errors.
- [ ] `./gradlew :app:connectedDebugAndroidTest` — Jetpack Compose UI tests passing on Android 10–15.
- [ ] `./gradlew :app:assembleRelease :app:bundleRelease` — Signed with production upload key (`V2/V3/V4`), verified via `apksigner verify --verbose`, R8 `mapping.txt` archived.
