# Game Closer

Tiny Android app (no dependencies) that gives game frontends two launchable "apps":

- **Close Game** - force-stops the game that was last running.
- **Close App** - fully force-stops the frontend itself.

## Build without Android Studio
Push this folder to a new GitHub repo. The included workflow (Actions tab > "Build APK") builds `app-debug.apk`; download it from the run's Artifacts. It is debug-signed and installs fine.

## Build with Android Studio
1. Open this folder in Android Studio (Ladybug or newer). Let it sync (accept any AGP/Gradle upgrade prompt).
2. Build > Build APK(s), or press Run with the handheld connected.

## Set up on the device
1. Install the APK and open **Game Closer**.
2. Tap **Enable accessibility service** and turn on *Game Closer*.
   - Android 13+ sideloaded apps: if the toggle is greyed out, go to Settings > Apps > Game Closer > (3-dot menu) > **Allow restricted settings**, then try again.
3. Tap **Choose your frontend app** and pick Cocoon (or whichever frontend you use).
4. Tap **Choose app to force close** and pick the app **Close Game** should kill (or *Auto-detect running game*). The choice is saved and remembered across app restarts and reboots until you change it.
5. In the frontend, add **Close Game** and **Close App** as normal apps/shortcuts (bind them to a button/menu if your frontend allows).

## How closing works
Order tried each time:
1. **Root** (`su -c am force-stop`) if the device is rooted.
2. **Accessibility**: opens the target app's App Info screen and taps *Force stop* then *OK* (this is a true force stop, no root needed).
3. **Fallback**: `killBackgroundProcesses` (only works on background apps).

If your system language isn't covered, add your language's "Force stop" text to `FORCE_STOP` in `KillerService.kt`.

## Notes
- If your frontend is also your home launcher, Android may immediately restart it after Close App. That is normal Android behavior.
- Optional: grant Usage Access to improve detection of the last running game when the accessibility service was off.
