# TGK STUDIO – Ultimate Streaming Studio Architecture

## 1. Architectural Principles

TGK STUDIO is a 100% native Android Kotlin & Jetpack Compose multi-module application built from scratch.

- **Zero WebView / Zero HTML wrapper**: All UI is rendered via Jetpack Compose and Material 3.
- **Strict UI / Engine Decoupling**: Feature modules depend only on `:core`, `:core-ui`, and `:domain`. Native media (`:core-media`), audio DSP (`:core-audio`), and RTMP transport (`:integrations-rtmp`) never import Jetpack Compose.
- **Zero Cross-Feature Coupling**: The 11 `:feature-*` modules cannot depend on each other; navigation is coordinated at the `:app` host boundary via type-safe `@Serializable` `TgkRoute` contracts in `:core-ui`.
- **Pure JVM Domain & Core**: `:core` and `:domain` apply `tgk.jvm.library` with zero Android SDK dependencies for sub-second unit test execution.

## 2. 23-Module Acyclic Dependency Graph (DAG)

| Layer | Modules | Allowed Internal Dependencies |
| :--- | :--- | :--- |
| **Application** | `:app` | Wires `:core*`, `:domain`, `:data`, `:integrations-*`, and all 11 `:feature-*` modules |
| **Feature (11)** | `:feature-home`, `:feature-live-studio`, `:feature-multistream`, `:feature-audio`, `:feature-video`, `:feature-scenes`, `:feature-overlays`, `:feature-chat`, `:feature-recordings`, `:feature-analytics`, `:feature-settings` | `:core`, `:core-ui`, `:domain` only |
| **Data** | `:data` | `:core`, `:core-network`, `:core-security`, `:domain`, `:integrations-*` |
| **Integrations (3)** | `:integrations-youtube`, `:integrations-facebook`, `:integrations-rtmp` | `:core`, `:core-network`, `:core-security`, `:core-media`, `:core-audio`, `:domain` |
| **Core Infra (5)** | `:core-ui`, `:core-media`, `:core-audio`, `:core-network`, `:core-security` | `:core` (+ `:domain` where contract models are shared; `:core-network` -> `:core-security`) |
| **Pure JVM (2)** | `:domain`, `:core` | `:domain` -> `:core`; `:core` -> none |

## 3. Security & Privacy Invariants

1. **No OAuth Client Secrets in APK**: YouTube and Facebook sign-in flows use RFC 7636 OAuth 2.0 PKCE via AppAuth (`net.openid:appauth`) with build-time `manifestPlaceholders["appAuthRedirectScheme"]`.
2. **Hardware-Backed Android Keystore**: `AndroidKeystoreSecretStore` in `:core-security` encrypts all RTMP stream keys and OAuth tokens with `AES/GCM/NoPadding` (256-bit) inside `AndroidKeyStore`.
3. **Zero Stream Keys in Logs**: `StreamKeyRedactor` strips `rtmp://` / `rtmps://` keys, `Bearer` headers, and token query parameters inside `NetworkModule`'s `HttpLoggingInterceptor` before any Logcat call.
4. **Hardened Manifest**: `android:allowBackup="false"`, `data_extraction_rules.xml` excludes databases and SharedPreferences, and `network_security_config.xml` blocks cleartext HTTP globally.

## 4. Adaptive Phone & Tablet Orientation Architecture

`MainActivity` computes `WindowSizeClass` and `Configuration.ORIENTATION_LANDSCAPE`, passing them to `TgkAdaptiveScaffold`:
- **Phone Portrait**: Bottom `NavigationBar` (5 primary destinations) + full-width vertical workspace.
- **Phone Landscape & Tablet Portrait**: Compact left `NavigationRail` maximizing horizontal broadcast canvas space.
- **Tablet Landscape**: `PermanentNavigationDrawer` exposing all 11 studio feature modules simultaneously.

## 5. Build & Verification Commands

Requirements: **Android Studio Ladybug / Meerkat+**, **JDK 17**, **Android SDK Platform 35 (API 35)**, **Gradle 8.11+**.

