# Manifesto Operativo dell'Agente — GR Manager (Architettura DOE)

Questo documento è la guida fissa per ogni sessione Antigravity su **GR Manager**. Codifica l'architettura **DOE (Directives – Orchestration – Execution)** a 3 livelli per separare la conoscenza operativa, il ragionamento dell'agente e l'esecuzione deterministica.

---

## Architettura DOE a 3 Livelli

### Livello 1 — Direttive (`directives/`)
- **Natura**: Standard Operating Procedures (SOP) in Markdown scritte in linguaggio naturale chiaro.
- **Struttura**: ogni direttiva definisce *Obiettivo*, *Input*, *Strumenti in `execution/`*, *Output / Deliverable* e *Casi Limite & Note Apprese*.
- **Regola di conservazione**: sono documenti vivi. Vanno preservate e aggiornate con vincoli scoperti, limiti API, errori comuni e tempistiche, ma **non vanno mai sovrascritte o eliminate arbitrariamente** senza motivo esplicito.

### Livello 2 — Orchestrazione (Agente Antigravity)
- **Ruolo**: decisionale e di instradamento intelligente.
- **Flusso**: prima di agire, l'agente legge le direttive pertinenti in `directives/`, verifica quali script esistono già in `execution/`, li esegue nell'ordine corretto, gestisce gli errori e aggiorna le direttive con quanto appreso.
- **Divieto di lavoro manuale**: l'agente non esegue manualmente compiti ripetitivi o deterministici che spettano agli script Python in `execution/`.

### Livello 3 — Esecuzione (`execution/`)
- **Natura**: script Python deterministici, affidabili, veloci, testabili e ben commentati.
- **Responsabilità**: build check, validazione manifest, esecuzione test, parsing diagnostico, gestione release e automazioni.
- **Segreti e configurazione**: le variabili d'ambiente e i segreti (es. path keystore, token GitHub) risiedono esclusivamente in `.env` (mai committato). Vedi `.env.example` per lo schema.

---

## I 3 Principi Operativi

1. **Controlla prima gli strumenti disponibili**
   - Verifica sempre `execution/` secondo la direttiva pertinente prima di scrivere un nuovo script o eseguire comandi ad-hoc.

2. **Loop di Auto-correzione quando qualcosa si rompe**
   - Leggi errore e stack trace → correggi codice o script → ritesta lo strumento finché passa → aggiorna la direttiva in `directives/` con il nuovo flusso e i casi limite scoperti.
   - **Chiedi sempre conferma all'utente** prima di azioni distruttive o che consumano token/crediti a pagamento.

3. **Separazione Deliverable vs Intermedi**
   - **Deliverable**: codice sorgente nel repository GitHub `NewtonH725/GR-Manager` e APK firmati pubblicati su GitHub Releases.
   - **Intermedi**: tutti i file temporanei di elaborazione (log di build, dump diagnostici, report temporanei) vanno salvati in `.tmp/`, mai committati e sempre rigenerabili.
