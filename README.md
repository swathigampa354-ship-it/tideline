# Tideline — photo & video cleanup for Android

Tideline helps you clear space on your phone by reviewing your own gallery, month by
month and category by category, one swipe at a time. Everything is local: no account,
no upload, no server.

> Ten-second summary: swipe **right = keep**, **left = mark for deletion**, tap the
> card to **undo**. Nothing is deleted until you reach the review screen, see exactly
> what is about to go, and confirm in the system dialog.

---

## 1. What is in the box

| Area | Status |
| --- | --- |
| Swipe review (keep / delete / undo / favourite / share / more) | Implemented |
| Review + confirm + MediaStore deletion + result screen | Implemented |
| Duplicate scanner (exact SHA-256 + perceptual dHash, LSH + union-find) | Implemented |
| Similar-photo grouping (Hamming distance on dHash) | Implemented |
| Smart cleanup suggestions (blurry, dark, screenshots, old large video, …) | Implemented |
| Categories (screenshots, GIF, RAW, burst, panorama, slow-mo, messaging, …) | Implemented |
| Month / year / album browsing, On This Day, favourites, archive | Implemented |
| Streaks, weekly/monthly stats, milestones, history | Implemented |
| Secret Space vault (passcode + biometrics, encrypted at rest, FLAG_SECURE) | Implemented |
| Play Billing (monthly / yearly / lifetime, restore, offline grace) | Implemented, needs a real Play account + SKUs |
| Widgets, reminders, dark mode, dynamic colour, landscape | Implemented |
| Tests | 103 JVM/Robolectric tests (all green) + 13 instrumented tests |

Screens (34): splash, onboarding (5 steps), notification permission, media permission,
permission help, home, month selector, month review, swipe, photo preview, video
preview, review, result, albums, folder, duplicates, similar, large files, screenshots,
blurry, On This Day, favourites, archive, history, storage, Secret setup, Secret unlock,
Secret gallery, subscription, restore purchases, settings, privacy, terms, help/FAQ,
support, error/recovery.

---

## 2. Build it

Requirements: JDK 17+ (`JDK 21` used here), Android SDK with platform 35 and
build-tools 35, Gradle 8.9 (wrapper included).

```bash
cd tideline
echo "sdk.dir=$ANDROID_SDK_ROOT" > local.properties
./gradlew :app:assembleDebug        # -> app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest    # JVM + Robolectric tests
./gradlew :app:lintDebug            # Android lint
```

Release build (needs your own keystore):

```bash
./gradlew :app:assembleRelease     # R8 + resource shrinking, unsigned or signed by your config
```

### Billing configuration

Product IDs are **not** hard-coded. Put them in `billing.properties`:

```properties
sku.monthly=tideline_premium_monthly
sku.yearly=tideline_premium_yearly
sku.lifetime=tideline_premium_lifetime
```

Anything unresolved falls back to the same names, which are the IDs used by the
`debug` build for license-testing. Without a Play Billing connection the paywall
shows "store unavailable" and **never** grants premium — there is no simulated
purchase path in release builds.

---

## 3. How the safety model works

1. Swiping only writes a decision row (`decisions` table) — no file system call.
2. The review screen lists every pending deletion with size and count.
3. `MediaStore.createDeleteRequest` (API 30+) shows the **system** confirmation
   dialog; on API 26–29 the app uses its own confirmation, then
   `MediaStore.createTrashRequest` where available.
4. After deletion the app **re-queries every id** and only counts bytes that are
   provably gone. Items that survived are listed as failures, stay in the pending
   list, and are never counted as recovered space (`DeletionService.verifyDeletion`,
   covered by `DeletionSafetyTest`).
5. Duplicate groups pre-select the *best* copy (highest resolution, then largest,
   then oldest) and that copy is protected; an unconfirmed group is never deleted.

---

## 4. Privacy

* No network permissions are used for media. There is no analytics SDK, no crash
  reporter and no login.
* The Secret Space key is derived from your passcode with PBKDF2-HMAC-SHA256;
  files are AES-GCM encrypted inside `filesDir/vault`, metadata is encrypted in the
  database, and sensitive screens set `FLAG_SECURE` (no screenshots, no recents
  thumbnail).
