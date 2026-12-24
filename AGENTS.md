# Notes for agents working on this clock

A bedside clock app for a **Xiaomi Mi Smart Clock (X04G, MediaTek MT8167)** running a LineageOS 20
GSI (Android 13, 32-bit userspace, 800×480, rooted with Magisk). The app is the HOME screen: the
clock boots straight into it. The README covers building and adding clock faces; this file covers
what isn't obvious.

## Principles
- **Standalone.** Everything works on the clock alone; no PC or server. Internet only adds things
  (weather, music); the clock, alarms and timers must keep working without it.
- **Bedroom first.** Alarms must be reliable. A missed alarm is the worst possible bug.
- **The UI is in Slovak** (the owner's language). Text is written straight into the Kotlin code.
- **Usable on a 4" screen:** big touch targets (≥ 48 dp), no keyboard input where avoidable.
- **The CPU is slow** (Cortex-A35): no endless animations, keep recompositions cheap.

## Layout (`app/src/main/java/local/smartclock/`)
- `MainActivity.kt`: HOME activity, screens, volume keys (they silence a ringing alarm).
- `SmartClockApp.kt`: the top-level UI and the menu.
- `SettingsScreen.kt`: `AppSettings` (saved in SharedPreferences) and its screen.
- `faces/`: clock faces (`ClockFace` API, see README).
- `alarms/`:
  - `Alarms.kt`: everything that is *set* (pending timers, alarms, reminders), scheduled with
    AlarmManager. `AlarmReceiver` brings the clock to the front to ring; it is also registered
    for boot.
  - `AlarmSettings.kt`: the user's alarm list. An alarm is "on" exactly while `Alarms` has it
    pending (its id, or `<id>-snooze`). There's no separate flag, so a one-time alarm switches
    itself off after ringing.
  - `AlarmsScreen.kt`: the alarms and timers screens. `Wheel.kt` is the scroll-wheel picker.
  - `AlarmViews.kt`: the ringing screen and the chips on the clock face.
  - `Ringer.kt`: plays the sound. Ringing takes audio focus, which pauses the phone's music
    (Bluetooth); a reminder chime only ducks it.
- `music/`: the clock is a **Bluetooth speaker** ("Hodiny"). Android's Bluetooth app does the
  audio (A2DP sink) and publishes the phone's player as a media session (AVRCP controller,
  `com.android.bluetooth/.avrcpcontroller.BluetoothMediaBrowserService`). `Music.kt` follows that
  session (title, artist, cover art via a content:// URI), sends play/pause/skip/seek back to the
  phone, renames the adapter to "Hodiny" and runs the sleep timer. `MusicScreen.kt` is the Hudba
  screen, the pairing help and the now-playing pill.
  - Speaker mode is switched on by the Magisk module: `system.prop` (a2dp.sink + avrcp.controller
    on, a2dp.source + avrcp.target off) and `clock/bluetooth-overlay`, an overlay that sets the
    Bluetooth app's `a2dp_sink_automatically_request_audio_focus` to true. Without it the Bluetooth
    app pauses the phone the moment it starts playing.
  - Spotify Connect (librespot) was tried and dropped: since late 2025 Spotify refuses audio keys
    to librespot for most accounts ("audio key error 0 1").
- `radio/`: internet radio (Media3 ExoPlayer, `handleAudioFocus`): an alarm's transient focus
  pauses it and it resumes; a permanent focus loss (a phone playing over Bluetooth) stops it.
  Stream errors retry with backoff until it's switched off. Station URLs are in `Radio.kt`
  (`STATIONS`, all HTTPS); radio-browser.info has current ones if a station moves. The sleep timer
  in `Music` also stops the radio. `RadioPanel` is a dial for the 4" screen: one big station card
  (`HorizontalPager`, wraps round), arrows and swipe; while playing it switches 600 ms after the
  dial rests, so swiping past stations doesn't start them. A list button shows all ten.
- `faces/WeatherFace.kt` ("Počasie"): weather scene drawn on a Canvas from `LocalWeather` (provided
  in `SmartClockApp`). Particles are pure functions of one time float (no per-frame objects);
  ~30 fps for rain/snow, ~15 fps otherwise, ~12 fps in a dark room. Sets `showsWeather` so the app
  hides its weather bar. To preview scenes, temporarily feed `sceneFor` another WMO code.
- `NightLight.kt`: tap the clock in a dark room (`light.night`, setting `nightLight`). Sets the
  window's `screenBrightness` only while it's shown (0.06 / 0.3 / 0.8), back to
  `BRIGHTNESS_OVERRIDE_NONE` when it closes; off after 15 min. The night filter is skipped for it.
- `photos/` + `faces/PhotoFace.kt`: the Fotky face shows every image in MediaStore (newest
  first, a new one each minute). Photos come from a phone over Bluetooth (Share → Bluetooth →
  Hodiny). `IncomingFiles` is a notification listener (enabled by the install script): any
  Bluetooth notification makes it read the Bluetooth app's transfer table
  (`content://com.android.bluetooth.opp/btopp`, privileged ACCESS_BLUETOOTH_SHARE). Waiting
  transfers from a **paired** phone are confirmed at once (`confirm=1`, what "Accept" does);
  others get `IncomingFilePrompt` (big Prijať / Odmietnuť), and after one Prijať more files are
  accepted for 2 minutes. It also clears the "Prijaté súbory" notification. A photo still arriving fails to decode; the face retries every minute.
- `calendar/SlovakCalendar.kt`: name days (official 2017 calendar, data from
  jozefgrencik/slovak-name-days, MIT, licence in `third_party/`; generated into a Kotlin array, one
  entry per day of a leap year) and holiday names (fixed dates plus Easter). Shown on the morning
  screen and in the menu.
- `ui/MorningScreen.kt`: after Vypnúť on an alarm: greeting, the day's weather (Open-Meteo
  hourly + sunrise/sunset), next alarm.
