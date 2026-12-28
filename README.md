# Lisette

A talking magnifier for someone with low vision. A phone sits in a stand about 15 cm above the
page. Slide the stand over a text and hold it still: the app reads the window aloud, in French,
German or English. No buttons, no internet.

Built for a Huawei P30 Pro (Android 10). Runs on Android 8 and later.

## Everyday use

1. Slide the stand over the text and let go. After about a second it beeps and reads.
2. Slide down gently, keeping two or three lines in common. The voice carries on without repeating.
3. Lift the stand away, or keep moving for 3 seconds, and the voice stops.

- The screen shows what is being said, in very large print. Touching it does nothing.
- A text read less than 30 seconds ago is not read again.
- The volume keys work as usual.

**Settings:** hold one finger still on the screen for 3 seconds.

## Download

Get the APK from the [latest release](https://github.com/JulDenereaz/lisette/releases/latest), open
it on the phone and allow the installation. Then follow [First setup](#first-setup).

## Build

Needs JDK 17+ and the Android SDK (platform 36, build-tools 36.0.0). `local.properties` holds the
SDK path (`sdk.dir=...`) and is specific to each machine.

```sh
export JAVA_HOME=~/.jdks/temurin-17
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
```

For a signed release, put `lisette.p12` and `password.txt` in `~/.config/lisette-signing` and run
`./gradlew assembleRelease`. A debug build and a release cannot replace each other: uninstall first.

## Install from a computer

1. Settings > About phone: tap *Build number* 7 times.
2. Settings > System & updates > Developer options: enable *USB debugging*.
3. Plug in the phone, choose *Transfer files*, accept the debugging prompt.
4. `adb install -r app-debug.apk`

WSL does not see USB devices by default. Use the Windows build of
[platform-tools](https://developer.android.com/tools/releases/platform-tools) from PowerShell, or
copy the APK to the phone and open it there. Updating with `-r` keeps the settings.

## First setup

### Voices

The phone needs *offline* French (France) and German (Germany) voices. If one is missing, the app
says so, and *Installer les voix* in the settings opens Google's download screen. An English voice (any
country) is optional: only the settings mention it when it is missing, and English text is then
read with the French voice.

This needs Wi-Fi once, with **airplane mode off**: otherwise the download cancels silently, even on
Wi-Fi. Airplane mode can be turned back on afterwards. The phone's own language does not matter.

### Window calibration

Put the phone in the stand. Settings > *Régler la fenêtre*: drag the yellow corners onto the edges
of the window, then *Enregistrer*. Only that area is read. Redo it if the phone moves in the stand.
The default suits an 18 x 6 cm window seen from 15 cm.

### Screen pinning

Settings > *Épingler l'application*, then confirm. She can no longer leave the app by accident. To
leave, use *Désépingler l'application* in the settings. Pinning ends when the phone restarts.

### L-shaped marker (optional)

A loose, flat L in matte green, blue, bright pink or red picks the text to read. Lay it with its vertical arm
left of the text and its horizontal arm underlining the last line. Lisette reads what is inside: the
height of the vertical arm decides how much. Without the L in view, the whole window is read.

Choose its colour under *Repère en L*. Red is the least reliable: it is common in print and
close to skin, so fingers on the L can hide it. Hold the L by the right end of its horizontal arm. Moving the L back to a text reads it again at once, without the 30-second wait.

The technical view shows live whether the L is seen, and draws it in cyan over the camera picture.

### App language

The screens and spoken messages exist in French, German and English: see the top of the settings. At
first the app follows the phone, or uses English. This README uses the French names. The language of
the text being read is detected separately.

### Other settings

| Setting | Meaning |
|---|---|
| Vitesse de la voix | Speech rate; 100 % is the voice's normal speed |
| Langue de lecture par défaut | Used until a longer text shows which language it is |
| Immobilité avant lecture | How long the stand must rest before reading |
| Sensibilité au mouvement | Lower it if nudges count as movement, raise it if slides go unnoticed |
| La voix continue en glissant | How long the voice survives a slide |
| Allumer la lampe… | Lights the phone's lamp during the photo when the page has less than about 40 lux |
| Vue technique | Live state, motion scores, photographed area, recognised text, timings |

In the technical view, *écart* is the difference from the resting position. It counts as movement
above 45 (55 to 35 for sensitivity 1 to 5).

## Tests

`./gradlew testDebugUnitTest` runs the pure Kotlin tests. On a device:

```sh
./gradlew assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w app.lisette.test/androidx.test.runner.AndroidJUnitRunner
```

## Code

| Package | Role | Pure Kotlin |
|---|---|---|
| `camera` | Preview, motion frames, focused photo, crop | |
| `motion` | Compares small grey frames | yes |
| `ocr` | ML Kit text recognition | |
| `text` | Row order, joining, sentences, overlap, pronunciation | yes |
| `language` | French, German or English per paragraph | decision only |
| `speech` | Offline voices, sentence queue | |
| `reader` | State machine (pure), and `AutoReader`, which connects everything | in part |
| `marker` | Finds the L and the lines inside it | yes |
| `window` | Window geometry | yes |
| `settings` | Saved settings | |
| `ui` | The reader's screen, settings, technical view | |

## Privacy

- No INTERNET permission. ML Kit's usage-statistics uploader is removed from the manifest.
- Photos and text stay in memory; nothing is saved or logged.
- Screenshots of the reading screen are blocked, which also keeps letters out of the pictures
  Android saves for the recent-apps list. They are possible in the settings and technical view.

## Limits

- OCR can misread. **Do not rely on it for medicine doses or payment amounts.**
- Handwriting is not supported.
- Text touching the edge of the window counts as cut off and is not read: slide a little.

## Licence

[MIT](LICENSE). The app also bundles Google's ML Kit, which has
[its own terms](https://developers.google.com/ml-kit/terms).
