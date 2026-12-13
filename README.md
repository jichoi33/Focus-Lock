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

Focus Lock opens on **Soft Lock**. Swipe right across the timer to switch to **Hard Lock** and left to return. You can also tap either tab. Switching views leaves both timers and any running locks unchanged.

Soft Lock looks out over a lake and wooded hills. Hard Lock overlooks snowy peaks. Both share a sky that follows your local time. At sunset the moon takes over and crosses the sky until sunrise. Its phase follows the lunar cycle. Its path illustrates the night, so it can be visible even when the actual moon is below the horizon.

Focus Lock estimates sunrise and sunset from the date and a representative city in your phone’s time zone. Times can differ from your location. A fixed UTC offset uses an equatorial estimate. The sky works offline without location permission and has no effect on lock deadlines.

| Mode | What it does | What Android needs |
| --- | --- | --- |
| **Hard Lock** | Returns the phone to the Android lock screen if you unlock it during a session. Start a timer or set a one-time or repeating schedule. | A PIN, pattern, or password and device admin access. Scheduled locks need permission for alarms and reminders. |
| **Soft Lock** | Block selected apps and websites with **Blocklist**, or keep access to just the apps you choose and essential system features with **Allowlist**. | The **Focus Lock** accessibility service. |

## Install and get started

