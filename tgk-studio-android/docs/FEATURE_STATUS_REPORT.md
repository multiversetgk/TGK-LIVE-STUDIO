# TGK STUDIO — Honest Feature Status Report

Updated after PR #8 (Local MP4 recording). This replaces the earlier report, which marked every feature
"TESTED". Automated unit tests and CI builds pass, but **nothing below has been verified on a physical
Android device yet** unless stated. "Works in code" means compiled and unit-tested, not field-proven.

Legend: **DONE (code + CI)** · **PARTIAL** · **NOT DONE** · none are "VERIFIED ON DEVICE" yet.

## 1. Completed (code + CI green, device test pending)

| Area | What exists |
| --- | --- |
| Go Live (multi-output) | One master scene, per-output encoder pipelines, native RTMP/RTMPS client (handshake, chunking, AMF0, FLV), per-output queues, isolated reconnect, foreground service, runtime permission + screen-capture consent flow |
| RTMP A/V sync | Per-stream timestamp rebasing (audio and video use different clocks) |
| Stream health | Per-output video/audio packet counters, bytes sent, bitrate, dropped frames, plain-language health messages (video missing, data stalled, low bitrate) |
| Dual Live | One horizontal 16:9 (1280x720) and one vertical 9:16 (720x1280) output from the same scene. YouTube needs a separate stream key for each |
| Destinations | YouTube, Facebook, Twitch, TikTok, Kick, Instagram, custom RTMP presets; stream keys stored only as Android Keystore ciphertext; destinations persist across restarts |
| Accounts / login | Real Google (YouTube) and Facebook OAuth with PKCE, no client secret in the app, disconnect, duplicate-channel handling, in-app Client ID entry |
| Screen overlay | Floating overlay with opacity, size, tab hiding, privacy auto-off, "show during live" switch, permission helper |
| Local MP4 recording | Real MediaMuxer MP4 output fed by the same encoder as the stream; Recordings screen with list, duration, size, free space, play, share, delete |
| Security | Keystore secrets, no plaintext tokens, stream keys never logged, fixed public debug keystore (not the release key) |
| CI / delivery | Unit tests, lint, debug APK build, auto-published test APK on the `latest-test` release |

## 2. Partial

| Area | Gap |
| --- | --- |
| Live chat | Provider classes and a chat screen exist; the on-stream overlay Chat tab is not wired to a live YouTube/Facebook feed, so moderation and chat overlay do not work end to end |
| Overlay Studio (editor) | Scene/overlay screens exist; a full drag/resize/rotate/layer editor with GIF/PNG assets is not complete |
| Scenes | Scene creation and profiles exist; the six default scenes (Starting Soon, Gameplay, Just Chatting, BRB, Ending, Custom) are not confirmed as shipped presets |
| Audio Studio | Capture, internal audio and mixer engines exist; the full UI (EQ, noise suppression, echo cancellation, USB/Bluetooth selection) is not confirmed end to end |
| Facebook | Page names show as "Facebook Page (id)" after restart; Facebook user tokens may be short-lived; Meta PKCE flow is documented by Meta as "in testing" |
| Recording | Records while a stream output is running; no standalone record-only start, no pause/resume, files are not copied into the Gallery |
| Settings | Some "Broadcast & Hardware Policy" toggles are local only and do not change engine behaviour |
| Bottom navigation | Currently Home / Live / Studio / Media / Profile (spec asks Home / Live Studio / Overlays / Recordings / Settings) |

## 3. Not done

- Beauty filter, virtual background, stream scheduling.
- Twitch/TikTok API integrations beyond RTMP presets.
- Release-signed APK (needs keystore secrets in GitHub; the CI release job is skipped without them).
- Any physical-device verification of RTMP ingest, camera/screen capture, OAuth, Dual Live, overlays and recording.

## 4. Known limitations

- 9:16 output is a centre-crop of the 16:9 master scene.
- Several simultaneous encoders are limited by the phone's hardware encoder count and heat.
- Multi-stream to the same YouTube channel needs one stream key per output.
- Google login needs your own Android OAuth client (package `com.tgk.studio`, SHA-1 of the debug keystore); Facebook needs your own Meta app. Until IDs are entered in Settings → Connected Accounts the Connect buttons stay disabled. This is intentional: no fake login.
- Facebook publishing permissions need Meta app review for non-admin users.
- Last observed on-device run: output reported LIVE at about 107 kbps against a 4500 kbps target, which suggested video frames were not flowing. Timestamp and telemetry fixes were shipped after that; re-test needed.

## 5. External configuration still required (cannot be done from code)

1. Google Cloud: Android OAuth client (package `com.tgk.studio`, SHA-1 `4D:C5:0B:1D:96:78:C2:1C:CC:2F:53:49:0D:15:51:C0:0A:68:50:17`), "Custom URI scheme" enabled, YouTube Data API v3 enabled.
2. Meta developers: Android platform (package `com.tgk.studio`, class `com.tgk.studio.MainActivity`, key hash `TcULHZZ4whzML1NJDRVRwApoUBc=`), redirect `com.tgk.studio:/oauth2redirect/facebook`, permissions `pages_show_list`, `pages_read_engagement`, `publish_video`.
3. Optional GitHub variables `YOUTUBE_ANDROID_CLIENT_ID`, `FACEBOOK_APP_ID`, and keystore secrets for signed release builds.
