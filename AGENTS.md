# Upwell (SDK repo)

Upwell is an update orchestrator for React Native and Expo: on every launch and foreground it
decides what update a user needs (OTA, flexible or required store update, stranded runtime) and
drives it end to end, from a remote `policy.json`. This repo is the npm package `upwell`: the
JavaScript SDK, the Android (Kotlin) and iOS (Swift) Expo module, the config plugin, the JSON
Schemas, and an example app.

Upwell is a library with tools around it (this repo). There is no hosted backend (plan B,
2026-11-12): the CLI publishes the policy to GitHub; the separate `platform` repo only holds the
landing page. **Plans live in [`docs/plans/`](docs/plans/README.md)**; read its README for the
order and status before starting that work; plans for the `platform` repo live in
[`updateswell/platform/docs/plans`](https://github.com/updateswell/platform/tree/main/docs/plans).
`PLAN.md` is the original SDK plan (v1).

## Repos

| Repo                                                  | What                                                                                                             |
| ----------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------- |
| `updateswell/upwell` (this)                           | The library and what's tightly bound to it: SDK, `@upwell/core`, `@upwell/cli` (plan 05), docs site, example app |
| `updateswell/platform` (`~/projects/native/platform`) | The landing page (`upwell.run`); API and dashboard plans are parked                                              |

Rule of thumb: someone adopting the library should only see the library and its tools here.
Anything that is the hosted product goes to `platform`, which depends on this repo only through
published npm packages and public URLs.

The repo is an npm workspace (`packages/*`). `apps/docs/` and `example/` keep their own installs
and lockfiles (they need different React versions) and read workspace files by relative path.

## Layout

```
packages/core/                pure TS, published as `@upwell/core`: no dependencies, runs in RN, Node and Workers
  src/                        types, validate, decide/explain, versions, rollout (imports nothing outside src/; a test enforces it)
  schemas/                    policy and releases JSON Schemas (served at docs.upwell.run/schemas/*; upwell.run forwards)
packages/upwell/              the SDK, published as `upwell`; depends on @upwell/core and re-exports it
  src/controller.ts           UpwellController: checks, caching, OTA/store actions, simulation
  src/react/                  UpwellProvider, useAppUpdate
  src/ui/                     UI kit (prompt, restart bar, blocking screen, What's new, dev menu)
  src/expo-updates/           OTA adapter for expo-updates
  src/platform/               native platform bridge, storage, App Store lookup
  src/simulation/             fake platform/store/OTA for simulate() and tests
  src/sources/                jsonUrl, staticSource
  android/                    Kotlin module (Play in-app updates, install source, FakeAppUpdateManager simulation)
  ios/                        Swift module (App Store sheet, install info)
  plugin/                     config plugin (source in plugin/src, built to plugin/build)
  schemas/                    copied from packages/core/schemas by the build (gitignored)
packages/cli/                 the `upwell` command, published as `@upwell/cli` (plan 05); depends on @upwell/core,
                              bundles commander and jsonc-parser (tsdown), edits documents as text to keep formatting
example/                      Expo app using the packages' sources (Metro maps `upwell/*` and `@upwell/core` to them)
docs/                         recipes, example policy files, and plans/
apps/docs/                    docs site, docs.upwell.run (Fumadocs; own install)
```

## Commands

```sh
npm test             # Jest: core in plain Node; controller, UI, adapters with jest-expo
npm run lint         # ESLint, zero warnings allowed
npm run typecheck    # tsc for both packages and the plugin
npm run build        # packages/core/dist (tsdown: ESM + CJS + types), packages/upwell/build and plugin/build,
                     # packages/cli/dist (one ESM file; `npm run test:bundle -w @upwell/cli` runs it)
```

Run them from the root: they run in every workspace (ESLint runs once, from the root). Run all
four before committing. CI also compiles the Android module (with Kotlin unit tests) and the iOS
module (macOS runner); there is no Mac locally, so Swift is only checked in CI.

Inside the repo, `upwell` uses core's sources (tsconfig `paths`, Jest `moduleNameMapper`, the
example's Metro map), so core edits show up without building. Only `upwell`'s build uses
`packages/core/dist`, like users do; `npm install` builds core first.

### Docs site

`apps/docs` is outside the workspace: `cd apps/docs && npm install && npm run dev`. It deploys to
Vercel from `main` (project `upwell-docs`, Root Directory `apps/docs`); CI builds it when `apps/docs/**`,
the schemas or the SDK changelog change.

### Android locally

- Gradle needs JDK 21: `export JAVA_HOME=~/.local/share/mise/installs/java/temurin-21` (the
  system JDK is too new).
- Emulator: AVD `Pixel_10_Pro` (Android 17). React Native 0.88 debug builds need the local network
  permission to reach Metro: `adb shell pm grant <package> android.permission.ACCESS_LOCAL_NETWORK`.
- Example app: `cd example && npx expo run:android`. Metro's file watcher misses edits here (no
  watchman): restart with `npx expo start --clear` after changing files.
- Module-only check: `cd example/android && ./gradlew :upwell:compileDebugKotlin :upwell:testDebugUnitTest`.

### Testing on devices

- **Simulation:** the example app's dev menu (`<UpwellDevMenu />`) runs every state, including
  the real Kotlin path through Play's `FakeAppUpdateManager`.
- **Published package:** `~/projects/upwell-smoke` (not in git) is a fresh Expo app that installs
  `upwell` from npm (or a local `npm pack` tarball). It's linked to EAS project
  `@campsuni/upwell-smoke`: build with `eas build -p android --profile preview` (cloud builds are
  preferred over slow local release builds), publish OTA with
  `eas update --branch preview --environment preview` (prefix EAS commands with `EAS_NO_VCS=1`).
  Its policy is served locally (`python3 -m http.server 8090 --directory policy` +
  `adb reverse tcp:8090 tcp:8090`).
- Real Play in-app updates and iOS need store accounts and haven't been tested yet.

## Releasing

- Changesets: every change to published files needs a changeset (`npx changeset`, usually
  `patch` while on 0.x). Pushing to `main` makes the Release workflow open a
  "chore: version packages" PR; squash-merging it publishes to npm.
- Publishing uses npm trusted publishing (OIDC) from `.github/workflows/release.yml` in the
  GitHub environment `upwell-gh-ci`. No npm token. The repository variable `RELEASE_ENABLED=true`
  is the kill switch.
- New versions take a few minutes to appear on npm after the publish job succeeds.

## Conventions

- Match the surrounding code: naming, comment density (comments explain why, not what), and
  idioms. Prettier and ESLint config are in the repo.
- Core logic (`packages/core`, controller decisions) is test-first: add a failing test, then the change.
- Commit messages: Conventional Commits with a scope where useful (`fix(ui): …`, `feat(core): …`,
  `ci(release): …`). Small changes go straight to `main` and are pushed; CI must stay green.
- Docs live on the site (`apps/docs/content/docs/`); update them with behavior changes. The SDK
  README (`packages/upwell/README.md`) is the npm landing page; keep its links absolute.

## Product rules

- Never build App Review detection or behave differently for reviewers. Never market Upwell as
  "Apple compliant".
- Self-hosting must keep working: any URL or custom source for the policy, no required account.
- Design: isometric line drawings on a toned-down monochrome (black, white and warm greys), Geist
  for text and Geist Mono for code and labels. Brand source of truth:
  [`BRAND.md`](https://github.com/updateswell/platform/blob/main/BRAND.md) in `platform`; logos and
  banners are served from `https://upwell.run/brand/*`.
- The policy and releases documents are public (apps download them); never put secrets in them.

## Known follow-ups

- After an OTA restart, two update checks run (one from the old JS instance during teardown).
- The debug trace sometimes logs the same decision twice in a row.
- `packages/upwell/android/build.gradle` hardcodes `version = '0.0.1'` (the podspec reads `package.json`).
- Simulation `ota.*` scenarios report the app as 3.4.0 (340) with runtime 3.3.0.