- `AmbientLight.kt` + `NightFilter.kt`: light sensor → red night tint.
- `clock/magisk/` + `clock/install-magisk-module.sh`: a Magisk module that makes the app a
  privileged system app, turns on Bluetooth speaker mode and runs a Wi-Fi watchdog (see Wi-Fi below).

## Build and install
```sh
JAVA_HOME=/path/to/jdk21 ./gradlew assembleRelease     # Gradle needs JDK 17–21
adb install -r app/build/outputs/apk/release/app-release.apk
```
- Release builds use R8 and are signed with the debug key (installed over USB, no store).
  Avoid `return@label` inside composable `key {}` blocks; it broke dexing.
- **The app is the HOME screen**, so a crash at start leaves the clock with no home screen. After
  installing, check `adb shell pidof local.smartclock` and `adb logcat -b crash`. Adding a
  permission is the classic way to cause that crash.
- After `adb install`, Android may show whatever app was open last: press Home
  (`adb shell input keyevent KEYCODE_HOME`).
- `adb install -r` keeps the privileged status (the system copy is in the Magisk module). After a
  fresh *uninstall*, run `clock/install-magisk-module.sh` again and
  `adb shell appops set local.smartclock SYSTEM_ALERT_WINDOW allow` (alarms need it to come to the
  front over other apps).
- **Install over USB.** adb over a network connection drops during big transfers.
- **adb over Wi-Fi:** `adb connect <clock's address>:5555`. The module's `service.sh` opens TCP
  5555 for private-network addresses only, and `system.prop` sets `ro.adb.secure=1` (this GSI ships
  with 0, i.e. no key check at all). Keys live in `/data/misc/adb/adb_keys` (owner system:shell,
  0640, `restorecon`); a new computer gets the "Povoliť ladenie USB?" prompt on screen. Checked
  2026-12-24 with a throwaway key: refused as "unauthorized".
- **LineageOS Trust** warns (red notifications) about permissive SELinux and the public test keys;
  both are inherent to this rooted GSI, so the warnings are off (`lineagesettings` secure
  `trust_warnings=0`, `trust_interface_hinted=1`). Don't make SELinux enforcing without testing
  Wi-Fi, Magisk and the module.

## Desk lamp (HomeKit)
- `lamp/HapClient.kt`: minimal HAP-over-IP client (Pair-Verify with an existing pairing, encrypted
  session, events), BouncyCastle crypto. `lamp/Lamp.kt`: one lamp, kept connected, characteristics
  aid 1 / iid 12 On, 14 Brightness, 15 ColorTemperature (mireds; the lamp does 2700–6500 K). If the
  saved address fails it finds the lamp again over mDNS by its HomeKit id and saves the new address.
  The UI hides the lamp until `files/lamp_accessory.json` exists.
