<p align="center">
  <img src="docs/focus-lock.png" width="80" height="80" alt="Focus Lock">
</p>

<h1 align="center">Focus Lock</h1>

<p align="center">
  Keep the apps you need during work. Put the whole phone away at bedtime.
</p>

<p align="center">
  <a href="https://github.com/jichoi33/Focus-Lock/releases/latest"><strong>Download the Android APK</strong></a>
  · <a href="#quick-start">Quick start</a>
  · <a href="https://github.com/jichoi33/Focus-Lock/issues">Report an issue</a>
</p>

<p align="center">Android 8.0+ · No account · Works offline · MIT license</p>

<p align="center">
  <img src="docs/soft-lock.png" width="32%" alt="Soft Lock timer over a lake with an Allowlist">
  &nbsp;
  <img src="docs/hard-lock.png" width="32%" alt="Hard Lock timer over snowy peaks with a shortcut to schedules">
</p>

## Choose your level of focus

| | Soft Lock | Hard Lock |
|---|---|---|
| Best for | Work, study and fewer distractions | Sleep and phone-free time |
| How it works | Block specific apps and websites, or allow only the apps you choose and essential system tools. | Android locks the screen again if you unlock your phone during a session. |
| Controls | Tighten rules, add time or take a limited emergency break. | Start a timer or schedule one-time, repeating and overnight locks. |

- **Plan around real commitments.** See when your phone will unlock, even when schedules overlap or run back to back.
- **Make room for essentials.** Filter user and system apps, search by name or package, and choose whether Android Settings stays available.
- **Track time that counts.** Compare your last seven days with lifetime totals. Tests and emergency breaks are excluded.
- **Follow the daylight.** The lake and mountains change with your local time. Motion follows Android’s animation settings.

## Quick start

1. Download `Focus-Lock-<version>.apk` from the [latest release](https://github.com/jichoi33/Focus-Lock/releases/latest) and open it on your phone.
2. Choose a mode. For **Soft Lock**, set your Blocklist or Allowlist and enable the Focus Lock accessibility service. For **Hard Lock**, set a PIN, pattern or password and grant device admin access. Schedules also need **Alarms & reminders**.
3. Try **Settings → 1-minute test** before a long session. Tap **Edit time** to set the duration, then review the end time before starting.

**Grayscale** is optional. On Galaxy, Soft Lock includes routine keywords in the timer and completion notifications. No Do Not Disturb access is needed. On other Android 15+ phones, **Settings → Soft Lock grayscale** requests a system display effect with Do Not Disturb access. Support varies.

<details>
<summary>Set up grayscale on Galaxy</summary>

Open **Settings → Samsung Modes** in Focus Lock. In Samsung **Modes and Routines → Modes**, create a custom mode with **Grayscale** enabled. Then create two routines. For each, choose **Notification received**, select **Focus Lock**, and filter by the exact keyword below.

| Notification text | Action |
|---|---|
| `Soft Lock started` | Turn the custom mode on |
| `Soft Lock ended` | Turn the custom mode off |

Use the mode action because Samsung may disable Grayscale directly for notification triggers. Keep **Soft Lock**, **Session completion** and **Grayscale routines** notifications enabled. Tests and disabled timer or completion channels may need a separate silent alert. Try a 1-minute test and check both transitions. If upgrading from v1.10.72 or earlier, replace the two notification keywords in your existing routines.

</details>

**During Soft Lock**, you can enable existing Hard Lock schedules. You cannot disable, change, delete or create schedules until Soft Lock ends, even during a break.

**To update**, open **Settings → Check for updates** to see the installed version and release notes. You can also install the latest signed APK over your existing app.

<details>
<summary>Tips and limitations</summary>

- **Timers** use five-minute steps. Scroll past 23 hours for whole days, up to seven. Each day adds 24 hours.
- **Breaks** keep the timer running. Choose **Settings → Emergency breaks → Blocked during breaks**. During Soft Lock, you can add apps but cannot remove them. Additions apply immediately, including during a break. Your usual rules resume afterward. Breaks refill at midnight.
- **Website rules** cover a domain and its subdomains in supported browsers. A page link such as `youtube.com/shorts` blocks the whole domain.
- **Accessibility** may require **App info → Allow restricted settings** on sideloaded installations. If you see **Blocking paused**, reconnect the service. Check your Android Settings rule before starting a session.
- **Hard Lock** also applies during calls. Android handles emergency calls from the lock screen. Device restrictions, revoked permissions or force-stopping the app can interrupt enforcement.

</details>

## Privacy

Your app list, rules and focus history stay on your device. Focus Lock uses `QUERY_ALL_PACKAGES` to list installed apps. It reads visible browser addresses to apply website rules without saving or sending those addresses. Only update checks and downloads contact GitHub. The sky uses your time zone and requires no location permission.

<details>
<summary>Verify the official release signing certificate</summary>

Run `apksigner verify --print-certs Focus-Lock.apk` with the downloaded filename. The official certificate’s SHA-256 fingerprint is

```text
8827cf9ab561a7534f8ecc056cc61920e37cc94bd8386a21e36bd4ec6ce6a8e9
```

</details>

<details>
<summary>Build and test</summary>

Use JDK 17 or 21 and Android SDK 35. On Windows, use `gradlew.bat`.

```bash
./gradlew :app:assembleDebug
./gradlew :app:testReleaseUnitTest
bash tests/run.sh
./gradlew :app:assembleRelease
```

The unsigned release APK is in `app/build/outputs/apk/release/`. The application ID is `com.focuslock.app.preview18`.

For a UI smoke test, install the app on a fresh, unlocked emulator and run `python3 tests/android_smoke.py emulator-5554 --editors` with your emulator serial.

The bundled [time zone coordinates](app/src/main/res/raw/sky_zones.txt) come from the public-domain [IANA time zone database](https://www.iana.org/time-zones) (2026b).

</details>

[MIT License](LICENSE)
