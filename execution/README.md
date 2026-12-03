# `execution/` — Script Deterministici DOE

Questa directory contiene gli script Python (Livello 3 dell'architettura DOE) responsabili di operazioni deterministiche, ripetibili e testabili per **GR Manager**.

## Indice degli Script

| Script | Stato | Descrizione | Direttiva di riferimento |
| :--- | :--- | :--- | :--- |
| `verify_android_build.py` | Attivo | Esegue `:app:assembleDebug :app:lintDebug :app:testDebugUnitTest`, salva i log in `.tmp/build_verification.log` e verifica l'assenza di permessi di localizzazione nel manifest mergiato. | `directives/00_doe_workflow.md`, `directives/01_architecture.md` |
| `prepare_release.py` | Attivo | Verifica `versionName`/`versionCode`, richiama `verify_android_build.py` (saltabile con `--dry-run`) e genera `.tmp/release_notes_vX.Y.Z.md`. | `directives/03_release_workflow.md` |

## Convenzioni
- Tutti i file temporanei, log e report generati dagli script devono essere scritti in `.tmp/`.
- I segreti e i path locali vanno letti da `.env` (mai hardcoded, mai committati).
