# Registering an Alternate Ingredient Without a Native Brewing Recipe

In Immersive Brewing, **reagent configuration is separate from potion chemistry**:

- A server config mapping (`reagents.mappings`) or datapack `reagent_profile` teaches the **Apothecary's Mortar** how to grind an item and tells the **Brewer's Kettle** how its reaction behaves **when a valid brewing step uses that item**.
- It never fabricates potions. Every Kettle step must still resolve against a real transformation (for the built-in `immersive_brewing:forge_registry` adapter, an entry in Forge's `BrewingRecipeRegistry` on `1.20.1` or NeoForge's `PotionBrewing` via `RegisterBrewingRecipesEvent` on `1.21.1`), keeping native winners, costs, and crafting remainders intact.

Below is the complete end-to-end workflow for adding a pack-specific alternate ingredient that has no vanilla or modded brewing recipe yet (for example, `example_pack:silver_petal` brewing **Awkward Potion -> Speed**).

---

## Step 1 — Register a Real Brewing Recipe

Minecraft does **not** load vanilla brewing transformations from plain JSON datapacks on its own. Choose the option matching your loader:

### Option A: Companion/Pack Mod on Forge `1.20.1` (`FMLCommonSetupEvent`)
```java
event.enqueueWork(() -> {
    Ingredient input = PartialNBTIngredient.of(
            PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.AWKWARD).getTag(),
            Items.POTION);
    Ingredient ingredient = Ingredient.of(MyItems.SILVER_PETAL.get());
    ItemStack output = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.SWIFTNESS);
    BrewingRecipeRegistry.addRecipe(new BrewingRecipe(input, ingredient, output));
});
```
If the ingredient has a crafting remainder (such as a bucket or bottle returned via `getCraftingRemainingItem`), `BrewingRecipeRegistry` / `ForgeRegistryAdapter` preserves it automatically in the Kettle's remainder slot.

### Option B: Companion/Pack Mod on NeoForge `1.21.1` (`RegisterBrewingRecipesEvent`)
```java
// Subscribe on NeoForge.EVENT_BUS:
event.getBuilder().addRecipe(new IBrewingRecipe() {
    @Override
    public boolean isInput(ItemStack input) {
        return input.is(Items.POTION)
                && input.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY)
                        .is(Potions.AWKWARD);
    }

    @Override
    public boolean isIngredient(ItemStack ingredient) {
        return ingredient.is(MyItems.SILVER_PETAL.get());
    }

    @Override
    public ItemStack getOutput(ItemStack input, ItemStack ingredient) {
        return isInput(input) && isIngredient(ingredient)
                ? PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS)
                : ItemStack.EMPTY;
    }
});
```

### Option C: CraftTweaker / Recipe Provider Mod (`1.20.1` Forge)
```zenscript
// scripts/silver_petal_brewing.zs
brewing.addRecipe(<item:minecraft:potion>.withTag({Potion: "minecraft:awkward"}), <item:example_pack:silver_petal>, <item:minecraft:potion>.withTag({Potion: "minecraft:swiftness"}));
```
*(Or register the same recipe via KubeJS brewing events on your target loader.)*

> **Note on native winners:** If another mod already registered an earlier brewing recipe for the exact same `(input, ingredient)` pair, the registry keeps the first registered match—your companion plan should target an unused `(input, ingredient)` pair or adjust registration order intentionally.

---

## Step 2 — Ship a Matching `immersive_brewing:infusion` Plan (Optional for Catalog)

Simple `IBrewingRecipe` / `PotionBrewing` entries work contextually from the Kettle tray right away, or you can add a datapack plan in `data/example_pack/recipes/infusion/silver_petal_swiftness.json` (`1.20.1`) or `data/example_pack/recipe/infusion/silver_petal_swiftness.json` (`1.21.1`) so the full multi-step route (`Water -> Nether Wart -> Silver Petal`) appears in the Brewer's Notebook catalog:

```json
{
  "type": "immersive_brewing:infusion",
  "schema_version": 1,
  "adapter": "immersive_brewing:forge_registry",
  "input": { "item": "minecraft:potion", "potion": "minecraft:awkward", "match": "canonical" },
  "steps": [
    { "reagent": { "item": "example_pack:silver_petal" }, "phase": "infuse", "role": "effect" }
  ],
  "expected_output": { "item": "minecraft:potion", "potion": "minecraft:swiftness" },
  "batch": { "max_servings": 6, "servings_per_reagent": 3 }
}
```

---

## Step 3 — Assign the Reagent's Mortar & Kettle Behavior

In `<world>/serverconfig/immersive_brewing-server.toml`:

```toml
[reagents]
	mappings = ["example_pack:silver_petal = example_alchemy:gentle_eddies, fibrous"]
```

*(You can replace `example_alchemy:gentle_eddies` with any built-in preset like `light_foam`, `dense_sediment`, etc.)*

---

## Step 4 — Reload & Verify

Run:
1. `/reload`
2. `/immersivebrewing report` — confirms `0` errors and that the infusion plan is `SUPPORTED`.
3. `/immersivebrewing profile example_pack:silver_petal` — confirms `fibrous` Mortar preparation and `example_alchemy:gentle_eddies` reaction resolution via `serverconfig:reagents.mappings[0]`.
4. Hold an Awkward Potion and run `/immersivebrewing recipe` (or click the Bottle + Silver Petal into an idle Kettle) — confirms the Kettle shows the route, preserves any ingredient remainder, and brews Swiftness with full Extraction + Control quality.
