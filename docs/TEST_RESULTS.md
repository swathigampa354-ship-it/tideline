# Test results

Environment: GitHub Actions `ubuntu-latest` (JDK 17, Android SDK 35), Gradle 8.9,
Kotlin 2.0.21, AGP 8.7.3, Robolectric 4.13.

```bash
./gradlew :app:testDebugUnitTest          # 103 JVM + Robolectric tests
./gradlew :app:compileDebugAndroidTestKotlin
./gradlew :app:connectedDebugAndroidTest  # 9 instrumented tests, needs a device
```

## Last run

| | |
| --- | --- |
| Command | `./gradlew :app:testDebugUnitTest` |
| Result | **103 tests, 0 failures, 0 skipped** |
| Duration | 24.7 s (test task) |
| Workflow | [`android.yml`](../.github/workflows/android.yml) |
| APK | produced in the same run and attached to the `v1.0.0` release |

## Coverage by class

| Class | Tests | Covers |
| --- | --- | --- |
| `GroupingTest` | 10 | exact-hash grouping, null-hash exclusion, best-copy choice, deterministic tie-break, perceptual Hamming merging, 20 000-record budget, empty/single input |
| `CryptoBoxTest` | 8 | PBKDF2 derivation, AES-GCM round trip, wrong passcode, tamper detection, unique salt/IV, verifier |
| `SmartRulesTest` | 9 | byte/duration/percent formatting, dHash stability, Hamming distance, thresholds, month keys, extension and aspect ratio |
| `StatsAndFilterTest` | 13 | streaks (consecutive, gap reset, duplicates), MediaStore selection building for every filter, category catalogue completeness and premium gating |
| `SessionRepositoryTest` | 12 | decisions, pending deletions, undo, scope isolation, resume after process death, completion, free-tier swipe limit |
| `DeletionSafetyTest` | 8 | deletion verification (gone vs. survived), partial failures, history/stats count only verified bytes, trash support |
| `ViewModelTest` | 14 | Swipe (load, decide, undo, paging, finish), Review (selection, sort, keep-instead), Gallery (paging, search, sort, empty library, source failure, no duplicate rows), Home (storage, counts, resume) |
| `ScannerAndDuplicatesTest` | 10 | duplicate groups from the fingerprint cache, best-copy protection, every smart-suggestion reason, ignore list, cache reset, On This Day grouping |
| `MigrationTest` | 2 | v1 → v2 migration (favourites, collection items, sharpness/luminance) and fresh-install schema validation |
| `PermissionsAndBillingTest` | 10 | denied/granted/partial media permission, version-appropriate request sets, free-tier allowance, offline grace window, debug flag gating |
| `SecretSpaceTest` | 7 | keystore-unavailable degradation: no crash, no plaintext fallback, safe no-op lock/destroy |

Bugs the suite caught while it was being written (all fixed in this tree):

1. `Grouping.bestFirst` had no final tie-break, so the "suggested keep" of an
   exact-duplicate pair could flip between scans. It now ends with
   `.thenBy { it.mediaId }`.
2. `SecretSpaceManager` initialised EncryptedSharedPreferences eagerly, so a device
   with a broken/locked keystore crashed the whole app. It now reports
   "secure storage unavailable" and refuses to operate (no plaintext fallback).
3. Tests shared one Room database and one DataStore file, which hid real state
   leaks. `AppGraph` now accepts an injected database and preferences, and the
   tests use them.

## Instrumented tests (device / emulator)

| Test | What it proves |
| --- | --- |
| `SwipeJourneyInstrumentedTest` | the app launches into onboarding/home and exposes a primary action |
| `DeletionSafetyInstrumentedTest` | a non-existent MediaStore id is reported as a failure with 0 bytes recovered; real MediaStore paging works |
| `SecretSpaceInstrumentedTest` | full vault lifecycle with the real AndroidKeyStore: setup, lock, wrong passcode rejected, unlock, destroy |
| `ComponentUiTest` | Compose component behaviour: empty state, tile semantics (`name, selected, size`), dark-theme render |

These require a device or emulator (`connectedDebugAndroidTest`); CI only compiles
them, because the hosted runners have no KVM. The vault happy path can *only* run
here — a JVM has no AndroidKeyStore, which is why the JVM suite asserts the
degradation path instead.

## Known environment notes

The sandbox that produced this repository has 2 vCPU / 2 GB RAM and a network
filesystem at `/home/user`, so local Gradle builds are extremely slow and
occasionally stall. The APK and the test run above were therefore produced by CI.
`app/build.gradle.kts` supports `TIDELINE_BUILD_DIR` to redirect build output to a
local disk, which is how the same build was verified inside the sandbox
(`:app:compileDebugKotlin` green there as well).
