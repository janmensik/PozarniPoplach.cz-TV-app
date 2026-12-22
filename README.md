# PožárníPoplach.cz – Smart TV Kiosk App

Fullscreen Android TV / Google TV kiosk application for displaying [`https://alarm.pozarnipoplach.cz`](https://alarm.pozarnipoplach.cz) 24/7 on fire station TVs and monitors.

## Features
- **True Fullscreen & Always-On**: Hides system bars and keeps the screen awake (`FLAG_KEEP_SCREEN_ON`) without screensavers or sleep.
- **Automatic Network Recovery**: Displays an offline status banner during connection outages and immediately reloads as soon as network connectivity returns (with periodic retry fallback).
- **24/7 Renderer Crash Recovery**: Automatically recovers if the underlying WebView renderer process crashes.
- **Restart After WebView Updates**: Android closes the app when it updates the system WebView; a watchdog opens it again within about a minute. It stays closed if you leave it with Home or Back.
- **Return After Standby**: If the TV wakes up on its home screen, the app comes back by itself, usually within about a minute. It stays closed if you left it with Home or Back before standby.
- **Auto-Start on Boot**: Launches automatically after TV power-on or reboot (`BOOT_COMPLETED` / `QUICKBOOT_POWERON`).
- **TV Remote Support**:
  - **Back**: Exits fullscreen video or navigates back in history.
  - **Menu / Refresh / F5**: Manually reloads the kiosk page.

---

## Installation on Smart TV (Android TV / Google TV)

> **Note:** This app requires **Android TV / Google TV** (Android 7.0+ / API 24+). It does not run on Samsung Tizen, LG webOS, or Roku.

### Method 1: Without Developer Mode (Recommended — via Downloader app)
1. On your Smart TV, open **Google Play Store**, search for **Downloader** (by AFTVnews), and install it.
2. Open **Settings** on the TV → **Apps** → **Security & restrictions** (or **Special app access** → **Install unknown apps**).
3. Enable **Install unknown apps** for **Downloader**.
4. Open **Downloader**, enter the direct URL to your hosted `.apk` file (e.g. `https://pozarnipoplach.cz/tv.apk`), and press **Go**.
5. Confirm the installation when prompted (if Google Play Protect asks, choose **Install anyway**).
6. Open **PožárníPoplach.cz** from the TV Apps launcher.

### Method 2: Via USB Flash Drive
1. Copy the `.apk` file onto a USB flash drive and plug it into the TV.
2. Install any file manager from Google Play on the TV (e.g., **File Commander** or **X-plore**).
3. Enable **Install unknown apps** for that file manager in TV Settings.
4. Open the `.apk` from the USB drive and confirm installation.

### Method 3: Via ADB (Developer Mode)
If you prefer installing from a computer over the local network:
1. On the TV, go to **Settings → Device Preferences → About** and click **Build** 7 times to enable **Developer options**.
2. In **Developer options**, enable **USB debugging** / **Network debugging**.
3. From your computer, run:
   ```bash
   adb connect <TV_IP_ADDRESS>:5555
   adb install -r app-release.apk
   ```

### Required for Auto-Start and Restart (Android 10+)
Android 10 and newer block apps from launching themselves, after boot, standby or a WebView update, until you allow it. Do this once on each TV:
1. Go to **Settings → Apps → Special app access → Display over other apps** (*Zobrazovat přes jiné aplikace*).
2. Enable it for **PožárníPoplach.cz**.

If the TV has no such setting, allow it over ADB instead:
```bash
adb shell appops set cz.pozarnipoplach.tv SYSTEM_ALERT_WINDOW allow
```

---

## Configuration & Building from Source

### Changing the Kiosk URL
Edit `tv-kiosk/app/src/main/res/values/strings.xml`:
```xml
<string name="kiosk_url">https://alarm.pozarnipoplach.cz</string>
```

### Building the APK
Run from the `tv-kiosk` directory:
```bash
# Debug APK
./gradlew assembleDebug

# Release APK (signed when KIOSK_KEYSTORE_FILE, KIOSK_KEYSTORE_PASSWORD,
# KIOSK_KEY_ALIAS and KIOSK_KEY_PASSWORD are set; unsigned otherwise)
./gradlew assembleRelease
```
The output APK will be located in `tv-kiosk/app/build/outputs/apk/`.

The application ID is `cz.pozarnipoplach.tv`. Builds made before this change used `com.example.tvkiosk`, so Android treats them as a different app: uninstall the old one when you install the new one.

### Releases (GitHub Actions)
`.github/workflows/android.yml` builds a debug APK on every PR and push to `master`.

To publish a release:
1. Create a keystore once and keep it safe (losing it means users must reinstall the app):
   `keytool -genkeypair -v -keystore release.jks -alias pozarnipoplach -keyalg RSA -keysize 4096 -validity 10000`
2. Add the repository secrets `KIOSK_KEYSTORE_BASE64` (output of `base64 -w0 release.jks`), `KIOSK_KEYSTORE_PASSWORD`, `KIOSK_KEY_ALIAS` and `KIOSK_KEY_PASSWORD`.
3. Bump `versionCode` and `versionName` in `tv-kiosk/app/build.gradle.kts`, then push a tag such as `v1.3.0`.
4. The workflow attaches the signed APK to a **draft** release. Check it and publish it by hand.