```bash
# 1. Verify pure Kotlin JVM unit tests (fast — no emulator required)
./gradlew :core:test :domain:test

# 2. Run all Android module unit tests
./gradlew testDebugUnitTest

# 3. Assemble debug APK and verify Hilt + KSP + Room code generation
./gradlew :app:assembleDebug

# 4. Run Room & Compose Navigation instrumented integration tests on device/emulator
./gradlew connectedDebugAndroidTest
```

## 6. Phase 2 Native Media Capture & Streaming Pipeline

`TgkMediaEngine` (`:app`) implements `:domain`'s `MediaEngine` interface by composing four independent, replaceable layers:

1. **Capture Layer (`:core-media`, `:core-audio`)**:
   - `MediaProjectionCaptureSource`: Registers Android 14+ `MediaProjection.Callback` before `createVirtualDisplay()`, reacts to user revocation (`onStop()`) and capture resize (`onCapturedContentResize()`).
   - `CameraXCaptureSource`: Verifies `CAMERA` permission and binds `ProcessCameraProvider` Preview directly to the OpenGL ES input `Surface`.
   - `AudioRecordCaptureEngine` & `InternalAudioPlaybackCaptureEngine`: Explicit `RECORD_AUDIO` gating, USB/Bluetooth `AudioDeviceInfo` routing, Android 10+ `AudioPlaybackCaptureConfiguration` where permitted, and `AudioPcmMixer` 16-bit PCM bus mixing.
2. **Composition Layer (`:core-media`)**:
   - `GlEsVideoCompositor`: Dedicated `HandlerThread` running `EGL14` + `GLES20` external OES texture shaders (`GL_TEXTURE_EXTERNAL_OES`) and forwarding monotonic `EGLExt.eglPresentationTimeANDROID` timestamps into the encoder input `Surface`.
3. **Encoding Layer (`:core-media`)**:
   - `AndroidMediaCodecCapabilityProvider` & `HardwareEncoderQuotaManager`: Queries `MediaCodecList(REGULAR_CODECS)` and tracks `maxSupportedInstances` per hardware codec—never assuming multiple concurrent hardware encoders. Returns structured `ENCODER_EXHAUSTED` on limit reach unless software fallback is explicitly opted in.
   - `MediaCodecVideoEncoder` (AVC `COLOR_FormatSurface`) & `MediaCodecAudioEncoder` (AAC-LC).
4. **Transport & Reconnect Layer (`:integrations-rtmp`)**:
   - `RtmpSocketTransport`: Real TCP (`rtmp://`) and TLS (`rtmps://` with SNI + hostname verification) RTMP 1.0 handshake (C0/C1/C2 + S0/S1/S2), AMF0 command framing, and FLV video/audio packetization. Never fakes a connection.
   - `ReconnectCoordinator` + `AndroidNetworkAvailabilityObserver`: Network-validated exponential backoff reconnects with automatic SPS/PPS resend and IDR keyframe request.
5. **Foreground Service & Permissions (`:app`)**:
   - `StudioPermissionManager` gates all runtime permissions and single-use `MediaProjection` tokens.
   - `BroadcastForegroundService` promotes with runtime-computed `FOREGROUND_SERVICE_TYPE_CAMERA | MICROPHONE | MEDIA_PROJECTION`, handles Android 15 `onTimeout`, and performs idempotent teardown on stop/destroy.

## 7. Phase 3 Dynamic Multi-Output Engine

TGK STUDIO drives simultaneous multi-platform broadcasts without duplicating capture or redundant hardware encoders:

- **One Master Capture & Scene Composition (`:app`, `:core-media`)**:
  - `AndroidMultiOutputMasterCapture` owns ONE `VideoCaptureSource` (CameraX or MediaProjection) and ONE master audio mixer.
  - `MultiTargetGlEsSceneCompositor` binds ONE shared `EGLContext` + OES `SurfaceTexture` and renders dynamically attached per-profile `EGLWindowSurface`s with center-crop aspect transforms for Landscape `16:9`, Portrait `9:16`, and custom even resolutions.
