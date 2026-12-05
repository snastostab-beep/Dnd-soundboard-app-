# D&D Soundboard – Android app

## Build the app (once, on your laptop)
1. Install **Android Studio** (free): https://developer.android.com/studio
2. Unzip this folder somewhere, e.g. `Documents\DndSoundboardApp`.
3. Android Studio → **Open** → choose the `DndSoundboardApp` folder.
   Wait for "Gradle sync" to finish (first time downloads tools, ~5–10 min).
4. Menu **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
5. When it finishes, click **locate**. The file is
   `app/build/outputs/apk/debug/app-debug.apk`.

## Install on the tablet
1. Copy `app-debug.apk` to the tablet (USB cable, Google Drive, email…).
2. Open it on the tablet. Android asks to allow installing from that source → allow → **Install**.
   (Or: enable Developer options + USB debugging, plug the tablet in, and press ▶ Run in Android Studio.)

## First start
1. Copy your sound folder onto the tablet (e.g. `Download/DnD Sounds`), with one subfolder per category
   (`Ambience`, `Combat`, `Sound Effects`…).
2. Open **D&D Soundboard** → ⋯ → **📁 Choose sound folder** → pick that folder → **Use this folder** → Allow.
3. Added new files later? ⋯ → **⟳ Rescan folder**.

## Notes
- Sounds keep playing with the screen off or when you switch apps; a notification with **Stop all** appears while anything plays.
- The Back button hides the app instead of closing it, so music isn't cut off.
- Names, colours, pictures, order, categories and the queue are saved inside the app.
- To update the app later: build again and install the new APK over the old one (your settings stay).
