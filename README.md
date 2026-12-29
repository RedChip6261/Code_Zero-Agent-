# Code_Zero

Native Android hands-free voice and screen automation agent powered by Google Gemini (REST `v1beta` + Live API WebSocket), built with Kotlin and Jetpack Compose for Android 14–17 (including OnePlus 12R).

## Architecture
- **UI & Overlay**: Minimal obsidian `AgentOrb` UI (`MainScreen`), grouped `SettingsScreen`, draggable `FloatingOverlayService` orb with expandable controls and instant Stop, non-touchable animated `ActionCursorView` reticle/swipe trail, and automatic `FLAG_KEEP_SCREEN_ON` during active sessions.
- **Gemini Engine**:
  - `GeminiLiveClient`: Bidirectional WebSocket (`BidiGenerateContent`) streaming 16kHz PCM16 audio in, 24kHz PCM16 audio out, event-driven JPEG screen frames, tool calls, and voice barge-in interruption.
  - `GeminiRestClient`: Dynamic model discovery (`GET /v1beta/models`), real connection test, multimodal function calling, and automatic 429/5xx backoff + fallback from Live to Standard mode.
- **Automation Engine**: `CodeZeroAccessibilityService` (semantic node hierarchy, click/double-tap/long-press/swipe/scroll, text entry, Back/Home/Recents, Android 11+ `takeScreenshot`), `ScreenProjectionHolder` (MediaProjection), `LocalOcrEngine` (bundled ML Kit Latin OCR), `ContactResolver` (optional `READ_CONTACTS` + safe `ACTION_DIAL` handoff), and 20 validated tools in `ToolExecutor` (including `copy_text`, `paste_text`, `media_control`, and `prepare_call`).
- **Voice & Offline Router**: `LiveAudioEngine` (`AudioRecord` + `AudioTrack` with AEC, NoiseSuppressor, RMS VAD silence gate), `SpeechConversationEngine` (`te-IN` / `en-IN` continuous listening, automatic language detection, barge-in interruption, auto-resume after every local/cached/autonomous action + TTS), and `OfflineCommandRouter` (zero-token instant Telugu-English routing with compound-goal escalation to Gemini).
- **Observe → Plan → Execute → Verify Loop**: Post-action screen hash verification attached to every UI-mutating action so Gemini sees whether the screen updated or remained unchanged before continuing.
- **Code_Zero V6 Efficiency**: SHA-256 screen-state hashing, changed-region detection, duplicate screenshot elimination, adaptive JPEG scaling, accessibility-first prompting, rolling Room summaries, semantic keyword retrieval, reusable action sequences, persistent task checkpoints, and live telemetry.
- **Security**: Android Keystore AES-256-GCM encryption for the user-entered Gemini API key, excluded from backups (`backup_rules.xml`, `data_extraction_rules.xml`), sensitive banking/password screen blocking, and `SafetyGate` user confirmation before payments, deletions, sends, uploads, or publishing—while keeping ordinary actions (scroll, open app, minimize, media controls, copy/paste, dialer prep) frictionless.

## Setup (OnePlus 12R / Android 14+)
1. Open **Settings** inside Code_Zero and paste your **Gemini API key** (stored encrypted in Android Keystore). Tap **Save**, then **Test Connection** and **Discover**.
2. Grant **Microphone** and **Notifications**.
3. Optionally grant **Contacts** so commands like `"Naveenకి call చెయ్"` can resolve contact names before opening the Android dialer (`ACTION_DIAL`).
4. Enable **Code_Zero Screen Agent** in Android Accessibility settings.
5. Enable **Display over other apps** for the floating orb and animated action cursor.
6. Tap **Share Screen** when prompted to authorize `MediaProjection` live screen sharing.
7. Set Battery usage to **Unrestricted** (recommended on OxygenOS / OnePlus 12R) so the floating orb stays responsive.

## Android Platform Limitations
- Protected screens (`FLAG_SECURE`), lock screens, biometrics, banking/UPI apps, and password fields are intentionally blocked by both Android and `SafetyGate`.
- Calls are always prepared via `Intent.ACTION_DIAL` (never silent `CALL_PHONE`) so the recipient is visible for confirmation.
- Bundled ML Kit OCR runs offline for Latin script; Telugu UI labels are extracted natively via the Accessibility node hierarchy.
- Offline speech recognition depends on downloaded Google Speech language packs (`te-IN` / `en-IN`) on the device.

## Verification Status
| Scope | Environment | Status |
| --- | --- | --- |
| Offline Telugu-English routing, call prep, media, copy/paste, stop, locale detection (`OfflineCommandRouterTest`, 14 tests) | Local JVM (JDK 21) | Passed |
| Safety gates (publish/upload/pay/delete confirm, ordinary actions safe), key redaction, hashing, efficiency (`SafetyAndEfficiencyTest`, 8 tests) | Local JVM (JDK 21) | Passed |
| Room memory & telemetry, FGS mic permission guard, `ContactResolver`, `COPY_TEXT` clipboard, `ActionCursorView` (`ExampleRobolectricTest`, 7 tests) | Robolectric SDK 36 (JDK 21) | Passed |
| Baseline unit test (`ExampleUnitTest`, 1 test) | Local JVM (JDK 21) | Passed |
| Live `AccessibilityService`, `MediaProjection`, `AudioRecord`, Gemini Live WebSocket, OxygenOS battery profiling, YouTube/WhatsApp end-to-end flows | Physical OnePlus 12R / Android 14–17 | Not executed in cloud container (requires physical device) |

## Build & Verified Artifact
- CI workflow (`.github/workflows/build.yml`) runs on **JDK 21** (matching Robolectric 4.16.1 + SDK 36), provisions `debug.keystore` before `assembleDebug` from optional GitHub Secret `DEBUG_KEYSTORE_BASE64` (for persistent upgrade compatibility) or falls back to `keytool` (`alias=androiddebugkey`, password `android`), removes secret-derived keystores after the run, strictly verifies the APK signature with `apksigner`, and uploads both APK and JUnit/Robolectric XML reports. Never commit private signing keys (`debug.keystore` is gitignored).
- Verified debug APK (`app/build/outputs/apk/debug/app-debug.apk`):
  - Package: `com.aistudio.codezero.kxmpzq`
  - Version: `1.0.0` (`versionCode=1`), `targetSdk=37`
  - Size: `63M`
  - SHA-256: `92dd782539782aeed189fb142c0a9780e00af5e87dbf3c65b05de8e5dd231003`
  - Signing: V2 verified (Android Debug cert SHA-256 `fc5b504a3bb9c6d2080cdaed42c09229cd0acf2110989027a05d470ae3db3899`)

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```
