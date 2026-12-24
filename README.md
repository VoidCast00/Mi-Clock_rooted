# Bedside clock

An open, de-Googled home-screen clock for always-on Android displays, built for the
Xiaomi Mi Smart Clock (800×480 landscape) running LineageOS. It replaces the launcher, so the
device boots straight into a full-screen clock. It works on its own: no account, no cloud, no PC.
The interface is in Slovak.

- **Menu:** tap the clock (in a dark room a tap is the night light; a long-press always opens it).
- Clock faces with animations, switchable from a picker (menu → **Ciferníky**).
- **Budíky:** alarms (one-time or repeating on chosen days, each with an on/off switch) and
  timers, all set by touch.
- **Each alarm wakes its own way** (alarm editor → "Ako zobudiť"): the sound (six calm tones made
  for the clock, Android's alarm sound, or a radio station), "Postupne zosilňovať" (from a whisper
  to full over a minute), the sunrise on screen before it (off/10/20/30 min) and the desk lamp.
  Tapping a tone plays a few seconds of it. A radio alarm falls back to the alarm sound if no
  sound comes within 20 s (or the stream stops for 15 s).
- **Calm alarm tones** (Zvončeky, Kalimba, Harfa, Hudobná skrinka, Teplé akordy, Morské vlny):
  synthesised from scratch by `tools/make_alarm_sounds.py` (numpy, scipy, ffmpeg), so no samples
  or licences are involved.
- **Ringing alarm:** the big button, a tap anywhere, or any button on the clock snoozes; switching
  it off needs "Vypnúť" held down for a moment, so a sleepy tap can't make anyone oversleep.
- **Display off:** the middle button switches only the display off (the clock keeps running). It
  comes back on by itself when the sunrise before an alarm starts and when an alarm or timer
  rings; no lock screen. Pressing the middle button while an alarm rings snoozes it.
- **Fotky** face: photos sent from a phone over Bluetooth (Share → Bluetooth → Hodiny; a paired phone needs no confirmation). A
  photo that arrives shows at once; then a new one every 1, 5, 15 or 60 minutes.
- **Fotky manager** (Nastavenia → Fotky → Spravovať): all photos as a grid; per photo "Zobraziť na
  hodinách" or "Vymazať" (tap twice). Deleting needs "all files access" (an app op the install
  script sets); without it Android asks first.
- **Kalendár** face: a page of a Slovak tear-off calendar (month, day, weekday, today's name day
  or holiday; Sundays and holidays in red) next to the time, plus who has a name day tomorrow. The
  page goes dark at night and tears off at midnight.
- **Slovné** face: the time in Slovak words, as people say it ("Je skoro štvrť na deväť", "Je pol
  ôsmej", "Je po polnoci"), with the part of the day, the date and the exact time in a corner.
- **Počasie** face: the sky outside, animated: sun, the real phase of the moon and stars, drifting
  clouds, rain, snow, fog or a thunderstorm (Open-Meteo, free, no key).
- **Ranný prehľad:** after switching an alarm off, a greeting and the day's weather.
- **Meniny** and Slovak holidays (offline) on the morning screen and in the menu.
- Night mode: in a dark room the whole screen is tinted dim red (light sensor), optionally only
  between two hours (Nastavenia → Noc → "Len v určitom čase", e.g. 21:00–5:00).
- **Nastavenia** are grouped: Budík, Noc, Počasie, Fotky, Hodiny a systém. The default face is Počasie.
- **Nočné svetlo:** in a dark room, tap the clock and the screen becomes a warm lamp (three
  brightness levels; tap again or it goes off after 15 minutes).
- **Rádio** (Hudba → Rádio): a dial with one big station at a time (swipe or arrows) and a list;
  ten Slovak stations (Rádio Slovensko, Regina, Devín, FM, Expres,
  Europa 2, Fun rádio, Melody, Vlna, Rock Radio) with the song title when the station sends it,
  and the sleep timer. Alarms pause it; music from a phone switches it off.
- **Hudba → Z telefónu:** the clock is a Bluetooth speaker called "Hodiny". Pair a phone once (Hudba →
  Spárovať telefón) and play anything: Spotify, YouTube, podcasts. The clock shows the cover,
  play/pause/skip and a sleep timer. Alarms pause the music and it resumes afterwards.
- **Lampa** (optional): a Mi LED Desk Lamp 1S on the same Wi-Fi, controlled straight from the clock
  over HomeKit (no cloud, no app): on/off, brightness, warm/neutral/cold light. It rises with the
  sunrise before an alarm and comes on fully when the alarm rings. One-time setup: see
  `clock/pair-lamp.py` and AGENTS.md.
- **Nastavenia:** 12/24 h, alarm volume, snooze length, night mode, Wi-Fi.
- Nastavenia → **Aplikácie** / **Systém Android** to get out of the clock.

## Build and install

```sh
JAVA_HOME=/path/to/jdk21 ./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell cmd package set-home-activity local.smartclock/.MainActivity
```

Requires JDK 17–21 and the Android SDK (`local.properties` → `sdk.dir`).
`AGENTS.md` has the device's quirks and how the code is organised (also for AI coding agents;
`CLAUDE.md` points to it). `clock/` holds an optional Magisk module (privileged install and a
Wi-Fi watchdog).

