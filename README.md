# YN Battery Alerting

An Android app that speaks a warning when the battery is low and repeats it until you connect the charger.

## Features

- Five configurable thresholds (defaults 30, 20, 15, 10 and 5%)
- Spoken alerts with the battery percentage, repeated every 5 minutes (adjustable, 1–60), and every 1 minute at the emergency level of 5% and below (adjustable, 1–10)
- One alert at a time: only the most severe level is announced
- Editable wording for each of the five voice messages (`{percent}` is replaced by the battery level)
- Alerts stop as soon as charging starts
- Restarts after a phone reboot or app update
- Battery status, health, temperature, voltage and (Android 14+) charge cycles
- Voice speed, pitch, volume, silent-mode playback, chime, vibration and a test button

Requires Android 8.0 or later.

## Install

1. On the phone, open this repository's **Releases** page and download `YN-Battery-Alerting.apk`.
2. Open the file. If asked, allow your browser to install unknown apps.
3. Open the app and allow notifications.
4. Tap every button under **Finish setup**.
5. Tap **Test voice alert**.

Debug APKs from each build are also attached to the run under **Actions → Android CI → Artifacts**.

## Phone settings

- **Battery optimisation:** allow the app to run unrestricted. Without this, Android can delay repeat alerts to about every 9 minutes or longer while the phone sleeps.
- **Samsung:** App info → Battery → Unrestricted, then Settings → Battery → Background usage limits → Never sleeping apps → add the app.
- **Volume:** by default alerts use the *alarm* volume. Do Not Disturb settings that block alarms also block them.
- **Voice:** if you hear only a tone, install or enable a text-to-speech engine (Voice engine settings in the app).
- **Sleeping phone:** if the battery crosses a threshold while the phone is asleep, the first alert can arrive up to about 15 minutes later.
- **Force stop** cancels all monitoring until you open the app again.
- During phone calls the app vibrates and shows a notification instead of speaking.

## Build

Open the folder in Android Studio (JDK 17 or later), or run:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`.

## Automated tests

Every push runs unit tests and lint, then `ci/smoke-test.sh` on Android 11 and Android 16 emulators: alert at low battery, escalation, repeat, stop on charging and restart after reboot. Emulators do not reproduce Samsung power management or audible speech, so check those on a real phone.

## Releases

A push to `main` publishes a release for the current `versionName` if none exists. To publish a new version, raise `versionCode` and `versionName` in `app/build.gradle.kts`. Pushing a `v*` tag also publishes a release.

## Signing

`app/debug.keystore` is a public debug key, committed so that new builds install over old ones. Install APKs only from this repository. Before publishing on an app store, sign with your own private key.

`USE_EXACT_ALARM`, the battery-optimisation request and the special-use foreground service are all restricted by Google Play policy and would need justification there.

## Project layout

```
app/src/main/java/com/yn/batteryalerting/
  domain/   alert rules (pure Kotlin, unit tested)
  data/     settings storage and battery reading
  service/  foreground service, alarms, receivers, speech, notifications
  ui/       Compose Material 3 screen and view model
```
