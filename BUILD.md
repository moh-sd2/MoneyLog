# Building MoneyLog

MoneyLog is built without Gradle or Android Studio, using the Android SDK command-line tools directly. The app screens are one web page (`app/src/assets/index.html`) shown in a WebView. A small amount of Java reads SMS, shows notifications, widgets and reminders.

## Layout

```
app/src/AndroidManifest.xml      version, permissions, receivers, app icon choices
app/src/java/com/moneylog/app/   MainActivity (bridge), SmsParser, Store, Reminders, Backup, Widgets
app/src/res/                     icons, widget layouts
app/src/assets/index.html        all screens, logic and styles
app/src/assets/lang-ar.js        Arabic text
app/src/assets/fonts.js          Arabic fonts packed as data (Android blocks font files on file:// pages)
app/src/assets/tut/              screens used by "How MoneyLog works"
app/src/assets/seed.js           the blank starting data
```

## Needs (Windows)

- Android SDK with *build-tools* and *platform android-34* (e.g. installed by Android Studio, or the command-line tools)
- A JDK (17 or newer)

## Build

```powershell
powershell -ExecutionPolicy Bypass -File build.ps1
```

This makes `MoneyLog.apk`, plus `release\MoneyLog-<version>.apk` ready to upload to GitHub Releases.

The first build creates a signing key in `keystore\`. **Keep that folder private and backed up. Never upload it.** Every update must be signed with the same key, or Android refuses to install it over the old version.

## Install over USB

`install_on_phone.bat` installs the APK with ADB (USB debugging on). Play Protect does not block apps installed this way.

## Try it in a browser

`serve.ps1` serves `app/src/assets` at http://localhost:8765. The SMS parts only work on the phone.

## Before each release

1. Raise `versionCode` and `versionName` in `app/src/AndroidManifest.xml`.
2. Raise `APP_VER` and add a `CHANGELOG` entry in `index.html`.
3. Build, test on a phone, then publish `release\MoneyLog-<version>.apk` as a new GitHub release.