* A lost passcode cannot be recovered — that is the point of the design and the UI
  says so before you enable the vault.

---

## 5. Known limitations

| Limitation | Why | What the app does |
| --- | --- | --- |
| Google Photos **cloud** items cannot be deleted | Android/Photos API restriction | Only on-device MediaStore items are listed; the permission screen explains this |
| Deletion on API 26–29 has no Trash | Platform | App confirms explicitly and warns the delete is permanent |
| `MEDIA_VIDEO`/`MEDIA_IMAGES` granularity | Android 13+ | Requested per type; partial access (Android 14) is detected and *"Select more photos"* guidance is shown |
| Vault requires a working keystore | `EncryptedSharedPreferences` | If the keystore is unusable the vault reports "secure storage unavailable" and stays disabled instead of falling back to plaintext |
| Play Billing | Needs a signed build + Play account | Paywall degrades to "store unavailable"; cached entitlement survives 7 days offline |
| Blur/darkness detection is heuristic | Cheap on-device Laplacian variance + luminance | Suggestions are only *suggestions*, each with an explanation and an "ignore" action |
| Widgets | App widget host varies by launcher | Three widgets; the "continue" widget degrades to opening Home |
| Robolectric cannot run the vault happy path | The JVM has no AndroidKeyStore | Covered by instrumented tests on a device |

---

## 6. Test results

```
./gradlew :app:testDebugUnitTest  ->  103 tests, 0 failures
```

Full breakdown, per-class coverage and the bugs the suite caught:
[`docs/TEST_RESULTS.md`](docs/TEST_RESULTS.md).

## 6b. Downloads

* Pre-built debug APK: [`dist/Tideline-1.0.0-debug.apk`](dist/Tideline-1.0.0-debug.apk)
  (also attached to the [v1.0.0 release](https://github.com/swathigampa354-ship-it/tideline/releases/tag/v1.0.0))
* Install: `adb install -r dist/Tideline-1.0.0-debug.apk`
* CI builds and tests every push: [`.github/workflows/android.yml`](.github/workflows/android.yml)

---

## 7. Architecture

```
app/src/main/java/app/tideline/cleaner/
├── core/                Formatters, Hashing, BitmapSampler, AppGraph (manual DI)
├── data/
│   ├── media/           MediaSource interface + MediaStoreDataSource + MediaFilter
│   ├── local/db/        Room: decisions, sessions, history, fingerprints, stats…
│   ├── local/prefs/     DataStore-backed AppPreferences
│   ├── duplicates/      Grouping (exact + perceptual LSH/union-find), repository
│   ├── deletion/        DeletionService (verify), DeletionCoordinator (history/stats)
│   ├── scan/            WorkManager ScanWorker + ScanStatusBus
│   ├── smart/           SuggestionEngine (blur, dark, screenshots, large, chat…)
│   ├── session/         SessionRepository — resume, undo, limits
│   ├── secret/          CryptoBox + SecretSpaceManager (vault)
│   ├── billing/         BillingRepository + EntitlementRepository
│   └── stats/           streaks, milestones, weekly/monthly rollups
├── notifications/       reminder scheduling
├── widget/              three app widgets
└── ui/                  theme, components, navigation, 34 screens, ViewModels
```

MVVM with coroutines/Flow, Room for persistence, DataStore for preferences, Coil for
images, Media3 ExoPlayer for video, WorkManager for background scanning, BiometricPrompt
for the vault, Play Billing 7 for entitlements. All dependencies are wired through a
single `AppGraph` (constructor injection), which is also how tests inject a fake
`MediaSource`.

---

## 8. Next steps

1. Run `:app:assembleRelease` with a real keystore and upload to an internal-testing
   track to exercise real Play Billing SKUs.
2. Add TensorFlow Lite image labelling to make "similar" and "best copy" smarter.
3. Back up stats + vault verifier with Android Auto Backup exclusions reviewed.
4. Optional cloud-free video trimming before deletion for very large videos.
