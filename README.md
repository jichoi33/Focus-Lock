<p align="center">
  <img src="docs/focus-lock.png" width="96" height="96" alt="Focus Lock app icon">
</p>

<h1 align="center">Focus Lock</h1>

<p align="center">Set your Android phone aside for a while, or choose which apps can interrupt you.</p>

<p align="center">
  <a href="https://github.com/jichoi33/Focus-Lock/releases/latest"><strong>Download for Android</strong></a>
  &nbsp; | &nbsp; <a href="#install-and-get-started">Quick start</a>
  &nbsp; | &nbsp; <a href="#build-from-source">Build from source</a>
  &nbsp; | &nbsp; <a href="https://github.com/jichoi33/Focus-Lock/issues">Report a bug</a>
</p>

**Android 8.0+**. English interface with light and dark themes. Settings and focus history stay on your device.

## Choose a lock

| Mode | What it does | What Android needs |
| --- | --- | --- |
| **Hard Lock** | Returns the phone to the Android lock screen if you unlock it during a session. Start a timer or set a one-time or repeating schedule. | A PIN, pattern, or password and device admin access. Scheduled locks need permission for alarms and reminders. |
| **Soft Lock** | Block selected apps and websites with **Blocklist**, or keep access to just the apps you choose and essential system features with **Allowlist**. | The **Focus Lock Soft Lock** accessibility service. |

## Install and get started

