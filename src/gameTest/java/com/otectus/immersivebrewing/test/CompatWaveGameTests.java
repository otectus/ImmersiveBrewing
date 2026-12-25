package com.otectus.immersivebrewing.test;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.api.CatalogPage;
import com.otectus.immersivebrewing.api.ImmersiveBrewingAPI;
import com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity;
import com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.data.BrewingDataLoader;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.data.ReagentProfile;
import com.otectus.immersivebrewing.integration.PotionMods;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.item.KitData;
import com.otectus.immersivebrewing.minigame.preparation.PreparationMode;
import com.otectus.immersivebrewing.network.packet.StationActionC2S;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.potion.EffectPolicies;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.recipe.BrewPlan;
import com.otectus.immersivebrewing.recipe.InfusionRecipe;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.recipe.adapter.RegistryQuery;
import com.otectus.immersivebrewing.registry.ModBlocks;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.registry.ModRecipeTypes;
import com.otectus.immersivebrewing.registry.ModTags;
import com.otectus.immersivebrewing.testing.KettleTender;
import com.otectus.immersivebrewing.testing.MortarTender;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.RACK;
import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.TRAY;

/**
 * Multi-wave compatibility verification for all 1.4.1 extended Forge 1.20.1 potion & alchemy mods,
 * Apothecary + Iron's Spellbooks conditional routes, carrier_storable preservation, fluid filling,
 * and bounded high-count incremental catalog convergence. Every test guards mod checks with {@link ModList}
 * so vanilla runs pass cleanly while wave runs exercise every installed mod.
 */
