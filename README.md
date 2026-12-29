# Lisette

**A talking magnifier for people with low vision.** An Android phone sits in a stand about 15 cm above
the page. Slide it over a text, hold it still, and it reads aloud in French, German or English.

- **Hands-free:** it notices by itself when to read, continue or stop.
- **Offline:** no internet permission, no account. Nothing is saved.
- **Easy to see:** what is being said appears in very large print.

| Reading | After one tap |
|---|---|
| ![A sentence in very large yellow letters on black](docs/reading.png) | ![Two huge buttons, Pause and Répéter](docs/buttons.png) |

Built for a Huawei P30 Pro (Android 10). Runs on Android 8 and later.

> [!WARNING]
> Text recognition can make mistakes. Do not rely on it for medicine doses or payment amounts.

## Contents

[Everyday use](#everyday-use) · [Installation](#installation) · [First setup](#first-setup) ·
[Settings](#settings) · [Limits](#limits) · [Privacy](#privacy) · [Development](#development)

## Everyday use

1. **Read:** slide the stand over the text and let go. After about a second it beeps and reads.
2. **Continue:** slide down gently, keeping two or three lines in common. The voice carries on without
   repeating.
3. **Stop:** lift the stand away, or keep moving for 3 seconds.

**Pause and Repeat.** Tap the screen once to show two huge buttons. They go away after 5 seconds, but
stay while paused.

- *Pause* becomes *Resume*, which starts again at the interrupted sentence. Moving to another text also
  ends the pause.
- *Repeat* reads what is under the phone once more.

**Good to know**

- Text being read is yellow; the app's own messages are white.
- A text read less than 30 seconds ago is not read again, unless you press *Repeat*.
- The volume keys work as usual.

## Installation

1. On the phone, download the APK from the
   [latest release](https://github.com/JulDenereaz/lisette/releases/latest).
2. Open it and allow the installation.
3. Follow the [first setup](#first-setup).

## First setup

To open the settings, **hold one finger still on the screen for 3 seconds**, until the bar at the bottom
is full. The app's language (French, German or English) is the first setting.

### 1. Install the voices

The phone needs *offline* French (France) and German (Germany) voices. If one is missing, the app says
so: tap *Install voices* in the settings. An English voice is optional; without it, English text is read
with the French voice.

This needs Wi-Fi once, with **airplane mode off**. Otherwise the download cancels silently, even on
Wi-Fi.

### 2. Adjust the window

Put the phone in the stand. Tap *Adjust the window*, drag the yellow corners onto the edges of the
stand's window, then *Save*. Only that area is read. Do it again if the phone moves in the stand.

The default suits an 18 × 6 cm window seen from 15 cm.

### 3. Pin the app (optional)

*Pin the app* prevents leaving it by accident. To leave, use *Unpin the app* in the settings. Pinning
ends when the phone restarts.

### 4. Open Lisette when the phone is turned on (optional)

For a phone used only for reading: turn it on, and Lisette is there. Nothing on the phone is erased.

1. In the settings, tick *Open Lisette when the phone is turned on*, then choose Lisette as the home
   screen. The Home button now leads to it too.
2. In the phone's own settings, remove the screen lock (PIN, fingerprint).
3. Take out the SIM card or turn off its PIN, or the phone asks for it at every start.

Without a screen lock, anyone holding the phone can open what is on it: first sign out of personal
accounts and remove private photos. Notifications and other apps can still be reached; pinning prevents
that until the next restart.

To get the usual home screen back, untick the setting.

### 5. Use an L-shaped marker (optional)

A loose, flat L picks the text to read. Lay its vertical arm left of the text and its horizontal arm
under the last line: Lisette reads what is inside. Without the L in view, it reads the whole window.

- **Colour:** matte green, blue, bright pink or red, chosen in the settings. Red is the least reliable:
  it is common in print and close to skin.
- **Check:** in the settings, the L is drawn in cyan over the camera picture as soon as it is seen.
- **Handling:** hold it by the right end of its horizontal arm. Moving it back to a text reads that text
  again at once.

## Settings

| Setting | Meaning |
|---|---|
| Voice speed | 100 % is the voice's normal speed |
| Default reading language | Used until a longer text shows which language it is |
| Light the lamp… | Lights the phone's lamp for the photo when the page has less than about 40 lux |
| Touching the screen shows… | Turn off if the Pause and Repeat buttons get in the way |
| Stillness before reading | How long the stand must rest before reading |
| Voice continues while sliding | How long the voice survives a slide |
| Movement sensitivity | Lower it if nudges count as movement, raise it if slides go unnoticed |
| Open Lisette when the phone is turned on | Makes Lisette the home screen, see [first setup](#4-open-lisette-when-the-phone-is-turned-on-optional) |
| Technical view | Live state, movement scores, photographed area, recognised text, timings |

In the technical view, *drift* is the difference from the resting position. It counts as movement above
45 (55 to 35 for sensitivity 1 to 5).

## Limits

- Handwriting is not supported.
- Text touching the edge of the window counts as cut off and is not read: slide a little.

## Privacy

- The app has no INTERNET permission. ML Kit's usage-statistics uploader is removed from the manifest.
- Photos and text stay in memory; nothing is saved or logged.
- Screenshots of the reading screen are blocked, which also keeps letters out of the pictures Android
  saves for the recent-apps list. They are possible in the settings and technical view.

## Development

### Build

Needs JDK 17+ and the Android SDK (platform 36, build-tools 36.0.0). `local.properties` holds the SDK
path (`sdk.dir=...`) and is specific to each machine.

```sh
export JAVA_HOME=~/.jdks/temurin-17
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
```

For a signed release, put `lisette.p12` and `password.txt` in `~/.config/lisette-signing` and run
`./gradlew assembleRelease`.

### Install from a computer

1. On the phone, Settings > About phone: tap *Build number* 7 times.
2. Settings > System & updates > Developer options: enable *USB debugging*.
3. Plug in the phone, choose *Transfer files*, accept the debugging prompt.
4. `adb install -r app-debug.apk`

Updating with `-r` keeps the settings. A debug build and a release cannot replace each other: uninstall
first, which erases the settings.

WSL does not see USB devices by default. Use the Windows build of
[platform-tools](https://developer.android.com/tools/releases/platform-tools), or copy the APK to the
phone and open it there.

### Test

```sh
./gradlew testDebugUnitTest    # pure Kotlin, no device needed

# On a device
./gradlew assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w app.lisette.test/androidx.test.runner.AndroidJUnitRunner
```

### Code

| Package | Role | Pure Kotlin |
|---|---|---|
| `camera` | Preview, motion frames, focused photo, crop | |
| `motion` | Compares small grey frames | yes |
| `ocr` | ML Kit text recognition | |
| `text` | Row order, joining, sentences, overlap, pronunciation | yes |
| `language` | French, German or English per paragraph | decision only |
| `speech` | Offline voices, sentence queue, pause | |
| `reader` | State machine (pure), and `AutoReader`, which connects everything | in part |
| `marker` | Finds the L and the lines inside it | yes |
| `window` | Window geometry | yes |
| `settings` | Saved settings | |
| `ui` | The reader's screen and buttons, settings, technical view | |

## Licence

[MIT](LICENSE). The app also bundles Google's ML Kit, which has
[its own terms](https://developers.google.com/ml-kit/terms).