1. Open the [latest release](https://github.com/jichoi33/Focus-Lock/releases/latest), expand **Assets**, and download `Focus-Lock-<version>.apk`.
2. Open the APK on your Android device. If prompted, allow the browser or file manager opening it to **Install unknown apps**.
3. Open Focus Lock, choose a mode, and follow the permission prompts. If Android blocks the Soft Lock service for a sideloaded app, open Focus Lock's Android **App info** screen and choose **Allow restricted settings** from the menu.
4. Choose **Settings → 1-minute test** from the mode you want to try. For Hard Lock, wake the screen and expand the lock screen notification to find **End test**. For Soft Lock, **End test** is available in the app or on the block screen.

Tap the displayed duration, then scroll **Hours** and **Minutes** to set a duration. Scroll past **24 hr** to choose **2–7 days** in one-day steps. Each day is 24 hours. Hard Lock defaults to one hour and Soft Lock to one day. With at least 24 hours left, the in-app timer shows days alongside hours, minutes and seconds.

To update without opening a browser, choose **Settings → Check for updates**, then **Download** and **Install**. Android may ask you to allow installations from Focus Lock. You can also open the latest signed APK over your existing release. Android uses the app ID and signing certificate to decide whether it can install the update in place. Enable lock screen notifications if you want to see the Hard Lock countdown.

### Updating during a lock

Install the newer signed APK over the existing app to keep an active session and its original deadline. Android replaces the running process during installation. Hard Lock requests enforcement again after replacement, and Soft Lock resumes its saved rules when Android reconnects its accessibility service. If Android delays recovery, open Focus Lock from its notification. A Hard Lock can prevent interacting with the installer until the end of the session.

On a managed device or work profile, Focus Lock can block its own uninstall during a session through Android’s device-owner, profile-owner or delegated **block-uninstall** policy. This policy permits in-place updates. Focus Lock clears the restriction it applied when the sessions end and Android processes the end event. A personal installation with ordinary device-admin or accessibility access cannot guarantee uninstall prevention. A device administrator can also enforce uninstall protection independently through its management console.

## How repeating Hard Locks work

Open **Schedules** and tap **+** to add a repeating lock. To schedule a single lock, choose **Schedule** on the Hard Lock home screen.

1. Choose **Every day**, **Weekdays**, **Weekends**, or **Custom**. For a custom schedule, select the days on which the lock **starts**.
2. Set the start and end times. Times follow your device’s 12-hour or 24-hour setting.
3. Tap **Save**. If the schedule locks your phone immediately, confirm with **Lock now** or select **Cancel** to keep editing.

**Overnight example.** A Monday–Friday schedule from **22:00 to 07:00** includes Friday night through Saturday morning. Matching start and end times create a full-day window. Overlapping or back-to-back locks continue until the first gap. The completion screen counts that protected time once, including any overlap. Focus Lock checks the full week when you save or enable a repeating schedule. If the combined schedules leave no unlock time, it lists the conflicting times so you can adjust them.

## During a session

### Scheduled locks

Soft Lock makes Hard Lock schedules read-only, including during emergency breaks. The Soft Lock start prompt warns you about the first scheduled Hard Lock during the session.

Schedules show the time range and start days for each repeating lock. Tap an inactive schedule to edit it, or use its switch to turn it on or off. Focus Lock schedules a reminder five minutes before a scheduled lock. Android power-saving settings can delay it.

### Emergency breaks

Emergency breaks let you pause Soft Lock temporarily while its countdown continues. Configure the duration and number of breaks in Focus Lock settings before starting. Your break allowance refills at midnight in your device’s time zone. Soft Lock sessions on the same day share the allowance. Unused breaks do not carry over. Tap **Emergency break** in the expanded notification to start immediately, or open the app and confirm **Take break**. Blocking resumes automatically at the end of the break. Choose **Resume** in the app or expanded notification to end a break early. This keeps the original session deadline and uses one break.

### Soft Lock rules

Allowed apps lists apps with launcher icons. Soft Lock automatically allows essential system functions, including recognized system Settings search and suggestion providers in Allowlist mode. Allowlist also recognizes dedicated system handlers for connectivity, accessibility, sound, display, security and keyboard settings, preinstalled Samsung Device Care (including RAM Plus), Samsung Capture, clipboard and biometric system tools, and dedicated Android sharing, ringtone, file, folder and photo pickers. Apps opened from these tools follow the normal app rules. Selecting Gemini in Allowlist allows its recognized Google-hosted screens, in-app menus, and supported screens opened from within Gemini. Opening the Google app separately follows the Google app rule.

- **Apply** saves app and website selections immediately, even before you start a session.
- During a session, **Tighten rules** lists the new restrictions for confirmation. **Add time** previews the new end time as you scroll.
- Soft Lock returns to Home after blocking an app or website in a regular session. It retries once if the same blocked window stays in front.
- If the accessibility service disconnects, the app shows **Blocking paused** and tries to notify you to reconnect. The countdown continues. Emergency breaks are unavailable while disconnected.

### Check an unexpected block

Choose **Soft Lock → Settings → 1-minute test**, turn on **Test diagnostics**, then reproduce the unexpected block. Choose **End test** or wait for the minute to finish. Open **Settings → Test report** to see which windows Focus Lock allowed or blocked. Diagnostics are off by default.

### Completion and statistics

Statistics show how much time Focus Lock protected. Open Focus Lock after a regular session to see the celebration, or tap the completion notification. For Hard Lock, enable **Settings → Celebration on unlock** to open it when you unlock within 12 hours of the session ending. On Android 10 and later, allow Focus Lock to display over other apps when prompted. If Android prevents the automatic launch, the notification and app still offer the celebration. Choose **Last 7 days** to see the date range or **All time** for lifetime totals. Both periods show daily protected time, sessions started, and average protected time per calendar day. One-minute tests are excluded from statistics.

<details>
<summary>How Android permissions affect a lock</summary>

Hard Lock reapplies the system lock screen during calls. Android handles incoming and emergency calls on that screen. Android Settings is available whenever the device is unlocked.

Soft Lock reads the visible address bar in supported browsers to apply website rules. Strict mode can cover a browser if its address stays unreadable. Samsung Internet is an exception. Focus Lock checks its websites only when the address is visible and does not block it just because the address bar is hidden. Web views embedded in an allowed app follow that app’s rule. To open links in supported browser-provided tabs, turn on **Allowlist → More options → Allow in-app browser tabs** before starting. This is off by default. Opening the full browser still requires adding it to the allowlist.

If Android stops a scheduled Hard Lock from starting in the background, tap the failure notification to activate it while the scheduled window is open. The app attempts to resume active locks after reboot. Force-stopping the app, revoking permissions, changing the device clock, or manufacturer background restrictions can affect enforcement.

</details>

## Privacy

Focus Lock stores your settings, selected apps and websites, and focus statistics on your device. It reads visible browser addresses to enforce your rules and does not store or transmit the addresses you visit. Optional test diagnostics keep up to 50 recent decisions in memory, including elapsed seconds, app IDs, window numbers and the rule applied. They exclude screen text, account names and URLs. You can clear the report at any time. It expires 11 minutes after the test starts or when the process ends. The app contacts GitHub only when you check for or download an update. It verifies the APK digest, package, version and signing certificate before opening the Android installer.

## Build from source

Use **JDK 17 or 21** and **Android SDK 35**. Open the project in Android Studio or run the Gradle wrapper from the repository root.

```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

Run the standalone Java regression tests with `bash tests/run.sh` on JDK 17 or later.

On Windows, use `gradlew.bat`. APKs are generated under `app/build/outputs/apk/`. The release build produces an unsigned APK. The application ID is `com.focuslock.app.preview18`.

<details>
<summary>Verify the official release signing certificate</summary>

Run `apksigner verify --print-certs Focus-Lock.apk`, substituting the downloaded filename. Official releases from the current signing lineage use this SHA-256 certificate fingerprint.

```text
8827cf9ab561a7534f8ecc056cc61920e37cc94bd8386a21e36bd4ec6ce6a8e9
```

</details>

## License

Focus Lock is distributed under the [MIT License](LICENSE).
