<p align="center">
  <img src="store/icon-512.png" width="96" alt="SessionCap icon">
</p>

<h1 align="center">SessionCap</h1>

<p align="center">Cap app use per session, not just per day. Cooldowns that actually stick.</p>

<p align="center">
  <img src="store/screenshots/01-home.png" width="240" alt="Home screen with limited apps">
  &nbsp;
  <img src="store/screenshots/02-edit.png" width="240" alt="Editing a limit">
  &nbsp;
  <img src="store/screenshots/03-block.png" width="240" alt="Block screen during cooldown">
</p>

Daily limits are easy to blow through in one long scroll. SessionCap also limits each sitting. For every app you choose, set:

- **Daily limit:** total time per day, e.g. 2 hours.
- **Session limit:** use before the app closes, e.g. 15 minutes.
- **Cooldown:** the break needed before a fresh session, e.g. 1 hour.

When a session runs out, SessionCap sends you to the home screen. Reopen the app during its cooldown and you get a "Back at 9:45 PM" screen instead.

## Features

- **No break loophole:** a session only resets after a break as long as the cooldown. With a 15-minute session and a 1-hour cooldown, 10 minutes, then a 5-minute break, then more use gives you only 5 more minutes. Time away pauses the session clock but doesn't refill it.
- **Warning:** a silent heads-up notification 5 minutes before a session or the daily limit ends.
- **Override with friction:** "5 more minutes" unlocks after a 10-second wait.
- **Midnight reset:** daily limits reset at midnight.
- **Minimal UI:** Material 3 with dynamic colour, so it follows your wallpaper on One UI and Pixel.

## Battery use

SessionCap is designed to cost almost nothing:

- **Screen off:** zero work. No polling, no alarms, no wakeups.
- **Screen on:** every 3 seconds it reads new events from Android's usage log, or every 1 second while an app is blocked, so reopening it is caught fast.
- **Exact timing:** usage is measured from event timestamps, so the polling interval never adds or loses time.
- **Timers, not checks:** session ends and warnings are one-shot timers rather than repeated checks.

Measured on an Android 17 emulator: **0 ms CPU per minute with the screen off**, and about **10 ms per minute** with it on.

## Permissions

| Permission | Why |
|---|---|
| Usage access | See which app is in the foreground |
| Display over other apps | Show the block screen and return you to the home screen |
| Notifications | 5-minute warning and "session over" messages |
| Foreground service (special use) | Keep enforcing limits while the screen is on |
| Run at startup | Resume enforcing after a reboot |

There's no internet permission. Nothing leaves the device. See the [privacy policy](https://aakash17kc.github.io/SessionCap/privacy-policy.html).

On Samsung phones, set **App info → Battery → Unrestricted**, or One UI may put the app to sleep.

## Requirements

- Android 15 (API 35) or newer; targets Android 17 (API 37)
- Built with Kotlin, Jetpack Compose and AGP 9.5

## Build

Requires JDK 17 and an Android SDK with platform `android-37.2`.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew bundleRelease        # app/build/outputs/bundle/release/app-release.aab
```

Release builds are signed with the key described in a `keystore.properties` file at the project root (git-ignored):

```properties
storeFile=/path/to/upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

Without that file, release builds fall back to the debug key.

## Project layout

```
app/src/main/java/com/achauhan/sessioncap/
├── data/      Limits and session state, usage-event reader, permissions
├── service/   MonitorService (tracking and enforcement), boot receiver
└── ui/        Compose screens: home, app picker, limit editor, block screen
store/         Play Store icon, feature graphic, screenshots, listing copy
docs/          Privacy policy (served by GitHub Pages)
```