- **Zero-Duplicate Profile Deduplication (`:domain`)**:
  - `EncoderProfileManager` groups destinations by canonical `compatibilitySignature()` (orientation, resolution, FPS, video/audio bitrate, keyframe interval) so compatible destinations share ONE hardware `MediaCodec` pipeline and fan out encoded AVC/AAC packets across independent RTMP/RTMPS sockets.
- **Hardware Capacity & Adaptive Quality Guard (`:domain`, `:core-media`)**:
  - `OutputCapacityManager` backed by `AndroidEncoderHardwareLimitsProvider` (`MediaCodecList`, `ConnectivityManager`, `PowerManager` thermal headroom) enforces strict concurrent hardware encoder caps (`HARDWARE_ENCODER_LIMIT_REACHED`), blocks silent overload, tracks per-output dropped frames and measured bandwidth, and generates actionable `AdaptiveQualitySuggestion`s (profile merge or bitrate/FPS/resolution step-down).
- **Isolated Sessions & Extensible Platform Adapters (`:domain`, `:integrations-*`, `:feature-multistream`)**:
  - `OutputSessionManager` (`MultiOutputEngine`) runs isolated bounded packet queues and independent `RtmpSocketTransport` connections per destination so a slow or disconnected endpoint never stalls healthy streams and can retry independently with SPS/PPS replay + IDR keyframe request.
  - `DestinationAdapter` + `DestinationAdapterRegistry` with Hilt `@IntoSet` multibinding integrates `YouTubeDestinationAdapter` (multi-channel), `FacebookLiveDestinationAdapter` (RTMPS-only Pages), `CustomRtmpDestinationAdapter`, and future platform adapters.
  - `MultistreamScreen` + `MultistreamViewModel` (`:feature-multistream`) expose full native Jetpack Compose controls strictly through `:domain` contracts.

## 8. Phase 4 Professional Audio Studio & Native Compose Application UI

- **Professional Audio Studio (`:domain`, `:core-audio`, `:feature-audio`)**:
  - `AudioMixerEngine` (`:domain`) and `AndroidAudioMixerEngine` (`:core-audio`) enumerate real Android audio inputs (`AudioManager.getDevices(GET_DEVICES_INPUTS)`) across Internal Mic, USB-C Mic, USB Audio Interface, Wired Headset Mic, Bluetooth Mic (SCO/LE Audio), and Android 10+ Internal Device Audio (`AudioPlaybackCapture`).
  - `AudioDeviceCallback` monitors hot-plug connections/disconnections in real time; `AudioFocusRequest` + `OnAudioFocusChangeListener` handle system interruptions; `NoiseSuppressor.isAvailable()` attaches hardware noise suppression when supported.
  - `AudioBusDspProcessor` executes per-bus 16-bit PCM DSP (ring-buffer delay 0–500 ms, noise gate, compressor, 5-band biquad EQ [80 Hz / 250 Hz / 1 kHz / 4 kHz / 12 kHz], and master brickwall limiter) alongside master A/V synchronization offset.
  - `AudioFeedbackLoopGuard` enforces wired/USB headphone isolation and automatically disables direct monitoring on speaker or Bluetooth SCO duplex routes (16 kHz mono limit), while `AudioStudioScreen` includes a real **Device Compatibility** screen.
- **9-Destination Native Jetpack Compose Broadcast UI (`:app`, `:feature-*`)**:
  - `TgkNavHost` wires the 9 main streaming destinations (`Home`, `Live Studio`, `Multi-Stream`, `Audio Studio`, `Overlays`, `Scenes`, `Recordings`, `Analytics`, `Settings`) across phone portrait/landscape and tablet adaptive layouts without any architecture-inspector tabs or placeholder controls.

## 9. Phase 5 Official Platform Integration Modules

