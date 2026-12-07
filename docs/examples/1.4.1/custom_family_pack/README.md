# Example Custom Reaction Family Pack (`example_alchemy:gentle_eddies`)

This self-contained datapack defines one custom Kettle reaction family, `example_alchemy:gentle_eddies`, using only vanilla-compatible built-in visual fallbacks (`floating_motes`, `#5AB89C` tint, English display name and written cue). Clients need **no extra resource pack or mod** to join and brew with it.

## Install & Test in 4 Steps

1. Copy `custom_family_pack/` into `<world>/datapacks/custom_family_pack/`.
2. Copy `../serverconfig/immersive_brewing-server.toml` into `<world>/serverconfig/immersive_brewing-server.toml` (or add `"minecraft:sugar = example_alchemy:gentle_eddies, immersive_brewing:sugar, override=true"` to `[reagents].mappings`).
3. Run `/reload` on an already-running server (or start/load the world).
4. Run:
   - `/immersivebrewing report` to verify `0` datapack/config errors and confirm the family count increased.
   - `/immersivebrewing profile minecraft:sugar` to confirm `serverconfig:reagents.mappings[0] [operator override]` resolves to `example_alchemy:gentle_eddies ("Gentle Eddies")`.
   - Brew **Water -> Nether Wart -> Sugar** in a Brewer's Kettle to observe the **Gentle Eddies** surface cue (`"Soft slow eddies lift best near the surface with calm heat."`) and turquoise-green accent tint.
