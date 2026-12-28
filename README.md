# Code_Zero

Native Android hands-free voice and screen automation agent powered by Google Gemini (REST `v1beta` + Live API WebSocket), built with Kotlin and Jetpack Compose for Android 14–17 (including OnePlus 12R).

## Architecture
- **UI & Overlay**: Minimal obsidian `AgentOrb` UI (`MainScreen`), grouped `SettingsScreen`, and draggable `FloatingOverlayService` orb with expandable controls and instant Stop.
- **Gemini Engine**:
  - `GeminiLiveClient`: Bidirectional WebSocket (`BidiGenerateContent`) streaming 16kHz PCM16 audio in, 24kHz PCM16 audio out, event-driven JPEG screen frames, tool calls, and voice barge-in interruption.
  - `GeminiRestClient`: Dynamic model discovery (`GET /v1beta/models`), real connection test, multimodal function calling, and automatic 429/5xx backoff + fallback from Live to Standard mode.
- **Automation Engine**: `CodeZeroAccessibilityService` (semantic node hierarchy, click/double-tap/long-press/swipe/scroll, text entry, Back/Home/Recents, Android 11+ `takeScreenshot`), `ScreenProjectionHolder` (MediaProjection), `LocalOcrEngine` (bundled ML Kit Latin OCR), and 16 validated tools in `ToolExecutor`.
- **Voice & Offline Router**: `LiveAudioEngine` (`AudioRecord` + `AudioTrack` with AEC, NoiseSuppressor, RMS VAD silence gate), `SpeechConversationEngine` (`te-IN` / `en-IN` continuous listening + TTS), and `OfflineCommandRouter` (zero-token instant Telugu-English routing).
- **Code_Zero V6 Efficiency**: SHA-256 screen-state hashing, changed-region detection, duplicate screenshot elimination, adaptive JPEG scaling, accessibility-first prompting, rolling Room summaries, semantic keyword retrieval, reusable action sequences, persistent task checkpoints, and live telemetry.
- **Security**: Android Keystore AES-256-GCM encryption for the user-entered Gemini API key, excluded from backups (`backup_rules.xml`, `data_extraction_rules.xml`), sensitive banking/password screen blocking, and `SafetyGate` user confirmation before payments, deletions, or message sends.

## Setup (OnePlus 12R / Android 14+)
1. Open **Settings** inside Code_Zero and paste your **Gemini API key** (stored encrypted in Android Keystore). Tap **Save**, then **Test Connection** and **Discover**.
2. Grant **Microphone** and **Notifications**.
3. Enable **Code_Zero Screen Agent** in Android Accessibility settings.
4. Enable **Display over other apps** for the floating orb.
5. Tap **Share Screen** when prompted to authorize `MediaProjection` live screen sharing.
6. Set Battery usage to **Unrestricted** (recommended on OxygenOS / OnePlus 12R) so the floating orb stays responsive.

## Android Platform Limitations
- Protected screens (`FLAG_SECURE`), lock screens, biometrics, banking/UPI apps, and password fields are intentionally blocked by both Android and `SafetyGate`.
- Bundled ML Kit OCR runs offline for Latin script; Telugu UI labels are extracted natively via the Accessibility node hierarchy.
- Offline speech recognition depends on downloaded Google Speech language packs (`te-IN` / `en-IN`) on the device.
- Hardware/device tests (live `AccessibilityService`, `MediaProjection`, `AudioRecord`, OnePlus 12R battery profiling) must be verified on physical Android hardware; automated CI tests run on the local JVM with Robolectric.

## Build & Test
```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```
