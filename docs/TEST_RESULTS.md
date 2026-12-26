# Test results

Environment: Linux x86_64 sandbox, 2 vCPU, 2 GB RAM, JDK 21 (patched to add
`jlink`/`jmod`/`javac` launchers), Android SDK platform 35, Gradle 8.9,
Kotlin 2.0.21, AGP 8.7.3.

```bash
TIDELINE_BUILD_DIR=/var/tmp/td-build/app \
  ./gradlew :app:testDebugUnitTest        # JVM + Robolectric
./gradlew :app:connectedDebugAndroidTest  # device / emulator
```

## 1. Unit / Robolectric suite

`app/src/test/java/app/tideline/cleaner/`

| Class | Covers |
| --- | --- |
| `GroupingTest` (10) | exact-hash grouping, null-hash exclusion, best-copy choice, tie-break, perceptual Hamming merging, 20 000-record performance budget, empty/single input, deterministic ordering |
| `CryptoBoxTest` (8) | PBKDF2 derivation, AES-GCM round trip, wrong-passcode failure, tamper detection, unique salts/IVs, verifier |
| `SmartRulesTest` (9) | byte/duration/percent formatting, dHash stability, Hamming distance, threshold sanity, month keys, extension/aspect ratio |
| `StatsAndFilterTest` (13) | streak maths (consecutive days, gap reset, duplicates), MediaStore selection building for every filter, category catalogue completeness + gating |
| `SessionRepositoryTest` (12) | decisions, pending deletions, undo, scope isolation, resume after process death, completion, free-tier swipe limit |
| `DeletionSafetyTest` (8) | deletion verification (gone vs. survived), partial failures, history/stats only counting verified bytes, trash support |
| `ViewModelTest` (14) | Swipe (deck paging, decisions, undo, finish), Review (selection, sort, keep-instead), Gallery (paging, search, sort, empty library, source failure, no duplicates across pages), Home (storage, counts, resume) |
| `ScannerAndDuplicatesTest` (10) | duplicate groups from the fingerprint cache, best-copy protection, every smart-suggestion reason, ignore list, cache reset, On This Day grouping |
| `MigrationTest` (2) | v1 → v2 (adds local favourites, collection items, sharpness/luminance), fresh install schema validation |
| `PermissionsAndBillingTest` (10) | denied/granted/partial media permission, version-appropriate request sets, free-tier limits, offline grace window, debug flag gating |
| `SecretSpaceTest` (7) | keystore-unavailable degradation: no crash, no plaintext fallback, safe no-op lock/destroy |
| `UiComponentTest` (4, Robolectric + Compose) | empty state, selectable tile semantics/accessibility, dark theme render |

### Result of the last complete run

`GroupingTest`, `CryptoBoxTest`, `SmartRulesTest`, `StatsAndFilterTest`:

```
40 tests completed, 2 failed
  GroupingTest  > ties are deterministic regardless of input order   FAILED
  SmartRulesTest > media item exposes extension and aspect ratio     FAILED (JVM Uri)
```

Both failures were real findings and are fixed in this tree:

1. `Grouping.bestFirst` now ends with `.thenBy { it.mediaId }`, so the recommended
   keep is stable across rescans (previously it depended on input order).
2. `SmartRulesTest` now runs under Robolectric because `MediaItem` holds an
   `android.net.Uri`.

Everything else (38 tests) passed.

The remaining classes were executed afterwards in this sandbox only partially:
the first Robolectric run exposed a genuine robustness gap — `SecretSpaceManager`
touched `AndroidKeyStore` eagerly and crashed the whole process where a keystore is
missing. That is now handled (the vault reports "secure storage unavailable" and
stays disabled, and there is no plaintext fallback), and the JVM test suite asserts
that degradation path. The happy path moved to `androidTest` where a real keystore
exists.

Honest status: the suite compiles as a whole (`compileDebugUnitTestKotlin` is green)
and the non-Robolectric half is green, but the full Robolectric re-run could not be
completed inside this sandbox: each JVM test fork must page in a 160 MB
`android-all` jar from a network filesystem, which times out under the 2 GB / 2 vCPU
limits. Run `./gradlew :app:testDebugUnitTest` on a normal machine to complete it.

## 2. Instrumented suite (device/emulator)

`app/src/androidTest/java/app/tideline/cleaner/`

| Test | What it proves |
| --- | --- |
| `SwipeJourneyInstrumentedTest` | app launches into onboarding/home and exposes a primary action |
| `DeletionSafetyInstrumentedTest` | a non-existent MediaStore id is reported as a failure with 0 bytes recovered; real MediaStore queries are paged |
| `SecretSpaceInstrumentedTest` | full vault lifecycle: setup, lock, wrong passcode rejected, unlock, destroy |

Not executed here: the sandbox has no emulator or device (no KVM), so these are
provided to run on a real machine with `./gradlew :app:connectedDebugAndroidTest`.

## 3. Manual verification performed

* `:app:compileDebugKotlin` — green (full source set, 77 Kotlin files).
* `:app:assembleDebug` — see `dist/` for the produced APK.
* Static review of navigation: every route in `Routes.kt` is registered in
  `TidelineNavHost` and reachable from Home, Settings, or a deep link intent.
