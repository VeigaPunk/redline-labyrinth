# Redline Labyrinth

**Read the pattern. Take the opening.**

A precision maze game for Android. You steer a small glowing ember through a dark machine
labyrinth: read how the machines move, pick your moment, collect every power cell and reach
the gate. One touch ends the attempt, and the retry is instant. The red line you draw behind
you stays on the floor after a death, so you can see exactly where it went wrong.

![Title screen](docs/title.png)

| | |
|---|---|
| ![Orrery](docs/room-3-10.png) | ![Shutters](docs/room-5-6.png) |
| ![No Shortcuts](docs/room-6-10.png) | ![Room select](docs/rooms.png) |

## Install

Download `redline-labyrinth-1.0.1.apk` from the
[latest release](../../releases/latest) and open it on your phone. Android 7.0 or newer.
The app is about 100 KB, works offline, and has no ads, accounts or tracking. Its only
permission is vibration.

## The game

- **60 rooms in 6 chapters**, each chapter built around one idea:
  1. *Ignition*: drones that keep their rhythm
  2. *Power Draw*: power cells and relay bays (checkpoints)
  3. *Rotary*: rotating arms
  4. *Clearance*: keycards and doors
  5. *Live Wire*: beams that charge, fire and go dark
  6. *Pressure*: teleport pads and presses that shove and crush
- **Medals** per room: gold for no deaths, silver for three or fewer, bronze for finishing.
  Best times are saved too.
- **Never hard-stuck**: the next two unsolved rooms are always open.
- **Controls**: drag anywhere to steer (floating stick), or switch to a fixed D-pad on either
  side. Hardware keyboards (arrows or WASD, R to restart, Esc to pause) and game controllers
  work too.
- **Sound**: every effect and the per-chapter ambient score are synthesized in code at
  runtime. There are no audio files in the app.
- Options for vibration, the ghost trail, and reduced shake and flashes.

## Every room is proven beatable

The simulation is deterministic (fixed 120 Hz step, no randomness), so the test suite can
prove fairness instead of hoping for it. A solver in the test sources finds a route for every
room with all hazards inflated by 15% of a tile and with 100 ms of timing slack on both
sides. That route is then replayed through the real engine early, on time and late, and must
win with zero deaths. A room that fails does not ship.

```
./gradlew testDebugUnitTest
```

The same run renders every screen and a frame of every room to `app/build/shots/` with
Robolectric's native graphics, and writes a difficulty report to
`app/build/reports/rooms.txt`.

## iPhone and iPad

The same game runs on iOS 16 and newer from `ios/`. `ios/web/build.sh` compiles the Android app's own Kotlin to
JavaScript, with a small stand-in for the parts of Android it uses, and a small Swift app shows the result.
It is not on the App Store. Install the `.ipa` with [SideStore](https://sidestore.io), AltStore or Sideloadly, which
sign it with your own Apple ID. With a free Apple ID the signature lasts 7 days, and SideStore and AltStore renew it.

The `iOS` workflow builds the `.ipa` on a GitHub Mac (artifact `redline-labyrinth-ipa`), checks it and plays the game in an iPhone
simulator. It has not been tried on a physical iPhone yet.

## Build

Requires JDK 17+ and the Android SDK (platform 36).

```
./gradlew assembleDebug        # app/build/outputs/apk/debug/
./gradlew assembleRelease      # signed if signing.properties exists, unsigned otherwise
```

For a signed release, put a `signing.properties` file in the project root:

```
storeFile=/path/to/keystore.jks
storePassword=...
keyAlias=...
keyPassword=...
```

## Layout

```
app/src/main/kotlin/com/veigapunk/redline/
  core/    pure Kotlin: level format, 120 Hz simulation, hazards, progress, the 60 rooms
  game/    screens, HUD, room renderer, effects, steering (all drawn on Canvas)
  audio/   synthesized effects, generative score, mixer thread
app/src/test/   solver, fairness and integrity tests, screenshot tests
```

No third-party runtime dependencies: only the Android platform and the Kotlin standard
library.
