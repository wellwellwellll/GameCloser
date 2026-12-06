# Game Closer

Silent task killer for game frontends on Android handhelds. It gives your frontend two launchable "apps":

- **Close Game** - force-stops the app you selected (remembered until you change it).
- **Close App** - force-stops the frontend itself.

Both are invisible: they never open Settings, never relaunch your frontend, and Game Closer exits right after so it
never lingers on screen or in the frontend's running-apps list.

## How it closes apps
Android doesn't let normal apps force-stop other apps. This app uses the privileged `PServerBinder` service built
into AYN Odin/Thor firmware (no root, no Shizuku, no setup) to run `am force-stop`, then checks the process is gone.
On other devices it falls back to root (`su`) if available.

## Setup
1. Install the APK, open **Game Closer**.
2. Step 1: choose your frontend. Step 2: choose the app Close Game should kill (or Auto-detect).
3. In your frontend, add **Close Game** and **Close App** as apps.

## Build
Pushing to `main` builds the APK with GitHub Actions. The newest APK is on the `build-output` branch (`app-debug.apk`), along with the build log.
