# Ceiling Sky – projector app

Turn the projector on and Ceiling Sky appears full screen by itself. The app finds the
Raspberry Pi on the Wi-Fi on its own (no typing addresses), plays the overhead chime,
and reconnects if the Pi is restarted or changes address.

Remote: **Back** or **Menu** opens a small menu (reload, Ceiling Sky settings, find the
receiver again, other apps, projector settings).

## Build (Android Studio on the Mac)
1. File → Open → this `android` folder. Let it sync (it may offer to update Gradle/AGP: accept).
2. Build → Build App Bundle(s) / APK(s) → **Build APK(s)**.
3. "locate" → `app/build/outputs/apk/debug/app-debug.apk`

## Install on the projector
1. Copy `app-debug.apk` onto a USB stick, plug it into the projector.
2. Open the projector's file manager, open the APK, allow "install unknown apps" if asked, Install.
3. Open **Ceiling Sky** once.
4. Press **Home** on the remote. If it asks which home screen to use: **Ceiling Sky → Always**.
   If it doesn't ask: Settings → Apps → Default apps → Home app → Ceiling Sky.
   (If the projector has no such option, the app still opens by itself after start-up.)
