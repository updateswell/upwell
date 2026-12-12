# upwell

## 0.4.0

### Minor Changes

- 9ac17d7: APK updates for apps distributed outside Google Play. Put the APK of `latest` in the policy (`android.apk: { url, sha256? }`) and set the config plugin's `apkUpdates: true`: sideloaded release builds then get the new `apkInstall` flow, which downloads the APK in the background (`store.downloading`), checks its SHA-256, package, versionCode and signing certificate, and installs it through PackageInstaller (`store.readyToInstall` → restart; required updates install as soon as they're downloaded). On Android 12+ later updates install without Android's confirmation dialog, and the app reopens itself after updating when it may start from the background. New `ApkStoreInfo` store state, `apk.recommended` / `apk.required` simulation scenarios, and a docs guide.

### Patch Changes

- 35cfdb9: APK updates: the `apkUpdates` plugin option also declares `UPDATE_PACKAGES_WITHOUT_USER_ACTION`, without which Android 12+ asks on every update. After a self-update, a tap-to-open notification brings the app back when Android blocks reopening it from the background.
- Updated dependencies [9ac17d7]
  - @upwell/core@0.4.0

## 0.3.0

### Minor Changes

- 17432a7: New `onEvent` option (on `createUpwell()` and `UpwellProvider`): typed update events for your own analytics, emitted by the controller so they work with or without the UI kit. Events: `check`, `prompt_shown`, `prompt_action`, `store_flow`, `ota_downloaded`, `ota_applied`, `updated_seen` and `error`, each with the app version, build, runtime, running update, install source, SDK version, timestamp and the random per-install `installationId`; nothing personal. A throwing handler never breaks updating (the error goes to `onError` with context `onEvent`). `@upwell/core` exports the `UpwellEvent` types, and `StoreFlowResult` now lives there (still exported from `upwell`). An `OtaAdapter`'s `download()` may return `{ updateId }`; `expoUpdatesAdapter()` does.
- 1d45cc8: The `policy` option is now optional. Without a policy, Upwell still downloads and applies OTA updates and recommends store updates that Google Play or the App Store report; forced updates (`minimum`) and stranded-install detection still need a policy. A policy cached by an earlier setup is ignored when none is configured.

### Patch Changes

- Updated dependencies [17432a7]
  - @upwell/core@0.3.0

## 0.2.1

### Patch Changes

- c1d56d3: The README banners load from upwell.run/brand instead of the GitHub repository.
- @upwell/core@0.2.1

## 0.2.0

### Minor Changes

- adf55eb: New package: `@upwell/core`, the policy and releases types, validators, decision engine
  (`decide`, `explain`), version comparison and rollout bucketing, with no dependencies. It runs in
  React Native, Node, browsers and Cloudflare Workers, so servers, scripts and CI can validate a
  policy or explain a decision without installing React Native.
  
  `upwell` now depends on `@upwell/core` and re-exports everything from it, so nothing changes for
  apps: the same imports keep working, including `upwell/schemas/*`. The JSON Schemas also ship as
  `@upwell/core/schemas/*`. Both packages are released together with the same version.

### Patch Changes

- Updated dependencies [adf55eb]
  - @upwell/core@0.2.0

## 0.1.4

### Patch Changes

- ff0328f: Move the package to `packages/upwell` in the repository; README links now point to absolute URLs.

## 0.1.3

### Patch Changes

- 721fd98: Read the runtime version embedded in the binary (AndroidManifest / Expo.plist) when the OTA adapter reports none. Development builds using a `runtimeVersion` policy (`appVersion`, `fingerprint`, …) previously had no runtime, so stranded detection was skipped.
- 24f4753: Fix the floating prompt and restart bar losing taps on Android to views rendered after `<UpwellUI />` (toasts, tab bars, LogBox). They were drawn below the prompt but still received its touches.

## 0.1.2

### Patch Changes

- af77664: The JSON Schemas' `$id` now points at `https://upwell.run/schemas/…` (the old unpkg URLs keep
  working), and the package homepage is https://upwell.run. Docs moved to https://docs.upwell.run.

## 0.1.1

### Patch Changes

- 77f8fc0: The UI kit's default light and dark themes are now monochrome (black, white and greys), matching
  the Upwell design system. Set `colors.primary` with `UpwellThemeProvider` to use your brand color.

## 0.1.0

### Minor Changes

- c7dbf4d: First release: a pure, table-tested decision engine (`decide()` / `explain()`), policy and
  `releases.json` schemas with runtime validation, Android Play in-app updates (flexible and
  immediate, progress, `completeUpdate`, resume of interrupted immediate updates, install source),
  iOS App Store sheet and lookup, an expo-updates adapter with stranded-runtime detection,
  `UpwellProvider` / `useAppUpdate` / `useUpdateHistory`, a themeable UI kit, simulation mode
  (Play `FakeAppUpdateManager` on Android) and a config plugin.
