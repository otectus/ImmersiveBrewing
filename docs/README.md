# Immersive Brewing Documentation (1.5.0 · Forge 1.20.1 & NeoForge 1.21.1)

## For players

Read these in order when starting out; each page stands on its own as a reference afterwards.

| Page | What it covers |
| --- | --- |
| [Getting started](GETTING_STARTED.md) | Forge `1.20.1` & NeoForge `1.21.1` requirements, station & item crafting recipes, working-view controls (`]`, `Alt + E`, `F8`), First 10 Minutes walkthrough, advancements |
| [Stations and hands-on brewing](STATIONS_AND_BREWING.md) | Working view mechanics, Apothecary's Mortar (including `1.21.1` Tricky Trials reagents), Brewer's Kettle 13 reaction families & posture, Container Finishing, Alembic, no-room recovery |
| [Quality, potency, and storage](QUALITY_AND_STORAGE.md) | Extraction/Control math, effect & drink-speed scaling, lineages, potion labeling, Apothecary Rack preview/restock, Batch Carrier loadouts & Curios |
| [Notebook, Ponder, JEI, and automation](NOTEBOOK_AND_HELPERS.md) | Brewer's Notebook reference & workspace, free Practice (timeout/retry/tips), Ponder scenes, JEI/EMI/Jade/TOP/WTHIT behavior, sided hoppers, fluids, comparators |
| [FAQ and troubleshooting](FAQ.md) | Troubleshooting stuck/sealed/no-room/sync-failed states, Recovery Batches, quality rules, Ponder parity, viewer limits, legacy 1.1 batch resumes, bug reports |

## For server owners and pack makers

| Page | What it covers |
| --- | --- |
| [Commands](COMMANDS.md) | `/immersivebrewing` public practice commands and operator inspection, coverage audit, session sealing, and recovery commands |
| [Configuration](CONFIGURATION.md) | Server, client, and common TOML file locations, live vs. snapshot Apply codes, cleric trade toggles, all 109 config keys, and named presets |
| [Compatibility](COMPATIBILITY.md) | Forge `1.20.1` & NeoForge `1.21.1` libraries, Protocol 10 sync, sister mods & Curios, 37 built-in potion-mod modules (`1,412` origin-aware files), Brewing Stand modes, mixins |
| [Pack authors](PACK_AUTHORS.md) | Datapack & resource-pack schemas (`1.20.1` & `1.21.1`, including `kettle_outputs` non-potion item outputs), inline JSON examples, legacy family fallback, authored rigs, and 1.5.0 upgrade notes |

## Reference

| Page | What it covers |
| --- | --- |
| [Java & Modder API](API.md) | Public API v1 registration (`BrewingAdapter`, `IEffectQualityHandler`), incremental catalog queries, Forge & NeoForge events, and NBT / `ModDataComponents` metadata |