@GameTestHolder(ImmersiveBrewing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompatWaveGameTests {
    private static boolean loaded(String mod) {
        return ModList.get().isLoaded(mod);
    }

    private static Item item(String id) {
        Item i = BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(id));
        if (i == null || i == Items.AIR) throw new IllegalStateException("missing item " + id);
        return i;
    }

    private static net.minecraft.core.Holder<Potion> potion(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return (key == null ? java.util.Optional.<net.minecraft.core.Holder.Reference<Potion>>empty() : BuiltInRegistries.POTION.getHolder(key))
                .map(h -> (net.minecraft.core.Holder<Potion>) h)
                .orElseThrow(() -> new IllegalStateException("missing potion " + id));
    }

    private static ItemStack bottle(Item container, String potionId) {
        return PotionContents.createItemStack(container, potion(potionId));
    }

    private static boolean expectedKnownConflict(String mod, net.minecraft.world.item.crafting.RecipeHolder<InfusionRecipe> recipe, PlanIndex.Entry entry) {
        if (entry == null || entry.status() != PlanIndex.Status.UNSUPPORTED) return false;
        String path = recipe.id().getPath();
        // Brewing Refined shares AWKWARD + iron/copper ingot with More Potions if co-loaded.
        if ("brewing_notes".equals(mod) && loaded("morepotions") && (path.contains("iron_ingot") || path.contains("copper_ingot"))) {
            return true;
        }
        // Apotheosis registers skull_fragment OR wither_skeleton_skull depending on skull-fragment config toggle.
        if ("apotheosis".equals(mod) && (path.contains("skull_fragment") || path.contains("wither_skeleton_skull"))) {
            return true;
        }
        // Cross-mod vanilla container + AWKWARD + item collisions follow Forge registration order.
        if (path.endsWith("/awkward__golden_apple")) {
            int owners = (loaded("apotheosis") ? 1 : 0) + (loaded("apothecary") ? 1 : 0)
                    + (loaded("brewing_notes") ? 1 : 0) + (loaded("floral_tonics_and_tinctures") ? 1 : 0);
            if (owners >= 2 && entry.reason().startsWith("plan.immersive_brewing.unsupported.result_differs")) return true;
        }
        if (path.endsWith("/awkward__nautilus_shell") && loaded("floral_tonics_and_tinctures") && loaded("eidolon")) {
            return entry.reason().startsWith("plan.immersive_brewing.unsupported.result_differs");
        }
        if (path.endsWith("/awkward__wither_skeleton_skull")) {
            int owners = (loaded("apotheosis") ? 1 : 0) + (loaded("apothecary") ? 1 : 0)
                    + (loaded("floral_tonics_and_tinctures") ? 1 : 0);
            if ((loaded("apotheosis") || owners >= 2)
                    && entry.reason().startsWith("plan.immersive_brewing.unsupported.result_differs")) return true;
        }
        if (path.endsWith("/awkward__gold_ingot") && loaded("cyclic") && loaded("brewing_notes")) {
            return entry.reason().startsWith("plan.immersive_brewing.unsupported.result_differs");
        }
        if (path.endsWith("/slow_falling__fermented_spider_eye") && loaded("apotheosis") && loaded("cyclic")) {
            return entry.reason().startsWith("plan.immersive_brewing.unsupported.result_differs");
        }
        return false;
    }

    // ---- 1. Data & PlanIndex parity for all installed extended mods ----

    @GameTest(template = "empty")
    public static void extendedCompatDataValidatesAndMatchesRegistry(GameTestHelper h) {
        PlanIndex index = PlanIndex.get(h.getLevel().getServer().getRecipeManager());
        BrewingDataLoader.Report report = BrewingDataLoader.lastReport();
        List<String> datapackErrors = report.errors().stream()
                .filter(e -> !e.contains("ib_test"))
                .toList();
        h.assertTrue(datapackErrors.isEmpty(), "unexpected datapack/config errors: " + datapackErrors);

        List<net.minecraft.world.item.crafting.RecipeHolder<InfusionRecipe>> infusions = h.getLevel().getServer().getRecipeManager().getAllRecipesFor(ModRecipeTypes.INFUSION.get());
        List<String> problems = new ArrayList<>();
        Map<String, Integer> activeByMod = new LinkedHashMap<>();
        int checkedPlans = 0;

        for (String mod : PotionMods.EXTENDED_IDS) {
            String prefix = "compat/" + mod + "/";
            List<net.minecraft.world.item.crafting.RecipeHolder<InfusionRecipe>> own = infusions.stream()
                    .filter(r -> r.id().getNamespace().equals(ImmersiveBrewing.MOD_ID) && r.id().getPath().startsWith(prefix))
                    .toList();
            if (!loaded(mod)) {
                if (!own.isEmpty()) problems.add(mod + " absent but loaded " + own.size() + " recipes");
                continue;
            }
            int supported = 0;
            for (net.minecraft.world.item.crafting.RecipeHolder<InfusionRecipe> r : own) {
                PlanIndex.Entry entry = index.entry(r.id());
                if (entry == null || entry.status() == PlanIndex.Status.UNSUPPORTED) {
                    if (!expectedKnownConflict(mod, r, entry)) problems.add(r.id() + " -> " + entry);
                } else {
                    supported++;
                }
            }
            if (!own.isEmpty() && supported == 0) problems.add(mod + " had zero supported plans");
            activeByMod.put(mod, supported);
        }

        // Verify every active extended/cross-mod BrewPlan replays step-by-step against BrewingRecipeRegistry.
        for (net.minecraft.world.item.crafting.RecipeHolder<InfusionRecipe> r : infusions) {
            if (!r.id().getNamespace().equals(ImmersiveBrewing.MOD_ID)) continue;
            String path = r.id().getPath();
            if (!path.startsWith("compat/")) continue;
            PlanIndex.Entry e = index.entry(r.id());
            if (e == null || e.status() == PlanIndex.Status.UNSUPPORTED || e.status() == PlanIndex.Status.EXCLUDED) continue;
            ItemStack input = r.value().input().potion() != null ? r.value().input().stack(null) : r.value().input().stack(Potions.AWKWARD);
            if (input.isEmpty()) continue;
            for (BrewPlan plan : index.plansFrom(input)) {
                boolean touchesThis = plan.steps().stream().anyMatch(s -> s.source().equals(r.id()));
                if (!touchesThis) continue;
                ItemStack state = input.copy();
                for (BrewPlan.Step step : plan.steps()) {
                    ItemStack next = RegistryQuery.query(state.copyWithCount(1), new ItemStack(step.reagent())).output();
                    if (next.isEmpty() || !PotionContentsService.sameCanonical(next, step.after())) {
                        problems.add(r.id() + " mismatch on " + BuiltInRegistries.ITEM.getKey(step.reagent())
                                + ": got " + next + ", expected " + step.after());
                        break;
                    }
                    state = next;
                }
                checkedPlans++;
                break;
            }
        }

        // Apothecary skull pair sanity check when Apotheosis is present.
        if (loaded("apotheosis")) {
            long okSkull = infusions.stream()
                    .filter(r -> r.id().getPath().startsWith("compat/apotheosis/potion/")
                            && (r.id().getPath().contains("skull_fragment") || r.id().getPath().contains("wither_skeleton_skull")))
                    .filter(r -> {
                        PlanIndex.Entry e = index.entry(r.id());
                        return e != null && e.status() != PlanIndex.Status.UNSUPPORTED;
                    }).count();
            h.assertTrue(okSkull >= 1, "expected at least one Apotheosis skull recipe active");
        }

        h.assertTrue(problems.isEmpty(), problems.size() + " extended compat issues, first: " + (problems.isEmpty() ? "" : problems.get(0)));
        if (!activeByMod.isEmpty()) {
            ImmersiveBrewing.LOGGER.info("[compat-wave] active extended plans by mod: {} ({} checked routes)", activeByMod, checkedPlans);
        }
        h.succeed();
    }

    // ---- 2. Effect Scaling vs Instant/Native Policies ----

    @GameTest(template = "empty")
    public static void extendedModEffectsFollowPolicies(GameTestHelper h) {
        BrewingDefinitions defs = BrewingDefinitions.server();
        List<String> problems = new ArrayList<>();
        int checked = 0;

        for (String mod : PotionMods.EXTENDED_IDS) {
            if (!loaded(mod)) continue;
            Set<ResourceLocation> listed = defs.effectPolicies().stream()
                    .filter(p -> p.id().getPath().equals("compat/" + mod) || p.id().getPath().startsWith("compat/" + mod + "/"))
                    .flatMap(p -> p.selector().ids().stream())
                    .collect(java.util.stream.Collectors.toSet());
            Map<net.minecraft.core.Holder<MobEffect>, MobEffectInstance> sample = new HashMap<>();
            Map<net.minecraft.core.Holder<MobEffect>, net.minecraft.core.Holder<Potion>> source = new HashMap<>();
            for (net.minecraft.core.Holder<Potion> p : BuiltInRegistries.POTION.holders().toList()) {
                ResourceLocation pid = p.unwrapKey().map(k -> k.location()).orElse(null);
                if (pid == null || !pid.getNamespace().equals(mod) || p.value().getEffects().size() != 1) continue;
                MobEffectInstance inst = p.value().getEffects().get(0);
                if (inst.getDuration() > 20 && !sample.containsKey(inst.getEffect())) {
                    sample.put(inst.getEffect(), inst);
                    source.put(inst.getEffect(), p);
                }
            }
            for (Map.Entry<net.minecraft.core.Holder<MobEffect>, MobEffectInstance> entry : sample.entrySet()) {
                net.minecraft.core.Holder<MobEffect> effect = entry.getKey();
                ResourceLocation eid = effect.unwrapKey().map(k -> k.location()).orElse(null);
                if (effect.value().isInstantenous()) {
                    if (EffectPolicies.treatment(effect, defs).scales()) problems.add(eid + " is instant but scales");
                    continue;
                }
                if (!listed.contains(eid)) continue;
                boolean scales = EffectPolicies.treatment(effect, defs).scales();
                for (int q : new int[] {0, 100}) {
                    ItemStack drink = PotionContents.createItemStack(Items.POTION, source.get(effect));
                    BrewingMetadata.write(drink, BrewingMetadata.brewed(50, q, q, 0xCAFEEL, UUID.randomUUID(), "WaveTester"));
                    Player mock = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
                    Items.POTION.finishUsingItem(drink, h.getLevel(), mock);
                    MobEffectInstance got = mock.getEffect(effect);
                    int want = scales ? (int) Math.round(entry.getValue().getDuration() * (200 + q) / 250.0) : entry.getValue().getDuration();
                    if (got == null || got.getDuration() != want) {
                        problems.add(eid + " Q=" + q + ": got " + (got == null ? "null" : got.getDuration()) + " want " + want);
                    }
                    if (got != null && got.getAmplifier() != entry.getValue().getAmplifier()) {
                        problems.add(eid + " amplifier mutated at Q=" + q);
                    }
                }
                checked++;
            }
        }
        h.assertTrue(problems.isEmpty(), problems.size() + " effect scaling issues, first: " + (problems.isEmpty() ? "" : problems.get(0)));
        ImmersiveBrewing.LOGGER.info("[compat-wave] verified quality scaling across {} extended mod effects", checked);
        h.succeed();
    }

    // ---- 3. Cross-Mod Conditional: Apothecary + Iron's Spellbooks ----

    @GameTest(template = "empty", timeoutTicks = 1800)
    public static void apothecaryAndIronsSpellbooksConditionalManaRouteBrews(GameTestHelper h) {
        if (!loaded("apothecary") || !loaded("irons_spellbooks")) {
            h.succeed();
            return;
        }
        ResourceLocation recipeId = ImmersiveBrewing.id("compat/apothecary/potion/irons_instant_mana_two__arcane_essence");
        PlanIndex.Entry entry = PlanIndex.get(h.getLevel().getServer().getRecipeManager()).entry(recipeId);
        h.assertTrue(entry != null && entry.status() == PlanIndex.Status.SUPPORTED,
                "Apothecary+Iron's mana_regeneration plan should be SUPPORTED: " + entry);

        ItemStack input = bottle(Items.POTION, "irons_spellbooks:instant_mana_two");
        ItemStack reagent = new ItemStack(item("irons_spellbooks:arcane_essence"));
        ItemStack expected = bottle(Items.POTION, "apothecary:mana_regeneration");
        ItemStack registry = RegistryQuery.query(input.copyWithCount(1), reagent.copyWithCount(1)).output();
        h.assertTrue(PotionContentsService.sameCanonical(registry, expected), "registry matches mana_regeneration");

        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        TestSupport.load(kettle, 0, 1, reagent);
        for (int i = 0; i < 3; i++) kettle.inventory().setStackInSlot(RACK + i, input.copy());
        FakePlayer player = TestSupport.player(h, "ManaBrewer");
        TestSupport.openKettle(player, kettle);
        BrewPlan plan = TestSupport.plan(h, kettle, expected);
        kettle.startBrew(player, plan.key(), 1F, 1F);
        TestSupport.driveKettle(h, player, KettleTender.competent());

        h.succeedWhen(() -> {
            h.assertTrue(kettle.ledger() == null, "still brewing mana_regeneration");
            for (int i = 0; i < 3; i++) {
                ItemStack out = kettle.inventory().getStackInSlot(RACK + i);
                h.assertTrue(PotionContentsService.sameCanonical(out, expected) && BrewingMetadata.read(out).isPresent(),
                        "graded mana_regeneration " + i);
            }
        });
    }

    // ---- 4. Real Brew Spot Checks Across Loaded Forge Brewing Mods ----

    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void loadedPotionModsBrewAndPrepareEndToEnd(GameTestHelper h) {
        record SampleBrew(String mod, String inputPotion, String reagentId, String expectedItem, String outputPotion, boolean graded) {}
        List<SampleBrew> candidates = List.of(
                new SampleBrew("apotheosis", "minecraft:awkward", "minecraft:shulker_shell", "minecraft:potion", "apotheosis:resistance", true),
                new SampleBrew("alexsmobs", "minecraft:awkward", "alexsmobs:cockroach_wing", "minecraft:potion", "alexsmobs:bug_pheromones", true),
                new SampleBrew("alexscaves", "minecraft:awkward", "alexscaves:ferrouslime_ball", "minecraft:potion", "alexscaves:magnetizing", true),
                new SampleBrew("irons_spellbooks", "minecraft:awkward", "irons_spellbooks:arcane_essence", "minecraft:potion", "irons_spellbooks:instant_mana_one", true),
                new SampleBrew("brewing_notes", "minecraft:awkward", "minecraft:glow_berries", "minecraft:potion", "brewing_notes:companion_sight", true),
                new SampleBrew("floral_tonics_and_tinctures", "minecraft:awkward", "minecraft:chorus_flower", "minecraft:potion", "floral_tonics_and_tinctures:levitation_potion", true),
                new SampleBrew("ars_nouveau", "minecraft:awkward", "ars_nouveau:magebloom", "minecraft:potion", "ars_nouveau:spell_damage_potion", true),
                new SampleBrew("autumnity", "minecraft:awkward", "autumnity:snail_goo", "minecraft:potion", "autumnity:extension", true),
                new SampleBrew("upgrade_aquatic", "minecraft:awkward", "minecraft:cocoa_beans", "minecraft:potion", "upgrade_aquatic:restfulness", true),
                new SampleBrew("atmospheric", "minecraft:awkward", "atmospheric:aloe_leaves", "minecraft:potion", "atmospheric:relief", true),
                new SampleBrew("buzzier_bees", "minecraft:awkward", "buzzier_bees:four_leaf_clover", "minecraft:potion", "minecraft:luck", true),
                new SampleBrew("caverns_and_chasms", "minecraft:awkward", "caverns_and_chasms:bejeweled_pearl", "minecraft:potion", "caverns_and_chasms:rewind", true),
                new SampleBrew("the_bumblezone", "minecraft:awkward", "the_bumblezone:bee_soup", "minecraft:potion", "the_bumblezone:neurotoxin", true),
                new SampleBrew("netherdepthsupgrade", "minecraft:awkward", "netherdepthsupgrade:lava_pufferfish", "minecraft:potion", "netherdepthsupgrade:lava_puffer_wither", true),
                new SampleBrew("l2complements", "minecraft:awkward", "l2complements:soul_flame", "minecraft:potion", "l2complements:flame", true),
                new SampleBrew("mythicupgrades", "minecraft:awkward", "mythicupgrades:aquamarine_crystal_shard", "minecraft:potion", "mythicupgrades:ice_shield", true),
                new SampleBrew("undergarden", "minecraft:awkward", "undergarden:blood_globule", "minecraft:potion", "undergarden:brittleness", true),
                new SampleBrew("eidolon", "minecraft:awkward", "eidolon:withered_heart", "minecraft:potion", "eidolon:decay", true),
                new SampleBrew("forbidden_arcanus", "minecraft:water", "forbidden_arcanus:strange_root", "minecraft:potion", "minecraft:awkward", false),
                new SampleBrew("malum", "minecraft:awkward", "malum:rotting_essence", "minecraft:potion", "minecraft:poison", true),
                new SampleBrew("sizeshiftingpotions", "minecraft:strength", "minecraft:red_mushroom", "minecraft:potion", "sizeshiftingpotions:growing", true),
                new SampleBrew("cyclic", "minecraft:awkward", "minecraft:clay", "minecraft:potion", "cyclic:stun", true),
                new SampleBrew("enigmaticlegacy", "minecraft:awkward", "minecraft:ender_eye", "enigmaticlegacy:recall_potion", null, true),
                new SampleBrew("davespotioneering", "minecraft:invisibility", "minecraft:glowstone_dust", "minecraft:potion", "davespotioneering:strong_invisibility", false),
                new SampleBrew("gulliver", "minecraft:awkward", "minecraft:red_mushroom", "minecraft:potion", "gulliver:tiny", true)
        );

        List<BrewersKettleBlockEntity> activeKettles = new ArrayList<>();
        List<ItemStack> expectedOutputs = new ArrayList<>();
        int row = 0;
        for (SampleBrew sample : candidates) {
            if (!loaded(sample.mod()) || sample.expectedItem() == null) continue;
            // Verify custom item & potion exist and match BrewingRecipeRegistry before queuing a Kettle cell.
            Item inItem = Items.POTION;
            ItemStack input = PotionContents.createItemStack(inItem, potion(sample.inputPotion()));
            Item reagentItem = item(sample.reagentId());
            Item outItem = item(sample.expectedItem());
            ItemStack target = sample.outputPotion() != null
                    ? PotionContents.createItemStack(outItem, potion(sample.outputPotion()))
                    : new ItemStack(outItem);
            ItemStack reg = RegistryQuery.query(input.copyWithCount(1), new ItemStack(reagentItem)).output();
            h.assertTrue(!reg.isEmpty() && PotionContentsService.sameCanonical(reg, target),
                    "registry mismatch for wave sample " + sample.mod() + ": got " + reg + ", expected " + target);

            BlockPos kPos = new BlockPos(1 + (row % 4) * 2, 1, 1 + (row / 4) * 2);
            row++;
            h.setBlock(kPos, ModBlocks.BREWERS_KETTLE.get());
            BrewersKettleBlockEntity kettle = (BrewersKettleBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(kPos));
            TestSupport.load(kettle, 0, 1, new ItemStack(reagentItem));
            kettle.inventory().setStackInSlot(RACK, input.copy());
            FakePlayer brewer = TestSupport.player(h, "WaveBrewer_" + sample.mod());
            brewer.setPos(h.absoluteVec(new Vec3(kPos.getX() + 0.5, kPos.getY(), kPos.getZ() + 1.5)));
            TestSupport.openKettle(brewer, kettle);
            BrewPlan plan = kettle.plans().stream()
                    .filter(p -> p.steps().size() == 1
                            && p.steps().get(0).reagent() == reagentItem
                            && PotionContentsService.sameCanonical(p.output(), target))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("no 1-step plan for " + sample.mod() + " using " + sample.reagentId()));
            kettle.startBrew(brewer, plan.key(), 1F, 1F);
            h.assertTrue(kettle.ledger() != null,
                    "failed to start wave brew for " + sample.mod() + " (" + plan.key().serialize() + "): " + TestSupport.messages(brewer));
            TestSupport.driveKettle(h, brewer, KettleTender.competent());
            activeKettles.add(kettle);
            expectedOutputs.add(target);
        }

        if (activeKettles.isEmpty()) {
            h.succeed();
            return;
        }

        h.succeedWhen(() -> {
            for (int i = 0; i < activeKettles.size(); i++) {
                BrewersKettleBlockEntity k = activeKettles.get(i);
                h.assertTrue(k.ledger() == null, "waiting on brew #" + i);
                ItemStack out = k.inventory().getStackInSlot(RACK);
                h.assertTrue(PotionContentsService.sameCanonical(out, expectedOutputs.get(i)) && BrewingMetadata.read(out).isPresent(),
                        "wave brew #" + i + " failed: got " + out + " tag=" + TestSupport.customTag(out)
                                + " meta=" + BrewingMetadata.read(out).isPresent()
                                + " expected " + expectedOutputs.get(i) + " expTag=" + TestSupport.customTag(expectedOutputs.get(i))
                                + " kettle=" + TestSupport.describe(k));
            }
        });
    }

    // ---- 5. Carrier Storable, Rack Separation, Fluid Cap & Custom-Station Boundaries ----

    @GameTest(template = "empty")
    public static void carrierStorableAndFluidInterfacesPreserveMetadataAndBoundaries(GameTestHelper h) {
        List<String> candidateItems = List.of(
                "apotheosis:potion_charm",
                "irons_spellbooks:evasion_elixir",
                "floral_tonics_and_tinctures:tonic",
                "floral_tonics_and_tinctures:tincture",
                "reliquary:potion",
                "reliquary:splash_potion",
                "ars_nouveau:potion_flask",
                "botania:flask",
                "botania:vial",
                "botania:incense_stick",
                "bloodmagic:alchemy_flask",
                "thermal:potion_infuser",
                "thermal:potion_quiver",
                "potionbundles:potion_bundle",
                "potionbundles:splash_potion_bundle",
                "forbidden_arcanus:aureal_bottle",
                "enigmaticlegacy:recall_potion",
                "enigmaticlegacy:common_potion",
                "herbalbrews:flask",
                "hexalia:brew_of_daybloom",
                "elixirum:agile_elixir",
                "alchemistry:caffeine",
                "shulespotions:small_potion_bottle",
                "shulespotions:throwable_potion_bottle"
        );

        // 1.21: tag membership is read from the item's registry holder.
        List<ItemStack> loadedSamples = new ArrayList<>();
        for (String id : candidateItems) {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (!BuiltInRegistries.ITEM.containsKey(rl)) continue;
            Item item = BuiltInRegistries.ITEM.get(rl);
            h.assertTrue(item.builtInRegistryHolder().is(ModTags.CARRIER_STORABLE), id + " should be in #immersive_brewing:carrier_storable");
            ItemStack a = new ItemStack(item);
            TestSupport.editCustomTag(a, t -> t.putString("ib_test_marker", "alpha"));
            ItemStack b = new ItemStack(item);
            TestSupport.editCustomTag(b, t -> t.putString("ib_test_marker", "beta"));
            loadedSamples.add(a);

            // Carrier accepts distinct custom-NBT instances separately without merging.
            ItemStack carrier = CarrierGameTests.carrier(a.copy(), b.copy());
            List<ItemStack> contents = CarrierContents.read(carrier);
            h.assertTrue(ItemStack.matches(contents.get(0), a) && ItemStack.matches(contents.get(1), b),
                    "Batch Carrier preserved distinct foreign NBT for " + id);
        }

        // Apothecary Rack stores loaded carrier_storable samples with exact NBT & non-merging packing.
        if (!loadedSamples.isEmpty()) {
            h.setBlock(TestSupport.STATION, ModBlocks.APOTHECARY_RACK.get());
            ApothecaryRackBlockEntity rack = (ApothecaryRackBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(TestSupport.STATION));
            ItemStack carrier = CarrierGameTests.carrier();
            int n = Math.min(loadedSamples.size(), ApothecaryRackBlockEntity.SLOTS);
            for (int i = 0; i < n; i++) rack.inventory().setStackInSlot(i, loadedSamples.get(i).copy());
            int packed = rack.packInto(carrier);
            h.assertTrue(packed == n && CarrierContents.count(carrier) == n, "Rack packed all " + n + " storable items into Carrier");
        }

        // Verify fluid handler 250 mB water bottle filling works cleanly alongside Thermal / Create / Hexerei.
        BlockPos kettlePos = new BlockPos(6, 1, 6);
        h.setBlock(kettlePos, ModBlocks.BREWERS_KETTLE.get());
        BrewersKettleBlockEntity kettle = (BrewersKettleBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(kettlePos));
        kettle.inventory().setStackInSlot(RACK, new ItemStack(Items.GLASS_BOTTLE));
        IFluidHandler fluidHandler = TestSupport.present(TestSupport.fluids(kettle, Direction.UP));
        int filled = fluidHandler.fill(new FluidStack(Fluids.WATER, 250), IFluidHandler.FluidAction.EXECUTE);
        h.assertTrue(filled == 250 && TestSupport.potion(kettle.inventory().getStackInSlot(RACK)) == Potions.WATER,
                "250 mB water fluid transfer filled Glass Bottle cleanly (filled=" + filled + ")");
        h.succeed();
    }

    // ---- 6. Bounded Catalog Budget Stress Check ----

    @GameTest(template = "empty")
    public static void highCountCatalogDiscoveryConvergesWithinPerCallBudget(GameTestHelper h) {
        var server = h.getLevel().getServer();
        ItemStack water = TestSupport.water();
        CatalogPage page = null;
        for (int step = 0; step < 600; step++) {
            page = ImmersiveBrewingAPI.catalog(server, water, 3, "", 0, 16);
            h.assertTrue(page.plans().size() <= 24, "page size bounded to 24");
            if (!page.incomplete()) break;
        }
        h.assertTrue(page != null && page.plans().size() > 0, "catalog returned valid plans within budget");
        ImmersiveBrewing.LOGGER.info("[compat-wave] catalog convergence check: knownMatches={}, incomplete={}, budgetLimited={}",
                page.knownMatches(), page.incomplete(), page.budgetLimited());
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void shulesPotionsSingleDoseBoundariesEffectsAndHerbsWork(GameTestHelper h) {
        BrewingDefinitions defs = BrewingDefinitions.server();
        if (!loaded("shulespotions")) {
            h.assertTrue(defs.reagentProfiles().stream().noneMatch(p -> p.id().getPath().startsWith("compat/shulespotions/")),
                    "absent shulespotions loads zero reagent profiles");
            h.assertTrue(defs.effectPolicies().stream().noneMatch(p -> p.id().getPath().equals("compat/shulespotions")),
                    "absent shulespotions loads zero effect policies");
            h.succeed();
            return;
        }
        // Single-dose 250 mB bottles preserve full StoredFluid NBT in Carrier and Rack, whereas multi-dose & barrel items are rejected.
        for (String okId : List.of("shulespotions:small_potion_bottle", "shulespotions:throwable_potion_bottle")) {
            ItemStack single = new ItemStack(item(okId));
            net.minecraft.nbt.CompoundTag fluid = new net.minecraft.nbt.CompoundTag();
            fluid.putString("FluidName", "shulespotions:potion_liquid");
            fluid.putInt("Amount", 250);
            TestSupport.editCustomTag(single, t -> t.put("StoredFluid", fluid));
            h.assertTrue(CarrierContents.accepts(single), okId + " (250 mB single-dose) must be carrier-storable");
        }
        for (String multiId : List.of("shulespotions:large_potion_bottle", "shulespotions:big_potion_bottle", "shulespotions:potion_barrel")) {
            ItemStack multi = new ItemStack(item(multiId));
            h.assertTrue(!CarrierContents.accepts(multi), multiId + " (multi-dose/placeable) must be rejected by Carrier");
        }

        // Finite buff effects scale duration, while instant and internal status effects remain unscaled.
        for (String scaledId : List.of("craft_master", "frost_walk", "fly", "leech")) {
            net.minecraft.world.effect.MobEffect eff = BuiltInRegistries.MOB_EFFECT.get(
                    ResourceLocation.fromNamespaceAndPath("shulespotions", scaledId));
            h.assertTrue(eff != null && com.otectus.immersivebrewing.potion.EffectPolicies.treatment(eff, defs).scales(),
                    "shulespotions:" + scaledId + " scales duration");
        }
        for (String unscaledId : List.of("cloning", "comeback", "swap", "instability", "potion_migraine", "potion_splashed", "decapitated")) {
            net.minecraft.world.effect.MobEffect eff = BuiltInRegistries.MOB_EFFECT.get(
                    ResourceLocation.fromNamespaceAndPath("shulespotions", unscaledId));
            h.assertTrue(eff != null && !com.otectus.immersivebrewing.potion.EffectPolicies.treatment(eff, defs).scales(),
                    "shulespotions:" + unscaledId + " must stay unscaled metadata_only");
        }

        // Mortar prepares Shule's custom reagents cleanly via conditional reagent profile.
        Item mandrake = item("shulespotions:mandrake_seed");
        h.assertTrue(defs.reagentProfile(mandrake, null, null) != null, "shulespotions:mandrake_seed has active reagent profile");
        BlockPos at = new BlockPos(1, 1, 1);
        com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity mortar = TestSupport.mortar(h, at);
        mortar.inventory().setStackInSlot(com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity.INPUT, new ItemStack(mandrake, 2));
        FakePlayer player = TestSupport.player(h, "ShuleHerbalist");
        player.setPos(h.absoluteVec(new Vec3(2.5, 1, 2.5)));
        TestSupport.openMortar(player, mortar);
        mortar.start(player, com.otectus.immersivebrewing.network.packet.StationActionC2S.withAssist(1, 1, 1));
        h.assertTrue(mortar.ledger() != null, "Mortar prepares shulespotions:mandrake_seed");
        TestSupport.driveMortar(h, player, com.otectus.immersivebrewing.testing.MortarTender.competent());
        h.succeedWhen(() -> {
            h.assertTrue(mortar.ledger() == null, "still grinding mandrake_seed");
            boolean foundKit = false;
            for (int i = 0; i < com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity.OUTPUT_SIZE; i++) {
                ItemStack s = mortar.inventory().getStackInSlot(com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity.OUTPUT + i);
                if (s.is(com.otectus.immersivebrewing.registry.ModItems.PREPARED_REAGENT_KIT.get())
                        && com.otectus.immersivebrewing.item.KitData.read(s).map(k -> k.source().is(mandrake)).orElse(false)) {
                    foundKit = true;
                }
            }
            h.assertTrue(foundKit, "produced prepared reagent kit for shulespotions:mandrake_seed");
        });
    }

    private CompatWaveGameTests() {}
}