- **Common Contract, Token Lifecycle & Test Harness (`:domain`, `:core-security`, `:app`)**:
  - `PlatformAdapter`, `PlatformTokenManager` (single-flight Mutex refresh, expiry skew, revocation cleanup), `PlatformRetryPolicy` (bounded exponential backoff on 429/5xx/IO only), `PlatformAdapterRegistry` (Hilt `@IntoSet`), and `MockPlatformAdapter` + `InMemoryPlatformTokenStore`.
  - `AndroidKeystorePlatformTokenStore` (`:core-security`) encrypts all per-account OAuth token bundles with dedicated AES-256-GCM aliases inside `AndroidKeyStore`.
- **YouTube (`:integrations-youtube`)**:
  - `YouTubeOAuthManager` implements official AppAuth RFC 7636 PKCE with `prompt=select_account consent` for multiple independently authorized accounts and zero client secrets in the APK.
  - `YouTubeDataApiClient` + `YouTubePlatformAdapter` integrate official YouTube Data API v3 (`channels`, `liveBroadcasts`, `liveStreams`, `liveBroadcasts/bind`, `liveBroadcasts/transition`, metadata update, status/health polling) with Keystore-encrypted stream names and `MockWebServer` tests.
- **Facebook Live (`:integrations-facebook`)**:
  - `MetaGraphApiClient` + `FacebookPlatformAdapter` integrate official Meta Graph API `v21.0` (`me/permissions`, `me/accounts`, `/{page-id}/live_videos`, status/end endpoints), enforcing authorized Pages, `publish_video` App Review checks, Meta Page eligibility thresholds, RTMPS-only stream URLs, and code `190` revocation handling.
- **Custom RTMP / RTMPS (`:integrations-rtmp`)**:
  - `CustomRtmpPlatformAdapter` validates `rtmp://` / `rtmps://` endpoints via `RtmpEndpointParser`, encrypts stream keys in Android Keystore, redacts `toString()` outputs, and deletes Keystore keys upon profile revocation.



## 10. Full 12-Screen Professional UI & Composition Services (Phase 6)

TGK STUDIO exposes all 12 production screens via `TgkNavHost` (`:app`) and `TgkRoute` (`:core-ui`), with every control wired directly to Hilt ViewModels and domain services:

1. **Home Dashboard (`:feature-home`)** — Broadcast readiness summary, quick multi-platform status, active microphone level, and Start Live entry.
2. **Live Studio (`:feature-live-studio`)** — Dual **Landscape 16:9 + Portrait 9:16** `SurfaceView` live previews, connected destinations, microphone activity meter, FPS & bitrate, dropped frames, recording status, network status, and live scene switching.
3. **Multi-Stream (`:feature-multistream`)** — Multi-account YouTube, Facebook Live Pages (RTMPS), Custom RTMP, shared encoder capacity planning, and per-output controls.
4. **Audio Studio (`:feature-audio`)** — Multi-bus DSP mixer, device enumeration, feedback loop guard, and Device Compatibility screen.
5. **Video Studio (`:feature-video`)** — CameraX optics, OpenGL ES compositor profile, hardware encoder codec, color space, and keyframe controls (`VideoStudioViewModel`).
6. **Scene Editor (`:feature-scenes`)** — Create, duplicate, rename scenes, add/remove sources, save/load scene profiles, and live scene switching via `StudioSceneService`.
7. **Overlay Editor (`:feature-overlays`)** — PNG & animated GIF graphics, text & logo overlays, positioning, animated transitions, z-order layering, opacity, scaling, and rotation via `StudioOverlayService`.
8. **Chat Studio (`:feature-chat`)** — Unified chat bound strictly to official YouTube Live Chat API & Meta Graph Live Comments readiness (zero fabricated messages).
9. **Recording Library (`:feature-recordings`)** — Local MediaMuxer MP4 recording management and playback.
10. **Analytics (`:feature-analytics`)** — Real hardware encoder, bandwidth, thermal, and per-output dropped-frame telemetry.
11. **Creator Hub (`:feature-home`)** — Pre-show readiness checklist, platform account health, and saved scene profile management (`CreatorHubViewModel`).
12. **Settings (`:feature-settings`)** — Hardware encoder quota policy, security guarantees, and diagnostics.
