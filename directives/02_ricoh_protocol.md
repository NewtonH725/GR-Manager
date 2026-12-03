# 02 — Protocollo Ricoh (GR Manager)

## Obiettivo
Definire le specifiche di comunicazione Wi-Fi HTTP REST (`http://192.168.0.1`) e USB-C OTG MTP per Ricoh GR III / GR IIIx.

## Input
- Connessione Wi-Fi diretta tramite `WifiNetworkSpecifier` (`TRANSPORT_WIFI`, senza `NET_CAPABILITY_INTERNET`, timeout `connect=8s`, `read=30s`).
- Connessione USB-C OTG tramite `UsbManager` + `MtpDevice` (VID `9723` / `0x25fb`, fallback classe `6/1/1`).

## Strumenti in `execution/`
- `execution/verify_android_build.py` — Verifica compilazione e unit test `RicohParserTest`.

## Output / Deliverable
- **Wi-Fi HTTP REST (`RicohHttpTransport`)**:
  - `GET /v1/ping` e `GET /v1/props` (modello, firmware, batteria, array `storages`).
  - `GET /v1/photos?storage={storageName}` (con fallback senza query param): raggruppamento coppie `.JPG` + `.DNG` per `basename` e ordinamento decrescente per data.
  - Miniature `?size=thumb`, anteprime `?size=view`, originali full in streaming chunked, info `/v1/photos/{dir}/{file}/info`.
  - Foto prenotate: `GET /v1/transfers` (e fallback flag `reserved`/`transfer`), con logging in `SessionLogBuffer` per payload inattesi.
  - Spegnimento camera: `POST /v1/device/finish` a fine coda se `autoPowerOff` è attivo.
  - **WebSocket Live (`RicohEventSocket`)**: `ws://192.168.0.1/v1/changes` con backoff esponenziale (`1s`, `2s`, `5s`) per `BatteryUpdated`, `PhotoCaptured` (tether auto-import) e `StorageChanged`.
  - **Live View & Scatto Remoto (`MjpegStreamReader`, `RemoteShootScreen`)**: `GET /v1/liveview` (fallback `GET /v1/display` su HTTP 404), `POST /v1/lens/focus` (`pos=x,y`) e `POST /v1/camera/shoot` (`af=on/off`). Il flusso MJPEG si chiude in `ON_STOP` / uscita e si sospende durante i download in tether.
- **USB-C OTG (`UsbMtpTransport`)**:
  - `getStorageIds()` + `MtpStorageInfo` per distinguere SD vs Memoria Interna, `getThumbnail(handle)`, `importFile(handle, pfd)` e chiusura sicura in `finally`.

## Casi Limite & Note Apprese
- `network_security_config.xml` abilita il traffico cleartext HTTP esclusivamente per `192.168.0.1`.
