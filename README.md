# Game Closer

Silent task killer for game frontends on Android handhelds. It gives your frontend two launchable "apps":

- **Close Game** - force-stops the app you selected (remembered until you change it).
- **Close App** - force-stops the frontend itself.

Both are invisible (they never open Settings, never relaunch your frontend, never touch your screen layout).

## Requirements
Android does not let normal apps force-stop other apps, so this needs one of:
- **Shizuku** (recommended, no root): install it, start it with Wireless debugging, then tap "Grant Shizuku permission" in Game Closer.
- **Root**: works automatically.

Without either, it falls back to a background-only kill, or (opt-in toggle) the old visible Settings method.

## Setup
1. Install the APK, open **Game Closer**.
2. Step 1: grant Shizuku permission.
3. Step 2: choose your frontend. Step 3: choose the app Close Game should kill (or Auto-detect).
4. In your frontend, add **Close Game** and **Close App** as apps.

## Build
Pushing to `main` builds the APK with GitHub Actions. The newest APK is on the `build-output` branch (`app-debug.apk`), along with the build log.
