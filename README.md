# ScrollFree

An Android app that stops doomscrolling. When you open **Instagram Reels** or **YouTube Shorts**, it presses Back for you, so you land on the normal feed. Everything else in those apps (feed, stories, DMs, search, regular YouTube videos) keeps working.

One screen, one big button: **ON / OFF**.

## Install on your phone

1. Copy `ScrollFree.apk` to your phone (USB, Google Drive, WhatsApp to yourself, etc.).
2. Open it and allow "Install unknown apps" when Android asks.
3. Open **ScrollFree** → tap the big **TAP TO SET UP** button → **Open settings**.
4. In Accessibility, find **ScrollFree** (sometimes under "Installed apps" / "Downloaded apps") → turn it **ON**.
   - **Android 13+, switch greyed out ("Restricted setting")?** Go to Settings → Apps → ScrollFree → ⋮ (top right) → **Allow restricted settings**, then try step 4 again.
5. Go back to ScrollFree. The button is green and says **ON**. That's it.

Tap the button any time to pause (grey/OFF) or resume (green/ON).

## Daily allowance and schedule

Below the big button are two settings:

- **Daily allowance:** tap it and pick None, 5, 10, 15, 20, 30, 45 or 60 minutes a day. You can watch Reels/Shorts until the time runs out, then they're blocked. Instagram and YouTube share one allowance, it counts only while the Reels/Shorts player is on screen, and it resets at midnight. You get a toast when you enter ("8 minutes of Reels left today"), another at 1 minute left, and one when time is up.
- **Schedule:** switch it on and set **From** / **To**. ScrollFree then blocks only inside those hours, e.g. 09:00–17:00 for study, or 22:00–07:00 for night (overnight windows work). Outside them nothing is blocked and no allowance is used. The big button turns blue during free time.

Or with USB debugging on:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r ScrollFree.apk
```

## How it works

An Android Accessibility Service watches only Instagram and YouTube (`packageNames` in `app/src/main/res/xml/blocker_service.xml`). When it sees the Reels or Shorts player (by known view IDs, with a backup check for a selected "Reels"/"Shorts" bottom tab), it presses Back and shows a short toast. The app has **no internet permission**, so no data leaves the phone.

## Tips

- **Phone kills it in the background** (Xiaomi, Oppo, Vivo, Realme, Samsung): Settings → Apps → ScrollFree → Battery → **Unrestricted / No restrictions**. On Xiaomi, also turn on **Autostart**.
- **Stopped working after an Instagram/YouTube update?** The apps may have renamed their screens. Add the new view ID to `INSTAGRAM_REEL_IDS` / `YOUTUBE_SHORTS_IDS` in `BlockerService.java` and rebuild.
- The backup tab check matches the English labels "Reels" / "Shorts". If your phone is in another language, it relies on the view IDs only.

## Build it yourself

```powershell
.\gradlew.bat assembleDebug
```

The APK ends up at `app/build/outputs/apk/debug/app-debug.apk`. You need JDK 17+ and the Android SDK (Android Studio's bundled JDK works). You can also open the folder in Android Studio and press Run.