## Adding a clock face

A face is a name plus a Compose function that draws the whole screen. Adding one takes two steps.

**1. Create `app/src/main/java/local/smartclock/faces/MyFace.kt`:**

```kotlin
package local.smartclock.faces

val MyFace = ClockFace(id = "my-face", name = "My face") { state ->
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = state.time,                               // "21:15"
            style = displayStyle(Outfit, 140.sp, FontWeight.Light),
        )
    }
}
```

**2. Register it** in `faces/ClockFaces.kt`:

```kotlin
val all: List<ClockFace> = listOf(ClassicFace, FlipFace, AnalogFace, SkyFace, MyFace)
```

Build, install, and it appears in the picker.

### What a face gets: `FaceState`

| Property | Example | Notes |
|---|---|---|
| `now` | `ZonedDateTime` | Full date and time |
| `hours`, `minutes`, `seconds` | `"21"`, `"05"`, `"09"` | Respects the 12/24h setting |
| `time` | `"21:05"` | |
| `format(pattern)` | `format("EEEE d MMMM")` → `"Saturday 7 November"` | Device language |
| `night` | `true` in a dark room | Optional: night tint is applied for you |
| `animated` | `false` if the user turned animations off | |
| `motion(spec)` | `motion(tween(500))` | Use for every animation spec |

### Guidelines

- **Design for the full screen** (533×320dp on the Mi Smart Clock). Picker previews are scaled
  down automatically.
- **Night mode is automatic.** Don't add a dark variant unless you want a special look.
- **Respect the Animations switch:** wrap animation specs in `state.motion(...)`, and pass
  `animated = state.animated` to `RollingText`.
- **Keep it cheap.** The CPU is slow: animate when the time changes, never in endless loops.
- **Seconds:** faces redraw every minute. Pass `tick = Tick.Second` only if you show seconds or
  animate every second.
- **Never change a face's `id`** after release; it's what's saved as the user's choice.

### Shared helpers (`faces/common`)

- `Outfit` (ExtraLight, Light, Normal, SemiBold) and `BebasNeue` fonts
- `FaceColors` — `primary`, `secondary`, `accent`, `card`
- `displayStyle(...)` — text style for big numbers, trimmed so digits center properly
- `RollingText(...)` — text whose digits roll in when they change

`ClassicFace.kt` is the simplest complete example; `FlipFace.kt` and `AnalogFace.kt` show
custom animation and Canvas drawing.

## Fonts

Outfit and Bebas Neue are licensed under the SIL Open Font License 1.1; see `third_party/fonts/`.
The bundled Outfit files are static weights cut from the variable font with
`fontTools.varLib.instancer` (Compose draws every weight of one variable resource alike).
