# TGK STUDIO — Android Permissions & Play Store Declaration Guide

TGK STUDIO requests permissions strictly at runtime when the user invokes the corresponding broadcast capability, and degrades honestly if any permission is denied.

## Runtime & Normal Permissions Matrix

| Permission | Android API | Why TGK STUDIO Requests It | Behavior When Denied |
| --- | --- | --- | --- |
| `android.permission.CAMERA` | API 29+ | Live CameraX front/back video capture for 16:9 and 9:16 streaming and local MP4 recording. | Camera preview stays in standby; Screen Capture and audio-only prep remain available. |
| `android.permission.RECORD_AUDIO` | API 29+ | Capturing internal, USB-C, USB audio interface, wired headset, or Bluetooth SCO microphones via `AudioRecord`. | Live metering disabled; user prompted before starting audio capture or recording. |
| `android.permission.POST_NOTIFICATIONS` | API 33+ | Displays ongoing Foreground Service notification with a direct Stop Broadcast action. | Broadcast still runs on API 33+, with an in-app banner advising notification visibility. |
| `android.permission.BLUETOOTH_CONNECT` | API 31+ | Enumerates connected Bluetooth microphones via `AudioManager.getDevices` and handles SCO routing limitations honestly. | Bluetooth mic routing disabled; internal, wired, and USB audio remain unaffected. |
| `android.permission.INTERNET` & `ACCESS_NETWORK_STATE` | API 29+ | Official YouTube Data API v3, Meta Graph API v21.0, RTMP/RTMPS ingest, and `ConnectivityManager.NetworkCallback` loss recovery. | Normal permission; network loss triggers bounded exponential reconnects. |

## Foreground Service Types (Android 14 / 15 Compliance)

`BroadcastForegroundService` declares and activates ONLY the runtime-permitted foreground service flags via `ServiceCompat.startForeground`:

- `FOREGROUND_SERVICE_CAMERA` — Required while CameraX is actively capturing live video.
- `FOREGROUND_SERVICE_MICROPHONE` — Required while `AudioRecord` is capturing live audio.
- `FOREGROUND_SERVICE_MEDIA_PROJECTION` — Promoted **before** calling `MediaProjectionManager.getMediaProjection(...)` (Android 14 requirement) and stopped cleanly in `onTimeout` (Android 15 requirement).

## Internal Device / Game Audio (`AudioPlaybackCapture`)

- Available on **Android 10 (API 29)+** ONLY after the user explicitly grants system `MediaProjection` screen capture consent.
- Android OS blocks capture from apps that opt out via `android:allowAudioPlaybackCapture="false"` (DRM media, certain games, banking apps). TGK STUDIO detects and surfaces this honestly in Audio Studio Device Compatibility rather than simulating game audio.

## Google Play Console Declarations

1. **Foreground Service Permissions Form**: Provide screen recordings showing Live Camera Broadcast (`camera`), Audio Mixer (`microphone`), and Gameplay Screen Streaming (`mediaProjection`) with the visible persistent notification and Stop action.
2. **Data Safety Form**: Declare that OAuth tokens and RTMP stream keys remain encrypted locally on-device via Android Keystore (`AES-256-GCM`), `android:allowBackup="false"` is enforced, and credentials are never logged or transmitted to third-party analytics.
