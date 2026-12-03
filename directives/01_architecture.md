# 01 — Architettura Applicativa (GR Manager)

## Obiettivo
Documentare l'architettura Android 100% Pure Kotlin di **GR Manager** (`com.grmanager`, `minSdk = 31`, `targetSdk = 35`, `compileSdk = 35`, AGP `9.4.1`, Kotlin `2.2.10`, Compose BOM `2026.02.01`, zero NDK/CMake).

## Input
- Requisiti funzionali e UI Material 3 Expressive Dark (`#111214`, `#1C1E21`, accent `#F59E0B`).
- Credenziali Wi-Fi e soglia High ISO persistite in DataStore (`CredentialsStore`).

## Strumenti in `execution/`
- `execution/verify_android_build.py` — Esegue `:app:assembleDebug :app:lintDebug :app:testDebugUnitTest`, salva il log in `.tmp/build_verification.log` e verifica l'assenza di `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` nel manifest mergiato.

## Output / Deliverable
- **Trasporto** (`transport/`): interfaccia `GrTransport`, `WifiNetworkConnector` (solo `OkHttpClient.socketFactory(network.socketFactory)`, vietato `bindProcessToNetwork`), `RicohHttpTransport`, `UsbMtpTransport`.
- **Sessione** (`session/`): `CameraSessionController` con FSM (`Disconnected`, `Connecting`, `Connected`, `Transferring`, `Error`) e I/O serializzato su `Dispatchers.IO.limitedParallelism(1)`; `CameraSessionService` (`foregroundServiceType="connectedDevice"`).
- **Storage** (`storage/`): `ThumbDiskCache` (64 MiB LRU), `JpegLocalResizer` (2048px, qualità 90%, EXIF preservati), `MediaStoreSaver` (scrittura atomica `IS_PENDING = 1 -> 0`, smistamento `.DNG` con `ISO >= highIsoThreshold` in `Pictures/GRManager/HighISO`), `LightroomHandoff` (`com.adobe.lrmobile`).
- **Diagnostica** (`diagnostics/`): `SessionLogBuffer` (500 righe, `exportForAntigravity()`).
- **UI** (`ui/`): `ConnectScreen`, `GalleryScreen`, `ViewerScreen` (pinch-to-zoom 4x, doppio tap 1:1/fit, `RgbHistogramCanvas` su `Dispatchers.Default`, strip EXIF), `SettingsLogSheet`, `LogViewerDialog`.
- **Geotagging Offline** (`geo/`): `GpxParser` (`XmlPullParser` nativo + ricerca binaria $O(\log n)$ e interpolazione lineare), `GeoTagger` (EXIF su `.JPG`), `XmpSidecarWriter` (sidecar `<basename>.xmp` Adobe-compatibile per `.DNG`).

## Casi Limite & Note Apprese
- **Scoped Storage Android 12+**: `MediaStore.Images` in `Pictures/` non consente file `.xmp`. Quando un `.DNG` ha coordinate GPX, viene salvato insieme al sidecar `.xmp` nella cartella SAF configurata (`ACTION_OPEN_DOCUMENT_TREE` + `takePersistableUriPermission`) oppure in `MediaStore.Downloads` (`Download/GRManager`), così Lightroom rileva sempre il sidecar.
- Su `minSdk = 31`, usare `IntentCompat.getParcelableExtra(intent, key, UsbDevice::class.java)` invece di `intent.getParcelableExtra(key, Class)` (introdotto in API 33) per evitare errori Lint `NewApi`.
- Nessun permesso di localizzazione nel Manifest: `WifiNetworkSpecifier` con `NET_CAPABILITY_INTERNET` rimossa non richiede `ACCESS_FINE_LOCATION`.