1. Open the [latest release](https://github.com/jichoi33/Focus-Lock/releases/latest), expand **Assets**, and download `Focus-Lock-<version>.apk`.
2. Open the APK on your Android device. If prompted, allow the browser or file manager opening it to **Install unknown apps**.
3. Open Focus Lock, choose a mode, and follow the permission prompts. If Android blocks the Soft Lock service for a sideloaded app, open Focus Lock's Android **App info** screen and choose **Allow restricted settings** from the menu.
4. Choose **Settings → 1-minute test** from the mode you want to try. For Hard Lock, wake the screen and expand the lock screen notification to find **End test**. For Soft Lock, choose an app or website if the Blocklist is empty. After setup, confirm **Start test**. You can end the test in the app or on the block screen.

Tap the timer or **Edit time**. Scroll the hours wheel past **23** to choose **1 day** through **7 days**. Scroll back below **1 day** to see hours and minutes again. Each day adds exactly 24 elapsed hours. Hard Lock defaults to **01:00:00** and Soft Lock to **24:00:00**. Once applied, the timer shows total hours, minutes and seconds. For example, **2 days** appears as **48:00:00**.

A small lock on a tab means that mode is running. An amber pause icon marks a Soft Lock break. A warning icon means enforcement needs attention.

For Hard Lock, tap **Start** to check the unlock time. If another schedule extends the lock, the confirmation shows the final unlock time. Tap **Lock now** to begin.

To update without opening a browser, choose **Settings → Check for updates**, then **Download** and **Install**. If Android requires permission, choose **Allow installation**, grant it, then return and tap **Install**. Focus Lock rechecks the downloaded file after a screen rotation or permission change. You can also open the latest signed APK over your existing release. Android uses the app ID and signing certificate to decide whether it can install the update in place. Enable lock screen notifications if you want to see the Hard Lock countdown.

After a successful in-app update, Focus Lock removes the installed APK and older installers from its private cache. It retries on launch. If you cancel installation, the pending update can be reused. Files you downloaded separately in a browser stay in Downloads.

### Updating during a lock

Install the newer signed APK over the existing app to keep an active session and its original deadline. Android replaces the running process during installation. Hard Lock requests enforcement again after replacement, and Soft Lock resumes its saved rules when Android reconnects its accessibility service. If Android delays recovery, open Focus Lock from its notification. A Hard Lock can prevent interacting with the installer until the end of the session.

On a managed device or work profile, Focus Lock can block its own uninstall during a session through Android’s device-owner, profile-owner or delegated **block-uninstall** policy. This policy permits in-place updates. Focus Lock clears the restriction it applied when the sessions end and Android processes the end event. A personal installation with ordinary device-admin or accessibility access cannot guarantee uninstall prevention. A device administrator can also enforce uninstall protection independently through its management console.

## How repeating Hard Locks work

Open **Hard Lock → Schedules** and choose **One-time lock** or **Repeating lock**. For a repeating lock, follow these steps.

1. Choose **Every day**, **Weekdays**, **Weekends**, or **Custom**. For a custom schedule, select the days on which the lock **starts**.
2. Set the start and end times. Times follow your device’s 12-hour or 24-hour setting.
3. Tap **Save**. If the schedule locks your phone immediately, confirm with **Lock now** or select **Cancel** to keep editing.

**Overnight example.** A Monday–Friday schedule from **22:00 to 07:00** includes Friday night through Saturday morning. Matching start and end times create a full-day window. Overlapping or back-to-back locks continue until the first gap. For full-day or connected windows, the editor highlights the longest run it finds among starts over the coming week. For example, **Weekdays** from **09:00 to 09:00** can run from Monday morning through Saturday morning without a break. The completion screen counts that protected time once, including any overlap. Focus Lock checks the full week when you save or enable a repeating schedule. If the combined schedules leave no unlock time, it lists the conflicting times so you can adjust them.

## During a session

### Scheduled locks

Soft Lock makes Hard Lock schedules read-only, including during emergency breaks. Before you start or extend Soft Lock, check its end time and any upcoming Hard Lock. If a Hard Lock will still be in effect when Soft Lock ends, **Phone unlocks** shows the later release, including any back-to-back schedules.

Tap an inactive schedule to edit it, or use its switch to turn it on or off. If a lock is due but not running, open **Schedules** to restore the required access. The five-minute reminder shows the final unlock time for consecutive schedules. Android power-saving settings can delay it.

**Add 00:10:00** usually takes one tap. If the extension would run into a scheduled lock and keep the phone locked longer than expected, check the new unlock time and choose **Extend** or **Cancel**. For example, extending a timer that ends at 21:55 into a 22:00–07:00 schedule keeps the phone locked until the next morning.

### Emergency breaks

Emergency breaks let you pause Soft Lock temporarily while its countdown continues. Before starting, open **Settings → Emergency breaks**. Scroll to choose 1 to 60 minutes per break and 1 to 20 breaks per day, then tap **Save**. You can still view those settings while Soft Lock is active. Your break allowance refills at midnight in your device’s time zone. Soft Lock sessions on the same day share the allowance. Unused breaks do not carry over.

Open **Emergency break** in the app or expanded notification. Check the available time and remaining allowance, then confirm **Take break**. Hard Lock prevents starting a break while it is enforced. Choose **Resume** in the app or notification to end a break early. The break still counts and the original session deadline stays the same.

### Soft Lock rules

Tap **Allowlist** or **Blocklist** above **Start** to edit the rules. If the blocklist is empty, tap **Choose what to block**.

**Allowed apps** and **Blocked apps** list installed apps in the current Android profile, including system apps and apps without launcher icons. Search by app name or package name. You can select disabled apps in advance. Their rules apply when you enable them. Automatically allowed tools stay off the list. Soft Lock acts on visible app windows and does not stop background services. Uninstalled apps disappear from both lists and their counts. Choose **Done** and **Save** to remove old selections from your saved rules. During a search, bulk actions only affect matching results.

**Android Settings** is a choice in both lists. It starts selected in **Allowlist** so existing sessions keep access after an update. Deselect it to restrict Settings in Allowlist, or select it in **Blocklist**. This applies to every screen in the Settings app, including Wi-Fi and accessibility. To check your choices, try the 1-minute test first.

Soft Lock automatically allows essential system functions and separate system Settings search and suggestion providers. Allowlist also recognizes dedicated system handlers for connectivity, accessibility, sound, display, security and keyboard settings, preinstalled Samsung Device Care (including RAM Plus), Samsung Capture, clipboard and biometric system tools, and dedicated Android sharing, ringtone, file, folder and photo pickers. Apps opened from these tools follow the normal app rules. Selecting Gemini in Allowlist allows its recognized Google-hosted screens, in-app menus, and supported screens opened from within Gemini. Opening the Google app separately follows the Google app rule.

- Choose **Done** after editing apps or websites, then **Save** in **Rules** to apply the lists, mode and browser options together. Closing an editor with unsaved changes asks for confirmation. Pasting a page link previews the affected domain. A rule for `youtube.com/shorts` covers all of `youtube.com` and its subdomains in supported browsers.
- During a session, open **Rules** to view the current app and website lists. **Tighten rules** lets you remove allowed apps or add blocked apps and websites. Confirmed restrictions apply to the current and future sessions.
- Tap **Add time** to extend Soft Lock. Scroll the wheel to choose 1, 2, 3, 6, 8 or 12 hours, or 1, 2, 3, 4, 5 or 7 days. The default is **1 day** (24 hours). The new end time appears below the wheel. Tap **Next**, check the deadline and confirm with the labeled button, such as **Add 1 day**. Back returns to the wheel with your selection intact. The timer keeps showing total hours, minutes and seconds. For example, adding 1 day with 07:00:00 left gives 31:00:00.
- When Soft Lock blocks an app or website, the block screen shows its name above the same lake as the timer. In a regular session Focus Lock returns you to Home automatically. It retries once if the same blocked window stays in front.
- **Blocking paused** means the timer is still running but apps and sites are no longer blocked. On Galaxy phones, open **Settings → Accessibility → Installed apps → Focus Lock**. Turn on the service. If it is already on and the warning persists, switch it off and back on. When Android reconnects, the same rules and end time apply. Emergency breaks are unavailable while disconnected.
- If Android Settings is blocked, you can use an available emergency break to open it. If notifications are enabled, Focus Lock alerts you when it detects that the service is off. Hard Lock works independently of this switch.

### Check an unexpected block

- **During Soft Lock**, open **Rules → Live diagnostics → Start recording**. You can also reach diagnostics from **Settings**. Reproduce the issue within 60 seconds and open **Settings → Live report**. The report distinguishes a pending decision from a request to return Home. Blocking stays on and no break is used.
- **Before a session**, choose **Soft Lock → Settings → 1-minute test**, enable **Test diagnostics**, then reproduce the issue. Choose **End test** or let the minute finish. Open **Settings → Test report** to see the decisions.

### Completion and statistics

When a session ends, open Focus Lock or tap the completion notification. The view from your timer carries over to **You did it!** and your focus time, excluding emergency breaks. Birds take flight over the lake for **Soft Lock**. A trail of light reaches the summit for **Hard Lock**. If both results are waiting, tap **Next** after Hard Lock to see Soft Lock.

Open **Settings → Preview celebration** to try both scenes with sample times. Tap **Next** or swipe left to see the other mode. **Done** or Back returns to Settings. Previews leave your locks, breaks and statistics unchanged. A single touch vibration accompanies the animation if your phone supports it and touch feedback is enabled. Turning off system animations keeps the scene still and skips the celebration vibration.

For Hard Lock, enable **Settings → Celebration on unlock** to see the result when you unlock within 12 hours of the session ending. On Android 10 and later, allow Focus Lock to display over other apps when prompted. If Android prevents the automatic launch, the notification and app still offer the celebration.

In **Statistics**, switch between **Soft Lock** and **Hard Lock** while keeping the same period. The home tab stays unchanged. Choose **Last 7 days** to see the date range or **All time** for lifetime totals. Both periods show daily protected time, sessions started and average protected time per calendar day. Today is underlined. Tap a bar in **Last 7 days** to see the date, protected time and number of sessions started that day. Tap it again to hide the details.

The report refreshes when Focus Lock saves new activity or the local date changes. Statistics exclude one-minute tests and emergency breaks. If the phone sleeps through the end of a break, counting resumes from its scheduled end as long as the service stays connected.

<details>
<summary>How Android permissions affect a lock</summary>

Hard Lock reapplies the system lock screen during calls. Android handles incoming and emergency calls on that screen. When the device is unlocked, access to Android Settings follows any active Soft Lock rules.

Soft Lock reads the visible address bar in supported browsers to apply website rules. Strict mode can cover a browser if its address stays unreadable. Samsung Internet is an exception. Focus Lock checks its websites only when the address is visible and does not block it just because the address bar is hidden. Web views embedded in an allowed app follow that app’s rule. To open links in supported browser-provided tabs, turn on **Allowlist → Allow in-app browser tabs** and tap **Save** before starting. This is off by default. Opening the full browser still requires adding it to the allowlist.

If Android stops a scheduled Hard Lock from starting in the background, tap the failure notification to activate it while the scheduled window is open. The app attempts to resume active locks after reboot. Force-stopping the app, revoking permissions, changing the device clock, or manufacturer background restrictions can affect enforcement.

</details>

## Privacy

Focus Lock uses Android’s `QUERY_ALL_PACKAGES` permission to list installed apps for Soft Lock. The app list stays on your device, along with your settings, selected apps and websites, and focus statistics. It reads visible browser addresses to enforce your rules and does not store or transmit the addresses you visit. Optional diagnostics keep up to 50 decisions in memory, including elapsed seconds, window numbers and the rule applied. Only the 1-minute test report includes app IDs. Neither report includes screen text, account names or URLs. You can clear a report at any time. It expires 11 minutes after recording starts or when the process ends. The app contacts GitHub only when you check for or download an update. It verifies the APK digest, package, version and signing certificate before opening the Android installer.

## Build from source

Use **JDK 17 or 21** and **Android SDK 35**. Open the project in Android Studio or run the Gradle wrapper from the repository root.

```bash
./gradlew :app:assembleDebug
./gradlew :app:testReleaseUnitTest
./gradlew :app:assembleRelease
```

The Robolectric tests cover celebration preview navigation, accessibility reconnection and crescent rendering on Android 15. Run the standalone Java regression tests with `bash tests/run.sh` on JDK 17 or later.

To check swipes and rotation, install the APK on a fresh, unlocked phone emulator with no active locks. Run `python3 tests/android_smoke.py emulator-5554` with the serial from `adb devices`. The test opens the time editor, rotates the screen, cancels the edit and restores the emulator’s rotation settings. Add `--editors` to check the emergency break wheels and the switch to a day wheel at 24 hours. Use `--capture <directory>` to save screenshots from the run.

Jetpack Compose draws the landscapes and celebrations on the device. The bundled [time zone coordinates](app/src/main/res/raw/sky_zones.txt) come from the public-domain [IANA time zone database](https://www.iana.org/time-zones) (2026b, `zone.tab` and aliases).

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
