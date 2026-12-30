# TrigpointingUK Android app

Android app for finding and logging UK trigpoints. The Gradle project is in
`TrigpointingUK/`, not the repo root; run `./gradlew` from there.

## Branches

Work happens on `main`. GitHub's default branch, `master`, dates from 2018:
don't branch from it, compare against it or target it with PRs.

## Commands

```bash
cd TrigpointingUK
./gradlew :app:assembleDebug         # APK in app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest     # JVM unit tests (JUnit, Mockito, Robolectric)
./gradlew :app:testDebugUnitTest --tests '*TrigTest'
./gradlew :app:connectedDebugAndroidTest   # needs a device or emulator
```

- Run build and test tasks as separate Gradle invocations. `app/build.gradle`
  drops Firebase Performance if any requested task name contains "test", so
  combining them changes what goes into the APK.
- `local.properties` (not in git) must define `sdk.dir` and `FIREBASE_API_KEY`.
  `app/google-services.json` is generated from the template; don't edit it.

## Build variants

| Variant | Backend | Application ID | Notes |
|---|---|---|---|
| debug | trigpointing.me | `uk.trigpointing.android.debug` | |
| staging | trigpointing.me | `uk.trigpointing.android.debug` | R8 on; replaces an installed debug build |
| release | trigpointing.uk (production) | `uk.trigpointing.android` | R8 on |

R8 runs in full mode, so check changes involving reflection or Gson models in
the staging variant as well as debug.

## Code

- Mostly Java, with some Kotlin and Compose, under
  `app/src/main/java/uk/trigpointing/android/`.
- `DbHelper`: SQLite access and schema upgrades.
- `api/TrigApiClient`: authenticated API calls; `api/AuthPreferences`: session.
- `logging/SyncTask`: log and photo sync.
- `mapping/LeafletMapActivity` hosts the web map in
  `app/src/main/assets/leaflet/index.html`.

## Conventions

- British English in user-facing text.
- Indent with spaces, not tabs.
