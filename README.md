# utilityMario

App Android con piccole utility. La prima trascrive i vocali di WhatsApp sul telefono e mostra il testo in una notifica.

Bozza del 30 dicembre 2026.

## Punti fermi

- Da ferma non deve consumare quasi nulla.
- Audio e testi non escono dal telefono. Internet serve solo per scaricare il modello.
- Ogni utility è un modulo separato, spento finché non lo attivi.

## Scelte tecniche

| Cosa | Scelta |
|---|---|
| Repo | `marioleonardo/utilityMario`, pubblica |
| ID app | `io.github.marioleonardo.utilitymario` |
| App | Kotlin + Compose |
| Android | 11 o superiore, solo `arm64` |
| Trascrizione | TinyASR (Rust) via JNI |
| Modello | `en-es-it-pt` + Silero VAD, 34 MB da scaricare |
| Licenza | 0BSD per il nostro codice |

TinyASR e i modelli restano Apache 2.0, Silero VAD MIT. I testi vanno nella schermata "Licenze".

TinyASR va preso dal commit bloccato, non da crates.io: la 0.1.0 pubblicata lì è ancora GPL.

## Come funziona

1. Arriva un vocale e l'app si sveglia.
2. Aspetta che WhatsApp finisca di scaricare il file `.opus`.
3. Lo converte in PCM, carica il modello e trascrive.
4. Mostra la notifica col testo e libera la memoria.

I vocali stanno di solito in `Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes`.

TinyASR vuole una lingua sola per vocale: per ora si sceglie nell'app. Più avanti si può riconoscere con `tinylid` (circa 4 MB in più).

## Modalità di ascolto

Si scelgono dai settings.

| Modalità | Pro | Contro |
|---|---|---|
| Notifiche (predefinita) | Consumo quasi zero, sa chi ha scritto | Servono le notifiche di WhatsApp accese |
| File (`FileObserver`) | Va anche con le notifiche spente | Notifica fissa, niente mittente |
| Recupero periodico | Prende i vocali sfuggiti | Il testo arriva in ritardo |

Il recupero (15 minuti, 1 ora o mai) si può abbinare alla modalità Notifiche.

## Modello

Un pulsante che cambia con lo stato:

- **Non presente:** "Scarica modello", oppure "Importa da file"
- **In download:** avanzamento e "Annulla"
- **Installato:** spazio occupato e "Cancella modello", con conferma

Il download parte solo se lo premi, di base in Wi-Fi, e il file viene verificato con hash. Senza modello l'app smette di ascoltare. Le trascrizioni restano, e i vocali arrivati nel frattempo si riprendono con "Recupera".

## Permessi

- Accesso alle notifiche, per la modalità Notifiche
- Accesso a tutti i file, per leggere i vocali
- Invio di notifiche
- Internet, solo per il modello
- Servizio in primo piano, solo per la modalità File

## Tappe

### 1. Prova tecnica
- [x] TinyASR compilato per Android
- [x] Un `.opus` vero trascritto sul Pixel 8 Pro
- [ ] Tempo e RAM misurati

Se qualità o velocità non convincono, ci fermiamo qui.

### 2. Vocali
- [x] Pulsante scarica/cancella modello
- [ ] Modalità Notifiche
- [ ] Notifica col testo e schermata di lettura

### 3. Settings
- [ ] Modalità File e recupero periodico
- [ ] Cronologia cancellabile
- [ ] Opzione "solo in carica"

### 4. Batteria
- [ ] Una notte a riposo per ogni modalità
- [ ] Nessun wakelock o lavoro inatteso da fermo

### 5. Rilascio
- [ ] Revisione di sicurezza e permessi
- [ ] CI e tag `v0.1.0`
- [ ] Richiesta a F-Droid

## F-Droid

- Tutto compilato dai sorgenti, Rust compreso. Nessun `.so` nella repo.
- Niente Firebase o Google Play Services.
- Niente "WhatsApp" nel nome o nell'icona.
- Le regole sui download parlano solo di eseguibili. Per il modello chiediamo comunque conferma all'utente.

## Rischi

- **WhatsApp cambia** cartella o testo delle notifiche: percorso modificabile e recupero periodico.
- **Notifica assente** con chat silenziata o aperta: ci pensa il recupero.
- **Mittente scambiato** se arrivano vocali da più chat nello stesso minuto, o se ne mandi uno tu: notifica e file si abbinano per orario.
- **Vocale non scaricato:** l'app non può trascriverlo.
- **Qualità sui vocali veri:** da misurare nella tappa 1.
- **TinyASR è giovane** (0.1.0): versione bloccata su un commit preciso.

## Compilare

Servono Rust con il target `aarch64-linux-android`, JDK 21, Android SDK 37.2 e NDK 29.0.14206865.

```bash
./gradlew assembleDebug
```

## Pubblicare

Da Actions → Release → "Run workflow": crea il tag e la release con l'APK. Per ora la firma è quella di debug, diversa a ogni build: per aggiornare bisogna disinstallare la versione precedente.
