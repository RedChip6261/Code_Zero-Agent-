# Glide for Android

Glide Plus is a separate CodeZero assistant for Android 14 and newer. The app runs on your phone. Gemini Live requests connect directly to Google. There is no ChatGPT login, private Skydive backend or separate server to deploy.

## First use

1. Install the signed APK and open **Glide**. It has its own app ID, so it can coexist with CodeZero.
2. In **Quick command**, enter **Open YouTube** and tap **Go**. This works without Accessibility or a Gemini key. Glide tries the installed app first and falls back to a web link. A launch request alone does not prove the target opened.
3. Tap **Connect Gemini → Get key** to use [Google AI Studio](https://aistudio.google.com/apikey). Paste your personal Gemini API key in Glide. Use an unbilled project if you want free-tier limits. Tap **Test key** and wait for confirmation, then **Save**. A Gemini app subscription alone does not supply the API key.
4. Tap **Set up controls**. Read the Android disclosure and choose **Glide controls** under installed or downloaded Accessibility apps. Return to Glide. If Android restricts this setting, review the app and follow the device’s own prompts only if you trust it. Accessibility is powerful. You can turn it off in Android Settings after use.
5. Turn on **Use microphone** for voice. Enable **Share app screen** only if you want Gemini to see the active app. Start the session and review the disclosure. Allow microphone and notification access as appropriate. Move to the app you want to use.
6. Drag the top label to move the floating bar. Tap **Type** to mute the microphone and type. Tap **Mic** to speak again. **−** minimizes the bar, **Clear** removes a hint and **Pause** ends the current connection. **Resume** makes a fresh connection, so repeat your instruction. **Stop** ends the session. Locking the phone ends it; no artificial ten-minute cap.

## Try these commands

| Command | Expected behavior |
| --- | --- |
| YouTube ఓపెన్ చేయి | Request the YouTube app or a browser link |
| YouTube lo Telugu news search chey | Search YouTube for Telugu news |
| Scroll down | Move to later content |
| Circle Search | Mark a unique visible Search label |
| Tap Search | Review a tap, unless hands-free navigation permits that label |
| Type Good morning | Replace the focused editable field after review |
| Light captions | Change the reply panel for this session |
| ఇక్కడ సెట్టింగ్స్ ఎక్కడ ఉన్నాయో చూపించు | With Gemini and sharing, ask for a visual hint |
| ఆపు | End the session once recognized |

**Guide only** lets the assistant explain, point, circle and draw without operating apps. The separate Quick command box can still launch an app you request. **Hands-free navigation** permits unique ordinary semantic taps, focused edits, and session-scoped copy/paste without a prompt. Unknown coordinate-only taps, long presses and drags still require review. The app checks the visible window before acting. For sensitive final steps such as sending, paying or deleting, take over yourself. Always watch the result.

**Local mode** is available with no API key. It supports a limited command vocabulary, installed app labels and Android on-device speech if the selected model is installed. If voice is unavailable, use Type or Go. Gemini handles broader mixed-language requests. Android speech support varies by device and downloaded language.

## Data and limits

- The app stores your key encrypted using Android Keystore. The Settings window blocks screenshots. The key test sends a model setup request only. Keep keys out of chat, logs, screenshots and source code. Revoke exposed keys in AI Studio.
- During Gemini sessions requests, system instructions and preferences go to Google. Unmuted voice uses microphone audio. With sharing enabled, Glide sends JPEG images of the eligible active app about once per second and may include visible labels in action results. Free-tier data may be used by Google to improve its products. Your project limits and pricing apply. See [Gemini pricing](https://ai.google.dev/gemini-api/docs/pricing) and [terms](https://ai.google.dev/gemini-api/terms).
- Glide does not save screen images or a transcript to files. Content can still be visible on the phone or processed by the provider. Private detection is best effort. Do not share banking, passwords, medical information or confidential work. Stop before switching to private content.
- The Android service stays enabled after a session until you turn it off. Screen inspection and action execution are session-scoped. Pausing cancels pending work. A gesture already sent to Android may finish. Pause and Stop cannot undo completed operations.
- **Hidden** means there is no current shared frame. This can happen on protected screens, in Glide itself or when Android cannot read the active app. Some apps use custom canvases, block capture, restrict accessibility or have duplicate labels. Move the bar if it covers the target. Use Type to correct speech errors.
- If **Test key** fails, check the key, network, Live model availability and project quota. The default model is `gemini-live-1`. The field accepts a compatible Gemini Live model ID. The app uses the [BidiGenerateContent WebSocket protocol](https://ai.google.dev/gemini-api/docs/live-api/get-started-websocket).
- For personal use. This is an independent Android implementation. It does not reproduce Skydive’s proprietary models, desktop shortcuts, exact interface, service limits or latency.

## Build and test

Use Linux, JDK 21, Bash, zip, OpenSSL, Android SDK Platform 36 and Build Tools 36.0.0. Set `ANDROID_HOME` to the SDK directory. The jars for the app and host tests are included. No API key or signing key is in this archive.

```bash
sha256sum -c third_party/jars.sha256
bash test.sh
bash build.sh
python3 tests/socket_test.py
```

The optional loopback test uses Python 3 with the websockets package (tested on 16.0). It uses stub Android thread dispatch in a temporary host copy and sends synthetic data only. It does not test Google's service, the microphone or screen rendering.

The APK is written to `build/Glide.apk`. On first build the script creates a local personal signing key and password in `~/.glide` unless you provide `GLIDE_SIGNING_STORE` and `GLIDE_STORE_PASS`. Back up your signing credentials privately to sign future updates. A build you sign yourself cannot replace a build signed with a different key in place. Removing an installation also removes its saved settings.

For device QA use a fresh disposable Android 14+ emulator with no personal accounts. Build the separate instrumented fixture with `bash tests/device/build.sh` after building the app. Install both APKs, open Glide and enable Glide controls through Accessibility. Run `adb shell am instrument -w app.codezero.glideqa/app.codezero.glide.Probe`. This uses a local synthetic note. The test APK and probe are excluded from the deliverable APK.

See **QA.md** for the checks performed on this build.

## Optional framework tests

After the main build, run `bash tests/framework/run.sh` to execute the eight Robolectric tests against Android 14. This optional step uses curl and unzip and downloads about 520 MB of pinned test dependencies. It verifies the checksums in `tests/framework/dependencies.lock`. These files stay under `build/framework` and are excluded from the APK. The framework tests simulate Android services, package availability and screen nodes. They do not control a physical phone.
