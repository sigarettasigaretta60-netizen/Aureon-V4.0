# Aureon – mod per Minecraft 1.20.1 (Forge 47)

## Compilare e installare
1. Installa il JDK 17.
2. Scarica l'**MDK** di Forge 1.20.1 da files.minecraftforge.net ed estrailo.
3. Cancella la cartella `src` dell'MDK e copia al suo posto quella di questo zip.
4. In `gradle.properties` imposta `mod_id=aureon` e `mod_group_id=com.example.aureon`.
5. Da terminale nella cartella: `gradlew build` (Windows) o `./gradlew build`.
6. Copia il jar da `build/libs` nella cartella `mods` (sia sul server sia sui client).
   Per provare senza installare: `gradlew runClient`.

## Uso
- Poteri: **Siringa solare** (tasto destro tenuto premuto); **Siringa di annullamento** li toglie.
  In alternativa `/aureon true` e `/aureon false` (serve OP).
- Z, X, C, V, B, N: mosse. Z si tiene premuto per caricare, il raggio (X in ultimate) si tiene premuto.
- **O**: menu di configurazione in gioco (tutti lo vedono, solo gli OP salvano).
- Volo: doppio salto; scatto in volo per la velocità supersonica.
- Tasti modificabili in Opzioni > Comandi > Aureon.

## Voce "I can do more"
Metti il tuo file in `src/main/resources/assets/aureon/sounds/i_can_do_more.ogg`
(OGG Vorbis, **mono**, altrimenti non si sente in posizione) e ricompila. Va bene anche un resource pack
con lo stesso percorso. Senza il file l'ultimate è muta e il log mostra un avviso.

## Struttura
    src/main/java/com/example/aureon/
      Aureon.java        registrazione e suoni
      Cfg.java           valori configurabili
      Hero.java          stato del giocatore, vita, sincronizzazione
      Abilities.java     tutte le mosse
      Destruction.java   crateri e detriti
      Fx.java            particelle, suoni, scosse
      ServerEvents.java  passive, immunità, Eclissi, comando
      Net.java           pacchetti
      client/            tasti, HUD, menu, aura
    src/main/resources/  mods.toml, lingue, suoni, texture

La configurazione è salvata in `saves/<mondo>/serverconfig/aureon-server.toml`
(su server: `world/serverconfig/`).

## Note
- Protezioni: i crateri rispettano spawn protetto e mod che annullano la rottura dei blocchi.
  Casse, ossidiana, bedrock e liquidi non si toccano. I detriti spariscono quando atterrano.
- L'immunità ai proiettili copre quelli normali; armi di altre mod con danni "a colpo diretto" potrebbero passare.
- I boss non si possono afferrare né lanciare. Il Rip afferra i giocatori solo sotto il 40% di vita.
- `/kill` e la caduta nel vuoto uccidono sempre, senza Eclissi.

## Creazione delle siringhe (banco da lavoro)
La ricetta compare nel libro delle ricette appena raccogli una bottiglia di vetro.

    Siringa solare                Siringa di annullamento
    [  ] [polvere blaze] [  ]     [  ] [occhio di ragno fermentato] [  ]
    [glowstone] [bottiglia] [glowstone]   [ametista] [bottiglia] [ametista]
    [  ] [lingotto d'oro] [  ]    [  ] [lingotto di ferro] [  ]

L'annullamento non funziona sull'Eclissi: quella si sconfigge solo morendo.

## Mosse 4.0
**Forma solare** (con la tuta di Aureon)
- Z: Pugno solare (Shift+Z combo) · V: Telecinesi (invariati)
- X: Lancia solare · in ultimate Colonna di sole (tieni premuto, max 7,44 s)
- C: Lame solari · in ultimate Pioggia di stelle · Shift+C cataclisma (ultimate, 70% di barra)
- B: Scatto cometa · in ultimate Sole in miniatura

**Eclissi**
- Z: trasforma in ombra · X: oscurità (dura 1 minuto, poi svanisce)
- C: Mani d'ombra · V: Catene d'ombra · B: Falce dell'eclissi
