# 00 — Ciclo di Lavoro DOE Standard (GR Manager)

## Obiettivo
Definire il flusso operativo standard per ogni intervento su **GR Manager**, garantendo tracciabilità, ripetibilità tramite script Python e aggiornamento continuo delle direttive.

## Input
- Richiesta dell'utente o segnalazione di bug.
- Direttive esistenti in `directives/`.
- Eventuali variabili locali in `.env` (non committate).

## Strumenti in `execution/`
- `execution/README.md` — Indice aggiornato degli script disponibili.
- `execution/verify_android_build.py` — *(pianificato)* Verifica build Android/Gradle e salvataggio log in `.tmp/`.

## Flusso Operativo
1. **Lettura SOP**: leggi le direttive pertinenti in `directives/` prima di pianificare o modificare file.
2. **Controllo strumenti**: verifica in `execution/` se esiste già uno script adatto al compito.
3. **Modifica codice**: applica le modifiche al codice sorgente o alle risorse.
4. **Esecuzione deterministica**: lancia gli script in `execution/` nell'ordine previsto, salvando tutti i file intermedi (log di build, dump diagnostici, report) esclusivamente in `.tmp/`.
5. **Loop di Auto-correzione**: in caso di errore, analizza stack trace e log in `.tmp/`, correggi codice/script, riesegui fino al successo. Chiedi conferma all'utente prima di azioni distruttive o a pagamento.
6. **Aggiornamento SOP**: documenta nelle direttive pertinenti eventuali nuovi vincoli, errori comuni o casi limite scoperti.

## Output / Deliverable
- Codice sorgente pulito e testato nel repository `NewtonH725/GR-Manager`.
- Direttive aggiornate in `directives/`.
- Nessun file temporaneo o segreto committato.

## Casi Limite & Note Apprese
- Non committare mai `.tmp/` o `.env`.
- Non riscrivere manualmente procedure già automatizzate in `execution/`.