- **Setup (once, from a PC with adb root):**
  1. Reset the lamp (pin hole on the base, ~5 s until it "breathes"). It then opens a setup hotspot
     `yeelink-light-lamp4_mibtXXXX`; the lamp is at 10.10.1.1 there. Join it and send the Wi-Fi with
     python-miio (no Xiaomi account): handshake (an unconfigured lamp returns its token in the
     hello), then `miIO.config_router {"ssid", "passwd", "uid": 0}`. Use the clock's network
     (2.4 GHz), so mDNS works between them. Never print or commit the Wi-Fi password.
  2. `clock/pair-lamp.py pair <id>` (HomeKit code from the base), `add-clock` (clock becomes an
     admin controller; start the app once before, it makes its key), then before giving the clock
     away `release-pc` (the PC forgets the lamp).
- Alarm hook: `SmartClockApp` steps the lamp with the sunrise (20 steps, brightness p², 2700→4000 K);
  `MainActivity` sets 100 % / 4000 K when a real alarm rings. Setting `lampWithAlarm`.

## Updates (GitHub Releases)
- Nastavenia → Aktualizácie → Skontrolovať asks the GitHub API for the latest release of
  `UPDATE_REPO` (`app/build.gradle.kts`). The release tag is `v<versionName>`, with the APK
  attached. `update/Updater.kt` downloads it, checks package name and versionCode, and
  installs it with PackageInstaller; Android itself rejects another signer (STATUS_FAILURE_CONFLICT).
  1.4 and 1.5 read the signer from the archive themselves, which always failed on this ROM, so
  they can't update themselves: put 1.6+ on over USB. `INSTALL_PACKAGES` (privileged, listed in the Magisk module's
  privapp xml) makes that silent. Nothing is checked automatically.
- **Signing:** release builds are signed with the key in `~/.config/bedside-clock/` (outside the
  repo; back it up). Android only installs an update signed with the same key as the installed
  app, including its system copy in the Magisk module. Without that key, updates have to go over
  USB (uninstall first, which deletes alarms and settings).
