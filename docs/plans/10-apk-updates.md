# 10 · APK updates for sideloaded apps

**Goal:** apps distributed outside Google Play (internal, enterprise, field-staff apps installed
from a link or QR code) update their native build from inside the app, the way Play installs do.
Before this, a sideloaded install only got a store-link prompt, and every new APK meant telling
each user to reinstall by hand.

> Started 2026-12-12. First real user: **Tutelo**, an Android-only CRM for admission counsellors
> (≈20 phones, APKs built with EAS, no Play listing). It also serves the policy from its own API
> and admin dashboard, which settles the "where does the policy live" question for apps that have a
> backend (see Decisions).

## Decisions

- **Policy:** `android.apk: { url, sha256? }` is the APK **of `latest`**. The validator requires
  `latest` with it; the native side checks that the file's versionCode equals `latest.build`.
- **Flow:** new `StoreFlow` `apkInstall`, chosen only for `installSource: "sideload"` (debug builds
  are `unknown` and keep the store link: a release APK can't replace them) and only when the native
  module reports APK state, i.e. the app declares `REQUEST_INSTALL_PACKAGES` (plugin option
  `apkUpdates`, off by default because Play restricts the permission).
- **State:** a third `StoreInfo` kind, `ApkStoreInfo` (`build`, `installStatus` with Play's values,
  bytes, `silent`, `error`). Live state wins like Play's: downloading → `store.downloading`,
  downloaded → `store.readyToInstall`, except a **required** update, which stays `store.required`
  so "Restart to update" can't be put off.
- **Checks before installing:** SHA-256 (when given), package name, versionCode, signing
  certificate overlap with the installed app (overlap, not equality, so key rotation works).
- **Install:** PackageInstaller session with `USER_ACTION_NOT_REQUIRED` on Android 12+: silent when
  the app is the installer of record, which it becomes after its first self-update, and declares
  `UPDATE_PACKAGES_WITHOUT_USER_ACTION` (found in the Tutelo emulator run: without it the dialog
  shows on every update). The first time
  needs "Install unknown apps" (Upwell opens Settings and continues on return) and one confirmation.
- **Background install** of a put-off update only when `silent`; a confirmation dialog can't come up
  over another app.
- **Relaunch:** Android doesn't reopen a self-updated app. A `MY_PACKAGE_REPLACED` receiver reopens
  it, only for installs Upwell started within 15 minutes, and only works when the app may start
  activities from the background. Android 10+ blocks that silently (seen in the Tutelo run:
  "Background activity launch blocked"), so the receiver first posts a tap-to-open notification
  (channel `upwell-updates`), which the module clears when an activity comes to the foreground.
- **Policy hosting for apps with a backend:** documented in `policy/hosting.mdx` (“Your own API”):
  store the policy in your database, validate saves with `validatePolicy()` from `@upwell/core`,
  serve it from a public endpoint, and generate `latest` / `apk` from the release pipeline. No
  Upwell-hosted backend needed (plan B stands).

## Status

- [x] Core: types, validator, JSON Schema, engine rules, table tests.
- [x] SDK: native bridge, controller (APK target, progress, background install guard), simulation
      scenarios, controller tests.
- [x] Kotlin: `ApkUpdater`, install/replaced receivers, `ApkChecks` unit tests; module compiles.
- [x] Config plugin `apkUpdates`, docs guide, README, changeset.
- [x] Emulator (Android 17 image, Tutelo release builds, 2026-12-12): first update asks for
      "Install unknown apps", Upwell resumes on return, one system confirm, app becomes installer
      of record. Second update was **not** silent until the plugin also declared
      `UPDATE_PACKAGES_WITHOUT_USER_ACTION`; with it, silent. Relaunch from the receiver is blocked
      by Android; added the tap-to-open notification fallback.
- [ ] Real devices, through Tutelo: same flow on vivo / Xiaomi / Samsung installers. Record
      findings here.
- [ ] `@upwell/cli`: `policy set apk --url … [--sha256 …]` (or fill it from `eas build --json`).

## Open questions

- Do OEM installers (vivo, MIUI/HyperOS, One UI) add their own confirmation or "security scan"
  screens even for silent sessions?
- Resume interrupted downloads with HTTP Range instead of starting over?
