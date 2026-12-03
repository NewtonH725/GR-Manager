# 03 — Workflow di Release (GR Manager)

## Obiettivo
Standardizzare la verifica pre-release, la compilazione e la pubblicazione degli APK su GitHub Releases (`NewtonH725/GR-Manager`).

## Input
- Codice sorgente verificato su `main`.
- Tag Git `v*` per triggerare `.github/workflows/release.yml`.

## Strumenti in `execution/`
- `execution/verify_android_build.py` — Verifica obbligatoria pre-release (`assembleDebug`, `lintDebug`, `testDebugUnitTest`, controllo manifest).
- `execution/prepare_release.py` — Verifica `versionName`/`versionCode`, esegue `verify_android_build.py` e genera `.tmp/release_notes_vX.Y.Z.md` (supporta `--dry-run`).

## Output / Deliverable
- APK firmati pubblicati su GitHub Releases (`NewtonH725/GR-Manager`).
- Log di verifica salvati in `.tmp/build_verification.log`.

## Casi Limite & Note Apprese
- `BuildConfig.VERSION_NAME` e `BuildConfig.VERSION_CODE` sono esposti tramite `buildFeatures { buildConfig = true }` in `app/build.gradle.kts` e mostrati in `SettingsLogSheet` + `SessionLogBuffer.exportForAntigravity()`.
- `GitHubUpdater` interroga `https://api.github.com/repos/NewtonH725/GR-Manager/releases/latest` ad ogni cold start (`checkOnStartupOnce()`) su un `OkHttpClient` isolato (mai legato al `socketFactory` Wi-Fi camera), confronta `tag_name` con `BuildConfig.VERSION_NAME` via SemVer e mostra `UpdateDialog` con download in streaming in `cacheDir/updates/` e installazione tramite `FileProvider` (`REQUEST_INSTALL_PACKAGES`).
