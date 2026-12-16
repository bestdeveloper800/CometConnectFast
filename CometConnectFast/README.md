# Comet Connect Fast

Android helper for Comet Connect (`com.gruppusmonstri.cometconnect`, Godot 4.7.2). A floating panel appears over the
game and replays pre-computed solutions as touch gestures for all 300 levels (100 connect, 100 dots, 100 colour).

## Build (not built in the authoring environment: no Android SDK/Gradle access there)
Requires JDK 17, Android SDK platform 34, Gradle 8.7+ (or Android Studio Koala+).

    gradle assembleDebug          # from this folder; APK: app/build/outputs/apk/debug/app-debug.apk
    adb install -r app/build/outputs/apk/debug/app-debug.apk

## Use
1. Open the app, tap "Enable accessibility service", switch on "Comet Connect Fast".
2. Tap "Open Comet Connect". The panel floats over the game (drag it by its title; "Hide" removes it).
3. Choose mode and level (must match the level open in the game), then "Solve level" or "Solve all from here".
4. Before the first run, press "Preview dots": red dots must sit on the planets. If not: Calibrate > Board.
   "Solve all" also needs Calibrate > Next-level button. Colour mode needs Calibrate > Colour palette.
   Colour boss levels 30 and 40 also need Calibrate > Recenter button.

## Regenerate / verify the data (Python 3, no dependencies)
    python3 tools/extract_levels.py main.gd levels.pkl      # main.gd = GDRE decompile of assets/main.gdc
    python3 tools/verify_all.py levels.pkl                   # solves + simulates all 300 levels
    python3 tools/export_levels.py levels.pkl app/src/main/assets/levels.json
