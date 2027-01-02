# Little Kitchen (小厨房做饭)

A first cooking game for kids 3-5: pick a dish, wash the muddy veggies,
cut them on the board (or crack the eggs), slide everything into the pot,
stir until done, plate it up, then carry the dish to Mom - the parent
cartoon takes a huge "aahhh" bite, eyes turn to stars and the child gets
the big thank-you. That serve-to-parent moment is the emotional climax;
every other step feeds into it.

Pure Kotlin, custom `View` rendering, zero third-party dependencies, no
network access.

## How a session goes

SELECT -> WASH -> CUT -> [CRACK if eggs] -> ADD -> STIR -> PLATE -> SERVE

The steps adapt to the dish automatically - cookies skip wash and cut,
egg dishes get the crack step, greens are torn instead of cut. Exactly
two dishes per session, then the goodbye screen ("今天做饭结束啦，明天
再来！"); nothing to configure, no way to fail. A wrong drag only bounces
home with a gentle "try again~" voice line - never a red cross, buzzer or
countdown pressure. Every drag gesture also works with a plain tap.

There are 5 dishes: Tomato & Egg, Veggie Soup, Fruit Salad, Cookies and
Noodles - each a different combination of wash / cut / tear / crack,
ingredient order, stir motion and serving vessel, all driven by the data
in `Dish.kt` so new dishes reuse the same framework.

## Features

- Pure Android framework APIs + Kotlin stdlib - no Jetpack, no libraries
- Custom `View` game loop driven by `Choreographer`, multi-touch drag
- Forgiving by design: big hit zones (about 2x the icon), tap fallback
  under every gesture, no fail state anywhere
- Fixed 7-8 step cook flow, 2 dishes per session, then the goodbye screen
- Parent-carry climax: plate flies over, cartoon parent takes a bite,
  star eyes + thumbs-up + jump + confetti, and a small text reminds the
  real parent to take an exaggerated "Yum!" bite
- Bilingual (English default + Chinese): UI text via res/values*,
  voice lines via res/raw (en) and res/raw-zh (zh); the system locale
  picks the language automatically
- All speech is pre-synthesized and shipped in the APK - no runtime TTS,
  works fully offline
- 10-minute sessions: when time is up the game freezes on "Time's Up!"
  and a friendly bilingual voice reminder repeats until the parent steps
  in (same pattern as the sibling games)
- Kid-proof: immersive fullscreen, portrait-only, survives rotation /
  dark-mode / resize without resetting the dish; the back key needs a
  3-second long press so a mis-tap can never leave the game
- minSdk 21 / targetSdk 33

## Building

Open the project in Android Studio (Hedgehog or newer) and run, or build
from the command line with the included Gradle wrapper (JDK 17+):

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/LittleKitchen-debug.apk
```

Install on a device:

```bash
adb install -r app/build/outputs/apk/debug/LittleKitchen-debug.apk
```

### Release signing (optional)

Release builds are unsigned unless you provide a keystore. Copy the
template and fill in your own values - both files are git-ignored:

```bash
cp keystore.properties.example keystore.properties
```

## Project layout

```
app/src/main/java/com/alair/littlekitchen/
  GameView.kt         # game loop, step state machine, interactions, HUD
  Dish.kt             # the 5 dishes and their per-step task data
  FoodRenderer.kt     # ingredient drawing + index constants
  FoodPaths.kt        # AUTO-GENERATED ingredient paths (scripts/gen_foods.py)
  KitchenRenderer.kt  # pot, board, knife, sink, sponge, vessels, parent
  MainActivity.kt     # fullscreen host + 10-min timer + back-key long press
  SplashActivity.kt   # brief "Created By Alair" splash
app/src/main/res/raw/        # English-default sound + voice (wav)
app/src/main/res/raw-zh/     # Chinese voice (zh* locales)
app/src/main/res/values/     # English-default strings
app/src/main/res/values-zh/  # Chinese strings (zh* locales)
scripts/gen_foods.py         # regenerates FoodPaths.kt from the SVGs
scripts/twemoji_svg/         # source emoji SVGs (Twemoji, CC-BY 4.0)
scripts/gen_sounds.py        # regenerates the sound effects (pure Python)
scripts/gen_voice.py         # regenerates all voice lines (MiMo TTS)
```

All voice lines are already committed under `res/raw*/`, so a plain
gradle build works with no TTS access - `gen_voice.py` is only for
regenerating lines after editing its `LINES` table. To regenerate you
need a TTS service that is NOT part of this repository (the MiMo TTS
CLI); pass its launcher path via the environment so no machine path or
credential is committed:

```bash
MIMO_TTS=/path/to/mimo_tts.py python3 scripts/gen_voice.py        # add --force to redo all
```

## Art credits

| Artwork | Source | License |
|---|---|---|
| The 10 ingredient illustrations (`FoodPaths.kt`) | [Twemoji](https://github.com/twitter/twemoji) emoji SVGs, converted by `scripts/gen_foods.py` | CC-BY 4.0 |
| Flour / sugar sacks, kitchen props, parent cartoon, UI | Original artwork for this project | MIT |

## Sound credits

| Clip | Source |
|---|---|
| `wipe.wav`, `water.wav`, `chop.wav`, `crack.wav`, `sizzle.wav`, `stir.wav`, `ding.wav`, `pop.wav`, `done.wav`, `boing.wav` | Synthesized by `scripts/gen_sounds.py` (this project) |
| `cheer.wav` | Inherited from Small Animals Bathing (originally Pop Bubbles) |
| All voice lines (`*.wav` in raw/ and raw-zh/) | Synthesized by `scripts/gen_voice.py` via MiMo TTS (this project) |

## License

MIT - see `LICENSE`.
