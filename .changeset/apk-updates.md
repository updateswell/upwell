---
'@upwell/core': minor
'upwell': minor
---

APK updates for apps distributed outside Google Play. Put the APK of `latest` in the policy (`android.apk: { url, sha256? }`) and set the config plugin's `apkUpdates: true`: sideloaded release builds then get the new `apkInstall` flow, which downloads the APK in the background (`store.downloading`), checks its SHA-256, package, versionCode and signing certificate, and installs it through PackageInstaller (`store.readyToInstall` → restart; required updates install as soon as they're downloaded). On Android 12+ later updates install without Android's confirmation dialog, and the app reopens itself after updating when it may start from the background. New `ApkStoreInfo` store state, `apk.recommended` / `apk.required` simulation scenarios, and a docs guide.
