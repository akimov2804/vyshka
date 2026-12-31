# Tower

[На русском](README.ru.md)

An airport controller simulator for Android. You see the airfield, not a radar screen: aircraft land, taxi, get pushed back and take off, and you clear every one of them by touch or by voice.

**[Play in the browser](https://akimov2804.github.io/vyshka/)** or **[download the APK](https://akimov2804.github.io/)**.

![Pulkovo by day and in autumn, Sheremetyevo in winter, Vnukovo at night](docs/airports.jpg)

Thirteen Russian airports, day and night, four seasons. Wake turbulence and runway separation, crosswind, de-icing, slots, helicopters, vehicles on the runway, emergencies. Rules open one by one, so the first shift is simple.

Take the whole airport or only some of the positions: clearance delivery, ground, tower, approach. On approach you choose how long a route each aircraft flies before landing. Every airport has five levels graded from S to D, and a finished shift can be rewound to any moment and played again from there.

Radio phraseology follows the Russian regulations. The game is in Russian, the browser version also has English buttons.

Kotlin and Jetpack Compose. The 3D is plain OpenGL ES 3, without a game engine.

## How it is built

- `engine/`: airfields, movement, clearances, radio, career. `Sim.kt` is the core, `Field.kt` the airports.
- `view/`: aircraft and buildings as geometry, camera, shaders, the frame.
- `ui/`: screens in Compose and the OpenGL surface.
- `web/`: the browser version. The same `engine` and `view` compiled to JavaScript, the same shaders in WebGL 2, and a small interface of its own.

`engine` and `view` know nothing about Android. That makes it possible to test the game by playing it: the autopilot works whole shifts at every airport and runway layout, and the test fails if two aircraft ever get too close, one gets lost or a shift does not end. Hundreds of shifts take a few seconds.

A shift is fully defined by its seed, so any problem can be replayed.

## Building

Open the folder in Android Studio, or with JDK 17 and Android SDK 35:

```bash
./gradlew testDebugUnitTest assembleDebug
```

GitHub Actions publishes a signed APK in Releases when `versionName` changes.

The browser version needs the Kotlin 2.0 compiler. The result is in `web/dist`:

```bash
KOTLIN_HOME=~/kotlinc web/build.sh
```

It has no career, levels, approach control, sound or voice control, and the lesson and radio are in Russian.

## Voices

The recorded radio voices are not in this repository: the license of one synthetic voice is unclear, and another is non-commercial only. The game works without them, the radio stays as text. System speech can be turned on in the settings.

## Data and licenses

- The code is under MIT.
- Airport layouts and buildings (`assets/*.geo` and the maps drawn from them) are based on OpenStreetMap, © OpenStreetMap contributors, available under the [ODbL](https://opendatacommons.org/licenses/odbl/). They are simplified and must not be used for real navigation.
- Fonts: Golos Text and Roboto Condensed, SIL OFL 1.1. Icons: Material Design Icons, Apache 2.0.
- The "as it is now" button takes the weather from open-meteo.com and callsigns from opensky-network.org.
- Callsigns are those of real airlines, the liveries are invented. The game is not affiliated with any airline or airport.