- **Lost or replaced key:** `clock/reset-signing-key.sh [--new-key]` (USB, root) moves the clock to
  the key in `signing.properties` and keeps its data: it backs up `/data/data/local.smartclock` to
  `~/.config/bedside-clock/backups/`, drops the installed updates, puts a build with the new key
  into the Magisk module and reboots. When a system app's signature changes, Android may wipe its
  data (it did when the app also had an update installed, it didn't from a system-only install),
  so the script restores the backup if needed, then re-grants permissions and the network.
  Tested 2026-12-21 both ways (to a throwaway key and back). Backups hold the lamp's controller
  key: keep them private.
- To release: raise `versionCode` and `versionName`, commit, push, then
  `./release.sh "one line shown on the clock"`.

## Per-alarm options
- `AlarmSetting` carries `sound` ("radio:<station>", a tone id from `AlarmSounds`, or "system"),
  `fadeIn`, `sunrise` (minutes) and `lamp`. Alarms saved before 1.16 lack them and get the old
  global prefs (`radio_alarm`, `last_station`, `fade_in`, `sunrise_min`, `lamp_with_alarm`, still
  in the prefs file) via `AlarmSettings.legacyDefaults`.
- The sunrise belongs to the alarm whose dawn starts first (`nextSunrise`); `Alarms.scheduleSunrise`
  calls `AlarmSettings.init` because it can run in a receiver before the app loaded the alarms.
- Tones are `res/raw/alarm_*.ogg`, played by `Ringer` with a looping `MediaPlayer` on
  `USAGE_ALARM`; regenerate with `tools/make_alarm_sounds.py`.

## Radio alarm
- `MainActivity.wakeWithRadio`: `Radio.playAsAlarm` plays on `USAGE_ALARM` (alarm volume, not media
  volume). ExoPlayer throws if `handleAudioFocus` is on for anything but media/game, so it's off in
  alarm mode; that crash once killed the app mid-alarm and the alarm was lost. Any radio failure
  falls back to the `Ringer`: no sound within 20 s, or a 15 s gap. Tested 2026-12-22 (Wi-Fi off →
  ringtone after 20 s).
- Fade-in (setting "Postupne zosilňovať"): starts at 5 % when sound actually begins (first
  `isPlaying`), squared curve to 100 % over 60 s like the `Ringer`. Logged every 10 s
  ("Alarm fade-in: N %").
- **Silent alarm tests:** `adb shell cmd notification set_dnd none` (total silence) mutes the alarm
  stream (`dumpsys audio` → STREAM_ALARM `Muted: true`); undo with `set_dnd off` and check it says
  `Muted: false`. The alarm volume itself can't go below 1.

## Testing on the clock
- See the screen: `adb exec-out screencap -p > shot.png` (screen pixels = 800×480).
  Tap: `adb shell input tap X Y`. Long-press: `adb shell input swipe X Y X Y 800`.
  Hold (e.g. "Vypnúť" on a ringing alarm, 1.5 s): `adb shell input swipe X Y X Y 2200`.
  After `adb install` the Home intent may open the app list; screenshot before tapping blind.
  `adb shell uiautomator dump` helps find buttons.
- Long-press the clock → menu (a tap too, unless the room is dark: then a tap opens the night
  light). Menu tiles are at y≈255 (x 134/267/400/534/667), "Späť k hodinám" below them. Budíky (alarms and timers), Ciferníky (faces), Hudba (Bluetooth music),
  Nastavenia (settings; Aplikácie is in there). Home on the clock also opens the app list.
- A 1-minute timer is the quickest way to test ringing.

## Device quirks
- **Network allowlist:** this ROM blocks the network for apps not in the global setting
  `uids_allowed_on_restricted_networks` (";"-separated uids; quote it in `adb shell`, or the device
  shell splits it at the ";"). A wiped or freshly installed clock app drops out of it (no weather,
  no lamp, no radio); both install scripts add it back (`allow_network`).
- **`tinyplay` ignores Android's volume and plays at FULL hardware level** (very loud). Don't use
  it. Play sounds through Android (the alarm stream) instead.
- **Audio recording** crashes the audio driver at 44.1 kHz; 16 kHz works.
- **Alarm volume** is its own stream (`STREAM_ALARM`, 1–7), set in the app's settings.
- **Brightness:** the system's auto-brightness works well. The app must not override it.
- **Middle button = POWER** (`mtk-pmic-keys` sends KEY_MICMUTE, which Generic.kl maps to POWER), so
  it switches the display off (`mWakefulness=Dozing`). The lock screen is disabled, so it wakes
  straight to the clock. While the display is off the activity is stopped and the sunrise isn't
  drawn, so `Alarms.scheduleSunrise` sets a second AlarmManager wake-up at its start
  (`ACTION_SUNRISE`); `AlarmReceiver` switches the screen on with a `ACQUIRE_CAUSES_WAKEUP`
  wakelock for that and for anything that rings. `ACTION_SCREEN_OFF` while ringing = snooze.
  Tested 2026-12-21 (timer and sunrise with the display off).
- The clock has a light sensor and no battery (always plugged in, so a power cut reboots it;
  alarms are rescheduled at boot).
- **Wi-Fi** (MediaTek CONNSYS, firmware `WIFI_RAM_CODE_8167` b.1.7f): in some radio environments
  the firmware stops transmitting ~30 s after connecting, while still showing "connected"
  (dmesg: `[CCA] Change SRC ... SRC 0x2, Reason 0x1`, then `PendingPKT`; ping: "No buffer space
  available"). Cause, found by disassembling the firmware: at each connection a 30 s timer forces
  CCA source 2 back on after the firmware's own fallback to source 1; where source 2 sees the
  channel as always busy, TX dies until the next disconnect. It's firmware behaviour (the stock
  Xiaomi software ran the same file), not Android's.
  - **Fix:** `clock/patch_wifi_fw.py` turns that timer call into a no-op (2 bytes plus the header
    CRC). `clock/install-magisk-module.sh` pulls the clock's own firmware, patches it and installs
    it through the Magisk module (never commit the firmware: it's MediaTek's). Check on the clock:
    `md5sum /vendor/firmware/WIFI_RAM_CODE_8167` → `1df3511490ed6556275b18d50529f787`.
  - **Safety net:** the watchdog in `clock/magisk/service.sh` restarts Wi-Fi when the gateway
    becomes unreachable (ENOBUFS, or its ARP entry fails), with back-off.
  - Debug: watch `dmesg` for `[CCA] Change SRC` and the firmware's `[F-L]` lines (`I:` near 0 means
    the medium never looks idle).
  - **Never set the driver's `EdccaTh` config item** (`/proc/net/wlan/cfg`): it made the radio deaf
    until Wi-Fi *and* Bluetooth were switched off and on.
  Features that use the internet must tolerate dropouts of ~30 s: retry, cache, buffer.
