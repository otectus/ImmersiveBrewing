package com.otectus.immersivebrewing.test;

import com.google.gson.JsonParser;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.batch.JobLedger;
import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.KettleSetupService;
import com.otectus.immersivebrewing.config.BrewingMode;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.data.BrewProfile;
import com.otectus.immersivebrewing.data.BrewingDataLoader;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.data.Exclusions;
import com.otectus.immersivebrewing.data.ProfileSelector;
import com.otectus.immersivebrewing.data.ReagentProfile;
import com.otectus.immersivebrewing.data.Selector;
import com.otectus.immersivebrewing.item.KitData;
import com.otectus.immersivebrewing.item.RecoveryBatchItem;
import com.otectus.immersivebrewing.minigame.preparation.PreparationMode;
import com.otectus.immersivebrewing.network.packet.DefinitionsSyncS2C;
import com.otectus.immersivebrewing.network.packet.StationActionC2S;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.recipe.BrewPlan;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.registry.ModBlocks;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.testing.KettleTender;
import com.otectus.immersivebrewing.testing.MortarTender;
import com.otectus.immersivebrewing.workshop.KettleProcess;
import com.otectus.immersivebrewing.workshop.ReactionFamily;
import com.otectus.immersivebrewing.workshop.ReactionFamilyDefinition;
import com.otectus.immersivebrewing.workshop.WorkshopProfiles;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.brewing.IBrewingRecipe;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.BYPRODUCT;
import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.RACK;
import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.TRAY;
import static com.otectus.immersivebrewing.test.TestSupport.STATION;

/**
 * 1.4.1 Extensibility & Compatibility Contract GameTests:
 * server-config reagent mappings, precedence/overrides, compat toggles, alternate-ingredient registration,
 * custom reaction family divergence/settling, atomic reload, batch family snapshotting, missing-recipe recovery,
 * legacy v1/v2 process migration, and client/server definition sync & disconnect reset.
 */
@GameTestHolder(ImmersiveBrewing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class Extensibility141GameTests {
    private static volatile boolean testAltRecipeActive = false;
    private static volatile boolean testCompetingRecipeActive = false;
    private static volatile boolean testRecipesRegistered = false;

    /**
     * NeoForge builds each server's brewing registry from RegisterBrewingRecipesEvent, so the gated recipes are registered
     * there (GameTestMod) and switched on by the flags; this only checks the registration happened.
     */
    private static void ensureTestRecipesRegistered() {
        if (!testRecipesRegistered) throw new IllegalStateException("test brewing recipes were not registered");
    }

    static void registerTestRecipes(net.minecraft.world.item.alchemy.PotionBrewing.Builder builder) {
        testRecipesRegistered = true;
        // Gated alternate ingredient recipe: Awkward + Honey Bottle -> Swiftness (returns glass_bottle remainder).
        builder.addRecipe(new IBrewingRecipe() {
            @Override
            public boolean isInput(ItemStack input) {
                return testAltRecipeActive && input.is(Items.POTION) && TestSupport.potion(input) == Potions.AWKWARD;
            }

            @Override
            public boolean isIngredient(ItemStack ingredient) {
                return testAltRecipeActive && ingredient.is(Items.HONEY_BOTTLE);
            }

            @Override
            public ItemStack getOutput(ItemStack input, ItemStack ingredient) {
                return isInput(input) && isIngredient(ingredient)
                        ? PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS)
                        : ItemStack.EMPTY;
            }
        });
        // Gated competing late recipe for Awkward + Sugar -> Regeneration; native Sugar -> Swiftness must stay winner.
        builder.addRecipe(new IBrewingRecipe() {
            @Override
            public boolean isInput(ItemStack input) {
                return testCompetingRecipeActive && input.is(Items.POTION) && TestSupport.potion(input) == Potions.AWKWARD;
            }

            @Override
            public boolean isIngredient(ItemStack ingredient) {
                return testCompetingRecipeActive && ingredient.is(Items.SUGAR);
            }

            @Override
            public ItemStack getOutput(ItemStack input, ItemStack ingredient) {
                return isInput(input) && isIngredient(ingredient)
                        ? PotionContents.createItemStack(Items.POTION, Potions.REGENERATION)
                        : ItemStack.EMPTY;
            }
        });
    }

    private static void restoreAll(ServerLevel level) {
        testAltRecipeActive = false;
        testCompetingRecipeActive = false;
        ServerConfig.BREWING_MODE.set(BrewingMode.COEXIST);
        ServerConfig.clearTestReagentsOverride();
        BrewingDataLoader.applyServerConfig();
        PlanIndex.invalidate();
    }

    @BeforeBatch(batch = "ext_141_config_grind")
    public static void beforeConfigGrind(ServerLevel level) {
        restoreAll(level);
    }

    @AfterBatch(batch = "ext_141_config_grind")
    public static void afterConfigGrind(ServerLevel level) {
        restoreAll(level);
    }

    @BeforeBatch(batch = "ext_141_config_precedence")
    public static void beforeConfigPrecedence(ServerLevel level) {
        restoreAll(level);
    }

    @AfterBatch(batch = "ext_141_config_precedence")
    public static void afterConfigPrecedence(ServerLevel level) {
        restoreAll(level);
    }

    @BeforeBatch(batch = "ext_141_reload")
    public static void beforeReload(ServerLevel level) {
        restoreAll(level);
    }

    @AfterBatch(batch = "ext_141_reload")
    public static void afterReload(ServerLevel level) {
        restoreAll(level);
    }

    @BeforeBatch(batch = "ext_141_alt")
    public static void beforeAlt(ServerLevel level) {
        restoreAll(level);
        ensureTestRecipesRegistered();
    }

    @AfterBatch(batch = "ext_141_alt")
    public static void afterAlt(ServerLevel level) {
        restoreAll(level);
    }

    @BeforeBatch(batch = "ext_141_snapshot")
    public static void beforeSnapshot(ServerLevel level) {
        restoreAll(level);
    }

    @AfterBatch(batch = "ext_141_snapshot")
    public static void afterSnapshot(ServerLevel level) {
        restoreAll(level);
    }

    @BeforeBatch(batch = "ext_141_recovery")
    public static void beforeRecovery(ServerLevel level) {
        restoreAll(level);
        ensureTestRecipesRegistered();
    }

    @AfterBatch(batch = "ext_141_recovery")
    public static void afterRecovery(ServerLevel level) {
        restoreAll(level);
    }

    // ---- 1. ServerConfig mappings + Mortar grinding + diagnostics ----

    @GameTest(template = "empty", batch = "ext_141_config_grind", timeoutTicks = 1600)
    public static void serverConfigMappingsAndMortarGrindWork(GameTestHelper h) {
        ServerConfig.setTestReagentsOverride(List.of(
                "minecraft:amethyst_shard = immersive_brewing:arcane_resonance, crystalline",
                "#minecraft:small_flowers = dark_whorls, immersive_brewing:sugar, cooling=0.09, sensitivity=1.25",
                "missingmod:no_such_item = generic, soft"
        ), null, null, false);
        BrewingDataLoader.applyServerConfig();

        BrewingDefinitions defs = BrewingDefinitions.server();
        BrewingDataLoader.Report report = BrewingDataLoader.lastReport();
        h.assertTrue(report.errors().stream().anyMatch(e -> e.contains("reagents.mappings[2]") && e.contains("missingmod:no_such_item")),
                "invalid mapping names its exact index and item: " + report.errors());

        ProfileSelector.Choice<ReagentProfile> shard = defs.reagentProfile(Items.AMETHYST_SHARD, null, null);
        h.assertTrue(shard != null && shard.layer() == Selector.Layer.ID
                        && "serverconfig:reagents.mappings[0]".equals(shard.value().provenance())
                        && shard.value().preparation() != null
                        && shard.value().preparation().mode() == PreparationMode.CRYSTALLINE,
                "exact item mapping resolved via id layer: " + shard);
        var shardBrew = WorkshopProfiles.brewing(shard.value().reaction().profile(), defs).value();
        h.assertTrue(shardBrew.familyId().equals(ResourceLocation.tryParse("immersive_brewing:arcane_resonance")),
                "custom reaction family assigned cleanly: " + shardBrew.familyId());

        ProfileSelector.Choice<ReagentProfile> flower = defs.reagentProfile(Items.POPPY, null, null);
        h.assertTrue(flower != null && flower.layer() == Selector.Layer.TAG
                        && Math.abs(flower.value().reaction().additionCooling() - 0.09) < 1e-6
                        && Math.abs(flower.value().reaction().sensitivity() - 1.25) < 1e-6,
                "#tag mapping reused sugar prep with tuned cooling/sensitivity");

        BlockPos at = new BlockPos(1, 1, 1);
        ApothecaryMortarBlockEntity mortar = TestSupport.mortar(h, at);
        mortar.inventory().setStackInSlot(ApothecaryMortarBlockEntity.INPUT, new ItemStack(Items.AMETHYST_SHARD, 2));
        FakePlayer player = TestSupport.player(h, "ConfigGrinder");
        player.setPos(h.absoluteVec(new Vec3(2.5, 1, 2.5)));
        TestSupport.openMortar(player, mortar);
        mortar.start(player, StationActionC2S.withAssist(1, 1, 1));
        h.assertTrue(mortar.ledger() != null, "Mortar accepted config-mapped amethyst shard");
        TestSupport.driveMortar(h, player, MortarTender.competent());
        h.succeedWhen(() -> {
            h.assertTrue(mortar.ledger() == null, "still grinding");
            ItemStack kit = ItemStack.EMPTY;
            for (int i = 0; i < ApothecaryMortarBlockEntity.OUTPUT_SIZE; i++) {
                ItemStack s = mortar.inventory().getStackInSlot(ApothecaryMortarBlockEntity.OUTPUT + i);
                if (s.is(ModItems.PREPARED_REAGENT_KIT.get())) kit = s;
            }
            KitData data = KitData.read(kit).orElseThrow(() -> new IllegalStateException("expected kit"));
            h.assertTrue(data.source().is(Items.AMETHYST_SHARD)
                            && data.profile().equals(ImmersiveBrewing.id("serverconfig/mapping_0")),
                    "Mortar issued kit under serverconfig mapping profile: " + data.profile());
        });
    }

    @GameTest(template = "empty", batch = "ext_141_config_precedence", timeoutTicks = 200)
    public static void configPrecedenceOverridesCompatTogglesAndEmptyParity(GameTestHelper h) {
        h.startSequence().thenIdle(5).thenExecute(() -> {
            // 1. Empty config produces zero synthetic serverconfig profiles and leaves shipped sugar intact.
            ServerConfig.setTestReagentsOverride(List.of(), true, List.of());
            BrewingDataLoader.applyServerConfig();
            BrewingDefinitions emptyDefs = BrewingDefinitions.server();
            h.assertTrue(emptyDefs.reagentProfiles().stream().noneMatch(p -> p.id().getPath().startsWith("serverconfig/")),
                    "empty config adds zero synthetic profiles");
            ProfileSelector.Choice<ReagentProfile> baseSugar = emptyDefs.reagentProfile(Items.SUGAR, null, null);
            h.assertTrue(baseSugar != null && baseSugar.id().equals(ImmersiveBrewing.id("sugar")), "default sugar profile active");

            // 2. Non-override tag vs datapack exact item (ID beats TAG), plus override=true beats datapack ID.
            ServerConfig.setTestReagentsOverride(List.of(
                    "#minecraft:wool = light_foam, soft, priority=5000",
                    "minecraft:sugar = immersive_brewing:viscous_ichor, crystalline, override=true"
            ), null, null);
            BrewingDataLoader.applyServerConfig();
            BrewingDefinitions defs = BrewingDefinitions.server();

            ProfileSelector.Choice<ReagentProfile> sugarChoice = defs.reagentProfile(Items.SUGAR, null, null);
            h.assertTrue(sugarChoice != null && sugarChoice.value().operatorOverride()
                            && sugarChoice.id().equals(ImmersiveBrewing.id("serverconfig/mapping_1")),
                    "override=true cleanly overrides built-in sugar profile: " + sugarChoice);

            // Toggle off built-in compat without breaking ib_test user pack or config mappings.
            ServerConfig.setTestReagentsOverride(List.of(
                    "#minecraft:wool = light_foam, soft, priority=5000",
                    "minecraft:sugar = immersive_brewing:viscous_ichor, crystalline, override=true"
            ), false, null);
            BrewingDataLoader.applyServerConfig();
            BrewingDefinitions noCompat = BrewingDefinitions.server();
            h.assertTrue(noCompat.reagentProfiles().stream().noneMatch(p -> p.id().getPath().startsWith("compat/")),
                    "enableBuiltInCompat=false disables all compat/ profiles");
            h.assertTrue(noCompat.reagentProfile(Items.RABBIT_HIDE, null, null) != null,
                    "user-authored ib_test pack remains usable with built-in compat off");
            h.assertTrue(noCompat.reagentProfile(Items.SUGAR, null, null).id().equals(ImmersiveBrewing.id("serverconfig/mapping_1")),
                    "serverconfig mappings remain active with built-in compat off");

            ServerConfig.setTestReagentsOverride(List.of("minecraft:sugar = immersive_brewing:viscous_ichor, crystalline, override=true"),
                    true, List.of("apothecary"));
            BrewingDataLoader.applyServerConfig();
            BrewingDefinitions noApoth = BrewingDefinitions.server();
            h.assertTrue(noApoth.reagentProfiles().stream().noneMatch(p -> p.id().getPath().startsWith("compat/apothecary/")),
                    "disabledCompatMods skips apothecary compat without disabling user pack");
            h.assertTrue(noApoth.reagentProfile(Items.RABBIT_HIDE, null, null) != null,
                    "user-authored ib_test pack remains active alongside disabledCompatMods");
        }).thenSucceed();
    }

    // ---- 2. Alternate ingredient recipe + Remainder + Native Winner + Stand mode ----

    @GameTest(template = "empty", batch = "ext_141_alt", timeoutTicks = 1800)
    public static void alternateIngredientWithNativeRecipePreservesRemainderAndWinner(GameTestHelper h) {
        testAltRecipeActive = true;
        testCompetingRecipeActive = true;
        ServerConfig.setTestReagentsOverride(List.of("minecraft:honey_bottle = immersive_brewing:arcane_resonance, liquid"), null, null);
        BrewingDataLoader.applyServerConfig();
        PlanIndex.invalidate();

        ItemStack awkward = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
        ItemStack swiftness = PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS);

        // The Kettle follows whatever the brewing stand itself makes. NeoForge's PotionBrewing.mix consults registered
        // IBrewingRecipes before its vanilla mixes (Forge registers vanilla first, where Swiftness stays the winner), so here the
        // late competing Regeneration recipe wins for the stand and therefore for the Kettle.
        ItemStack winner = TestSupport.brewOutput(awkward.copy(), new ItemStack(Items.SUGAR));
        ItemStack standMakes = h.getLevel().potionBrewing().mix(new ItemStack(Items.SUGAR), awkward.copy());
        h.assertTrue(PotionContentsService.sameCanonical(winner, standMakes)
                        && PotionContentsService.sameCanonical(winner, PotionContents.createItemStack(Items.POTION, Potions.REGENERATION)),
                "the registry winner is the brewing stand's own (Regeneration on NeoForge): " + winner);

        // Verify REPLACE_COVERED stops a brewing stand for covered Awkward + Honey Bottle, while COEXIST allows it.
        ServerConfig.BREWING_MODE.set(BrewingMode.REPLACE_COVERED);
        BlockPos standPos = new BlockPos(7, 1, 4);
        h.setBlock(standPos, Blocks.BREWING_STAND);
        BrewingStandBlockEntity stand = (BrewingStandBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(standPos));
        stand.setItem(0, awkward.copy());
        stand.setItem(3, new ItemStack(Items.HONEY_BOTTLE));
        stand.setItem(4, new ItemStack(Items.BLAZE_POWDER));
        for (int t = 0; t < 10; t++) {
            BrewingStandBlockEntity.serverTick(h.getLevel(), h.absolutePos(standPos), stand.getBlockState(), stand);
        }
        h.assertTrue(stand.getItem(3).is(Items.HONEY_BOTTLE), "REPLACE_COVERED leaves covered alternate reagent unspent");
        ServerConfig.BREWING_MODE.set(BrewingMode.COEXIST);

        // Prepare Honey Bottle at Mortar -> Prepared Reagent Kit, then brew 1 bottle at Kettle and verify Swiftness + glass_bottle remainder.
        ApothecaryMortarBlockEntity mortar = TestSupport.mortar(h, new BlockPos(1, 1, 1));
        mortar.inventory().setStackInSlot(ApothecaryMortarBlockEntity.INPUT, new ItemStack(Items.HONEY_BOTTLE, 1));
        FakePlayer grinder = TestSupport.player(h, "HoneyGrinder");
        grinder.setPos(h.absoluteVec(new Vec3(2.5, 1, 2.5)));
        TestSupport.openMortar(grinder, mortar);
        mortar.start(grinder, StationActionC2S.withAssist(1, 1, 1));
        TestSupport.driveMortar(h, grinder, MortarTender.competent());

        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer brewer = TestSupport.player(h, "HoneyBrewer");
        boolean[] kettleStarted = {false};
        TestSupport.driveKettle(h, brewer, KettleTender.competent());

        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(mortar.ledger() == null, "waiting on mortar"))
                .thenExecute(() -> {
                    ItemStack kit = mortar.inventory().getStackInSlot(ApothecaryMortarBlockEntity.OUTPUT);
                    KitData data = KitData.read(kit).orElseThrow();
                    h.assertTrue(data.source().is(Items.HONEY_BOTTLE), "honey bottle kit created");
                    TestSupport.load(kettle, 0, 1, kit.copy());
                    kettle.inventory().setStackInSlot(RACK, awkward.copy());
                    kettle.setup().refresh();
                    KettleSetupService.Preview preview = kettle.setup().preview();
                    h.assertTrue(preview.status() == KettleSetupService.Status.READY
                                    && PotionContentsService.sameCanonical(preview.shown().plan().output(), swiftness),
                            "contextual kettle preview found honey->swiftness: " + preview.status());
                    BrewPlan plan = preview.shown().plan();
                    h.assertTrue(plan.contextual() && plan.steps().size() == 1 && plan.steps().get(0).reagent() == Items.HONEY_BOTTLE,
                            "staged honey bottle resolved contextual honey plan");
                    h.assertTrue(plan.remainders(1).size() == 1 && plan.remainders(1).get(0).is(Items.GLASS_BOTTLE),
                            "plan preserves honey_bottle glass bottle remainder");
                    TestSupport.openKettle(brewer, kettle);
                    kettle.startBrew(brewer, plan.key(), 1F, 1F);
                    kettleStarted[0] = true;
                })
                .thenWaitUntil(() -> h.assertTrue(kettleStarted[0] && kettle.ledger() == null, "waiting on kettle"))
                .thenExecute(() -> {
                    ItemStack out = kettle.inventory().getStackInSlot(RACK);
                    h.assertTrue(PotionContentsService.sameCanonical(out, swiftness) && BrewingMetadata.read(out).isPresent(),
                            "kettle produced graded Swiftness");
                    h.assertTrue(TestSupport.count(kettle, BYPRODUCT, 3, Items.GLASS_BOTTLE) == 1,
                            "kettle returned the honey bottle's crafting remainder");
                })
                .thenSucceed();
    }

    // ---- 3. Custom Reaction Families: deterministic divergence & settling ----

    @GameTest(template = "empty")
    public static void customFamiliesDivergeAndAlwaysSettle(GameTestHelper h) throws Exception {
        ReactionFamilyDefinition calmSurface = ReactionFamilyDefinition.parse(
                ResourceLocation.tryParse("test_pack:calm_surface"),
                JsonParser.parseString("""
                        {
                          "schema_version": 1,
                          "preset": "delicate_shimmer",
                          "visual_preset": "floating_motes",
                          "accent": "#48C9B0",
                          "display_name": "Calm Surface",
                          "cue": "Keep slow surface strokes.",
                          "temperature": { "ideal": [0.40, 0.56] },
                          "dose_kick": 0.12,
                          "agitation": {
                            "calm_ceiling": 0.30,
                            "overstir_gain": 1.60,
                            "minimum_circulation": 0.0,
                            "still_gain": 0.0,
                            "incorporation_rate": 0.55,
                            "posture": "surface",
                            "posture_weight": 0.70
                          },
                          "settling": { "rest_decay": 0.40, "rest_seconds": 2.5 }
                        }""").getAsJsonObject(),
                new ArrayList<>());
        ReactionFamilyDefinition deepSediment = ReactionFamilyDefinition.parse(
                ResourceLocation.tryParse("test_pack:deep_sediment"),
                JsonParser.parseString("""
                        {
                          "schema_version": 1,
                          "preset": "dense_sediment",
                          "visual_preset": "dense_sediment",
                          "accent": "#B7950B",
                          "display_name": "Deep Sediment",
                          "cue": "Sweep the bottom vigorously.",
                          "temperature": { "ideal": [0.48, 0.64] },
                          "dose_kick": 0.12,
                          "agitation": {
                            "calm_ceiling": 0.75,
                            "overstir_gain": 0.35,
                            "minimum_circulation": 0.24,
                            "still_gain": 0.28,
                            "incorporation_rate": 0.85,
                            "posture": "bottom",
                            "posture_weight": 0.75
                          },
                          "settling": { "rest_decay": 0.35, "rest_seconds": 3.0 }
                        }""").getAsJsonObject(),
                new ArrayList<>());

        KettleProcess a = KettleProcess.begin(new KettleProcess.Setup(calmSurface, 0.40, 0.56, 0.28, 0.70, 1.0, 9.0, 2.5,
                new double[] {0.06}, new double[] {0.12}, "test:a", 1), new int[] {0, 1, 2}, UUID.randomUUID());
        KettleProcess b = KettleProcess.begin(new KettleProcess.Setup(deepSediment, 0.48, 0.64, 0.36, 0.78, 1.0, 9.0, 3.0,
                new double[] {0.06}, new double[] {0.12}, "test:b", 1), new int[] {0, 1, 2}, UUID.randomUUID());
        for (int i = 0; i < 3; i++) {
            a.pour(i);
            b.pour(i);
        }
        a.setBurner(4);
        b.setBurner(4);
        for (int t = 0; t < 160; t++) {
            a.tick(0, 0, 0);
            b.tick(0, 0, 0);
        }
        a.dose(0);
        b.dose(0);
        // Apply identical brisk bottom paddle input for 80 ticks: over-stirs low-ceiling surface family, helps deep sediment.
        for (int t = 0; t < 80; t++) {
            a.tick(1.25, 0.9, 1.0);
            b.tick(1.25, 0.9, 1.0);
        }
        h.assertTrue(a.mixTrouble() > b.mixTrouble() + 0.15,
                "same paddle input must diverge two families: surfaceTrouble=" + a.mixTrouble() + " sedimentTrouble=" + b.mixTrouble());

        // Now test settling guarantee across EVERY registered family (built-in + shipped custom).
        for (ReactionFamilyDefinition fam : BrewingDefinitions.server().reactionFamilies().values()) {
            KettleProcess settle = KettleProcess.begin(new KettleProcess.Setup(
                    fam, fam.idealLow(), fam.idealHigh(), Math.max(0.18, fam.idealLow() - 0.12),
                    Math.min(0.95, fam.idealHigh() + 0.14), 1.0, 4.0, fam.defaultRestSeconds(),
                    new double[] {0.04}, new double[] {fam.doseKick()}, fam.id().toString(), 1),
                    new int[] {0}, UUID.randomUUID());
            settle.pour(0);
            settle.setBurner(5);
            for (int t = 0; t < 140; t++) settle.tick(0, 0, 0);
            settle.dose(0);
            for (int t = 0; t < 400 && settle.stage() == KettleProcess.Stage.REACTING; t++) {
                double d = fam.posture() > 0 ? 1.0 : 0.0;
                settle.tick(0.5, 0.8, d);
            }
            h.assertTrue(settle.stage() == KettleProcess.Stage.RESTING || settle.readyToFinalize(),
                    "family " + fam.id() + " finished reacting: " + settle.stage());
            settle.setBurner(0);
            for (int t = 0; t < 600 && !settle.readyToFinalize(); t++) settle.tick(0, 0, 0);
            h.assertTrue(settle.readyToFinalize(), "family " + fam.id() + " must settle cleanly at rest");
        }
        h.succeed();
    }

    // ---- 4. Atomic Invalid Reload Keeps Previous Dataset ----

    @GameTest(template = "empty", batch = "ext_141_reload")
    public static void atomicInvalidReloadKeepsPreviousGeneration(GameTestHelper h) {
        BrewingDefinitions before = BrewingDefinitions.server();
        int beforeGen = before.generation();
        h.assertTrue(beforeGen > 0, "expected active initial generation");

        BrewingDataLoader.Candidate invalid = new BrewingDataLoader.Candidate(
                before.reagentProfiles(),
                before.brewProfiles(),
                before.effectPolicies(),
                before.exclusions(),
                List.of(),
                before.reactionFamilies(),
                List.of("reaction_families bad_pack:broken: temperature.ideal: invalid test error"),
                List.of());
        BrewingDataLoader loader = new BrewingDataLoader(ICondition.IContext.EMPTY);
        try {
            java.lang.reflect.Method applyMethod = null;
            for (var m : BrewingDataLoader.class.getDeclaredMethods()) {
                var p = m.getParameterTypes();
                if (p.length == 3 && p[0] == BrewingDataLoader.Candidate.class
                        && p[1] == net.minecraft.server.packs.resources.ResourceManager.class
                        && p[2] == net.minecraft.util.profiling.ProfilerFiller.class) {
                    applyMethod = m;
                    break;
                }
            }
            if (applyMethod == null) throw new IllegalStateException("BrewingDataLoader.apply method not found");
            applyMethod.setAccessible(true);
            applyMethod.invoke(loader, invalid, h.getLevel().getServer().getResourceManager(), InactiveProfiler.INSTANCE);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("failed to invoke atomic reload", e);
        }

        BrewingDataLoader.Report report = BrewingDataLoader.lastReport();
        h.assertTrue(report.keptPrevious(), "invalid reload kept previous generation active");
        h.assertTrue(BrewingDefinitions.server().generation() == beforeGen, "generation unchanged on invalid reload");
        h.assertTrue(report.errors().stream().anyMatch(e -> e.contains("bad_pack:broken")),
                "diagnostic named failing definition");
        h.succeed();
    }

    // ---- 5. Batch Family Snapshot Across Removal, Chunk Reload & Recovery Batch ----

    @GameTest(template = "empty", timeoutTicks = 2400, batch = "ext_141_snapshot")
    public static void batchSnapshotPreservesCustomFamilyAfterConfigRemoval(GameTestHelper h) {
        ServerConfig.setTestReagentsOverride(List.of(
                "minecraft:sugar = immersive_brewing:arcane_resonance, crystalline, cooling=0.11, override=true"
        ), null, null);
        BrewingDataLoader.applyServerConfig();

        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        TestSupport.load(kettle, 3, 1, new ItemStack(Items.NETHER_WART), new ItemStack(Items.SUGAR));
        FakePlayer player = TestSupport.player(h, "Snapshotter");
        TestSupport.openKettle(player, kettle);
        BrewPlan swiftness = TestSupport.plan(h, kettle, PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS));
        kettle.startBrew(player, swiftness.key(), 1F, 1F);
        TestSupport.driveKettle(h, player, KettleTender.competent());

        BrewersKettleBlockEntity[] freshRef = new BrewersKettleBlockEntity[1];
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(kettle.liveProcess() != null && kettle.liveProcess().doses() >= 1,
                        "waiting for first dose under custom family"))
                .thenExecute(() -> {
                    h.assertTrue(kettle.liveProcess().setup().familyId().equals(ResourceLocation.tryParse("immersive_brewing:arcane_resonance")),
                            "batch started with custom family");
                    TestSupport.seal(player);
                    // Remove operator config mapping and reload while batch is sealed!
                    ServerConfig.setTestReagentsOverride(List.of(), null, null);
                    BrewingDataLoader.applyServerConfig();

                    h.getLevel().destroyBlock(h.absolutePos(STATION), true);
                    List<ItemEntity> drops = TestSupport.drops(h, STATION);
                    List<ItemStack> batches = TestSupport.droppedStacks(drops, ModItems.RECOVERY_BATCH.get());
                    h.assertTrue(batches.size() == 1, "expected 1 recovery batch");
                    ItemStack batch = batches.get(0).copy();
                    drops.forEach(Entity::discard);

                    h.setBlock(STATION, ModBlocks.BREWERS_KETTLE.get());
                    BrewersKettleBlockEntity fresh = (BrewersKettleBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(STATION));
                    fresh.inventory().setStackInSlot(BrewersKettleBlockEntity.PADDLE, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
                    h.assertTrue(TestSupport.use(player, fresh, batch).isEmpty(), "reinstalling batch consumed item");
                    player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    TestSupport.unseal(player, fresh);
                    h.assertTrue(fresh.liveProcess().setup().familyId().equals(ResourceLocation.tryParse("immersive_brewing:arcane_resonance")),
                            "snapshotted familyId survived config removal & Recovery Batch");
                    freshRef[0] = fresh;
                })
                .thenWaitUntil(() -> h.assertTrue(freshRef[0] != null && freshRef[0].ledger() == null, "finishing snapped batch"))
                .thenExecute(() -> {
                    BrewersKettleBlockEntity fresh = freshRef[0];
                    for (int i = 0; i < 3; i++) {
                        ItemStack out = fresh.inventory().getStackInSlot(RACK + i);
                        h.assertTrue(TestSupport.potion(out) == Potions.SWIFTNESS && BrewingMetadata.read(out).isPresent(),
                                "recovered batch brewed Swiftness " + i);
                    }
                })
                .thenSucceed();
    }

    // ---- 6. Missing Recipe Recovery Holds Once and Resumes Once ----

    @GameTest(template = "empty", timeoutTicks = 2400, batch = "ext_141_recovery")
    public static void missingRecipeHoldsInRecoveryAndResumesOnce(GameTestHelper h) {
        testAltRecipeActive = true;
        ServerConfig.setTestReagentsOverride(List.of("minecraft:honey_bottle = immersive_brewing:arcane_resonance, liquid"), null, null);
        BrewingDataLoader.applyServerConfig();
        PlanIndex.invalidate();

        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        ItemStack awkward = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
        ItemStack swiftness = PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS);
        kettle.inventory().setStackInSlot(RACK, awkward.copy());
        TestSupport.load(kettle, 0, 1, new ItemStack(Items.HONEY_BOTTLE));
        FakePlayer player = TestSupport.player(h, "RecoverBrewer");
        TestSupport.openKettle(player, kettle);
        kettle.setup().refresh();
        BrewPlan plan = kettle.setup().preview().shown().plan();
        h.assertTrue(plan.steps().size() == 1 && plan.steps().get(0).reagent() == Items.HONEY_BOTTLE,
                "staged honey bottle plan selected");
        kettle.startBrew(player, plan.key(), 1F, 1F);
        h.assertTrue(TestSupport.working(player), "recovery test batch started");
        TestSupport.driveKettle(h, player, KettleTender.competent());

        boolean[] disabledMidBatch = {false};
        h.onEachTick(() -> {
            if (!disabledMidBatch[0] && kettle.liveProcess() != null && kettle.liveProcess().stage() == KettleProcess.Stage.RESTING) {
                disabledMidBatch[0] = true;
                testAltRecipeActive = false;
            }
        });

        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(disabledMidBatch[0] && kettle.ledger() != null
                        && kettle.ledger().state() == JobState.RECOVERY, "waiting for completion hold in RECOVERY"))
                .thenExecute(() -> {
                    JobLedger l = kettle.ledger();
                    h.assertTrue("recovery.immersive_brewing.source_changed".equals(l.recoveryReason()),
                            "held with source_changed: " + l.recoveryReason());
                    h.assertTrue(TestSupport.results(h, STATION) == 0, "no result emitted while recipe missing");
                    // Restore dependency recipe and revalidate via the exact /immersivebrewing recover hook.
                    testAltRecipeActive = true;
                    kettle.revalidateRecovery();
                    h.assertTrue(kettle.ledger().state() == JobState.SEALED && kettle.ledger().recoveryReason() == null,
                            "restored recipe moved RECOVERY -> SEALED: " + kettle.ledger().state());
                    TestSupport.unseal(player, kettle);
                })
                .thenWaitUntil(() -> h.assertTrue(kettle.ledger() == null, "waiting for single completion after recovery"))
                .thenExecute(() -> {
                    h.assertTrue(TestSupport.results(h, STATION) == 1,
                            "completed exactly once after dependency restored: " + TestSupport.results(h, STATION));
                    h.assertTrue(TestSupport.potion(kettle.inventory().getStackInSlot(RACK)) == Potions.SWIFTNESS,
                            "bottled recovered Swiftness");
                    h.assertTrue(TestSupport.count(kettle, BYPRODUCT, 3, Items.GLASS_BOTTLE) == 1,
                            "honey bottle remainder preserved once");
                })
                .thenSucceed();
    }

    // ---- 7. Pre-1.4.1 v1/v2 Ledger Process Migration ----

    @GameTest(template = "empty")
    public static void legacyProcessV1AndV2LoadAndFinishWithoutFamilySpec(GameTestHelper h) {
        KettleProcess base = KettleProcess.begin(new KettleProcess.Setup(
                ReactionFamily.DENSE_SEDIMENT, 0.50, 0.66, 0.36, 0.78, 1.0, 20.0, 2.0,
                new double[] {0.06}, new double[] {0.20}, "immersive_brewing:dense_sediment", 1),
                new int[] {0}, UUID.randomUUID());
        base.pour(0);
        base.setBurner(4);
        for (int t = 0; t < 160; t++) base.tick(0, 0, 0);
        base.dose(0);

        CompoundTag v2WithoutSpec = base.save();
        v2WithoutSpec.putInt("version", 2);
        v2WithoutSpec.getCompound("setup").remove("familySpec");
        CompoundTag v1WithoutSpec = v2WithoutSpec.copy();
        v1WithoutSpec.putInt("version", 1);

        KettleProcess loadedV1 = KettleProcess.load(v1WithoutSpec);
        KettleProcess loadedV2 = KettleProcess.load(v2WithoutSpec);
        h.assertTrue(loadedV1.rules() == 1 && loadedV2.rules() == 2, "kept saved process rule versions");
        h.assertTrue(loadedV1.setup().family() == ReactionFamily.DENSE_SEDIMENT && loadedV2.setup().family() == ReactionFamily.DENSE_SEDIMENT,
                "built-in family resolved from bare name without familySpec");

        // Advance without stirring during REACTING until mixTrouble > 0.35 to verify v1 legacy .broad cue vs v2 posture cue.
        for (int t = 0; t < 100 && loadedV1.mixTrouble() <= 0.36; t++) {
            loadedV1.tick(0, 0, 0);
            loadedV2.tick(0, 0, 0);
        }
        h.assertTrue(loadedV1.stage() == KettleProcess.Stage.REACTING && loadedV1.mixTrouble() > 0.35,
                "still reacting with sediment trouble: " + loadedV1.stage() + " mix=" + loadedV1.mixTrouble());
        h.assertTrue(loadedV1.cueKey().endsWith(".broad"), "v1 keeps legacy broad cue: " + loadedV1.cueKey());
        h.assertTrue(!loadedV2.cueKey().endsWith(".broad"), "v2 uses posture cue: " + loadedV2.cueKey());

        for (KettleProcess p : List.of(loadedV1, loadedV2)) {
            for (int t = 0; t < 800 && p.stage() == KettleProcess.Stage.REACTING; t++) p.tick(0.5, 0.8, 1.0);
            p.setBurner(0);
            for (int t = 0; t < 600 && !p.readyToFinalize(); t++) p.tick(0, 0, 0);
            h.assertTrue(p.readyToFinalize(), "legacy process version " + p.rules() + " settled cleanly");
        }
        h.succeed();
    }

    // ---- 8. Client Sync & Disconnect Reset ----

    @GameTest(template = "empty")
    public static void definitionsSyncRoundTripsAndClearsOnDisconnect(GameTestHelper h) {
        ResourceLocation familyId = ResourceLocation.tryParse("sync_test:ripple_foam");
        ReactionFamilyDefinition custom = new ReactionFamilyDefinition(
                familyId, ReactionFamily.LIGHT_FOAM, ReactionFamily.LIGHT_FOAM, 0x33AABB,
                "Ripple Foam", "Easy circles keep the ripple calm.", 0.44, 0.58, true, 0.14,
                new ReactionFamilyDefinition.Agitation(0.42, 0.90, 0.0, 0.0, 0.65, -1, 0.5),
                new ReactionFamilyDefinition.HeatResponse(0.68, 0.45, 0.35),
                new ReactionFamilyDefinition.Settling(0.35, 3.0),
                true, false);
        ReagentProfile syncedReagent = new ReagentProfile(
                ImmersiveBrewing.id("serverconfig/mapping_0"), 1000,
                new Selector(Set.of(ResourceLocation.tryParse("minecraft:amethyst_shard")), Set.of(), Set.of(), Set.of()),
                new ReagentProfile.Preparation(PreparationMode.CRYSTALLINE, 240, 0.60, 0.78, 0.70, 0.86),
                new ReagentProfile.Reaction(ImmersiveBrewing.id("serverconfig/brew_0"), 0.06, 0.8),
                true, "serverconfig:reagents.mappings[0]");
        BrewProfile syncedBrew = BrewProfile.generic(ImmersiveBrewing.id("serverconfig/brew_0"));
        BrewingDefinitions serverCopy = new BrewingDefinitions(
                99, List.of(syncedReagent), Map.of(syncedBrew.id(), syncedBrew), List.of(), Exclusions.NONE,
                Map.of(familyId, custom));

        FriendlyByteBuf raw = new FriendlyByteBuf(Unpooled.buffer());
        com.otectus.immersivebrewing.config.EffectivePolicy.DEFAULT.write(raw);
        serverCopy.write(raw);
        byte[] bytes = new byte[raw.readableBytes()];
        raw.readBytes(bytes);
        raw.release();

        DefinitionsSyncS2C pkt = new DefinitionsSyncS2C(1L, 99, 0, 1, 1, bytes.length,
                com.otectus.immersivebrewing.config.EffectivePolicy.POLICY_VERSION, bytes);
        FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
        pkt.encode(wire);
        DefinitionsSyncS2C decodedPkt = DefinitionsSyncS2C.decode(wire);
        wire.release();

        FriendlyByteBuf payload = new FriendlyByteBuf(Unpooled.wrappedBuffer(decodedPkt.data()));
        com.otectus.immersivebrewing.config.EffectivePolicy clientPolicy =
                com.otectus.immersivebrewing.config.EffectivePolicy.read(payload);
        BrewingDefinitions clientCopy = BrewingDefinitions.read(payload);
        payload.release();

        try {
            com.otectus.immersivebrewing.config.EffectivePolicy.activateClient(1L, clientPolicy);
            BrewingDefinitions.activateClient(clientCopy);
            h.assertTrue(BrewingDefinitions.client().hasReactionFamily(familyId)
                            && "Ripple Foam".equals(BrewingDefinitions.client().reactionFamily(familyId).displayName()),
                    "client received synced custom reaction family");
            h.assertTrue(BrewingDefinitions.client().reagentProfile(Items.AMETHYST_SHARD, null, null) != null,
                    "client received synced serverconfig reagent mapping");

            // Simulate client disconnect cleanup.
            com.otectus.immersivebrewing.config.EffectivePolicy.resetClient();
            BrewingDefinitions.resetClient();
            h.assertTrue(BrewingDefinitions.client() == BrewingDefinitions.EMPTY
                            && !BrewingDefinitions.client().hasReactionFamily(familyId)
                            && !com.otectus.immersivebrewing.config.EffectivePolicy.clientReady(),
                    "disconnect cleared server-specific client definitions and policy");
        } finally {
            com.otectus.immersivebrewing.config.EffectivePolicy.resetClient();
            BrewingDefinitions.resetClient();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void untypedPotionWildcardRejectsActivePotionsAsLoose(GameTestHelper h) {
        net.neoforged.neoforge.common.brewing.BrewingRecipe wildcard = new net.neoforged.neoforge.common.brewing.BrewingRecipe(
                net.minecraft.world.item.crafting.Ingredient.of(Items.POTION),
                net.minecraft.world.item.crafting.Ingredient.of(Items.PRISMARINE_CRYSTALS),
                PotionContents.createItemStack(Items.POTION, Potions.WATER_BREATHING));
        h.assertTrue(!com.otectus.immersivebrewing.recipe.adapter.RegistryQuery.isLoose(
                        wildcard, PotionContents.createItemStack(Items.POTION, Potions.WATER)),
                "water bottle is not loose for untyped Potion wildcard");
        h.assertTrue(!com.otectus.immersivebrewing.recipe.adapter.RegistryQuery.isLoose(
                        wildcard, PotionContents.createItemStack(Items.POTION, Potions.AWKWARD)),
                "awkward bottle is not loose for untyped Potion wildcard");
        h.assertTrue(com.otectus.immersivebrewing.recipe.adapter.RegistryQuery.isLoose(
                        wildcard, PotionContents.createItemStack(Items.POTION, Potions.STRENGTH)),
                "active potion must be rejected as loose for untyped Potion wildcard");
        h.assertTrue(com.otectus.immersivebrewing.recipe.adapter.RegistryQuery.isLoose(
                        wildcard, new ItemStack(Items.POTION)),
                "empty/uncraftable potion must be rejected as loose");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "automation_switches")
    public static void rackAutomationRespectsServerConfig(GameTestHelper h) {
        h.setBlock(STATION, ModBlocks.APOTHECARY_RACK.get());
        var rack = (com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(STATION));
        var handler = TestSupport.present(TestSupport.items(rack, net.minecraft.core.Direction.UP));
        ItemStack water = PotionContents.createItemStack(Items.POTION, Potions.WATER);
        boolean origIn = ServerConfig.ALLOW_AUTOMATION_INPUTS.get();
        boolean origOut = ServerConfig.ALLOW_AUTOMATION_OUTPUTS.get();
        try {
            ServerConfig.ALLOW_AUTOMATION_INPUTS.set(false);
            h.assertTrue(handler.insertItem(0, water.copy(), false).getCount() == 1,
                    "allowAutomationInputs=false blocks rack automation insert");
            ServerConfig.ALLOW_AUTOMATION_INPUTS.set(true);
            h.assertTrue(handler.insertItem(0, water.copy(), false).isEmpty(),
                    "allowAutomationInputs=true permits rack automation insert");
            ServerConfig.ALLOW_AUTOMATION_OUTPUTS.set(false);
            h.assertTrue(handler.extractItem(0, 1, false).isEmpty(),
                    "allowAutomationOutputs=false blocks rack automation extract");
            ServerConfig.ALLOW_AUTOMATION_OUTPUTS.set(true);
            h.assertTrue(handler.extractItem(0, 1, false).is(Items.POTION),
                    "allowAutomationOutputs=true permits rack automation extract");
        } finally {
            ServerConfig.ALLOW_AUTOMATION_INPUTS.set(origIn);
            ServerConfig.ALLOW_AUTOMATION_OUTPUTS.set(origOut);
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "ext_141_config_precedence")
    public static void preparationNoneOverrideAndPracticeFallbacksAndSplitCompatProfilesWork(GameTestHelper h) {
        try {
            ServerConfig.setTestReagentsOverride(List.of(
                    "minecraft:sugar = volatile_spores, none, override=true",
                    "#minecraft:coals = dense_sediment, brittle"
            ), true, List.of("brewing_notes", "apothecary"));
            BrewingDataLoader.applyServerConfig();
            BrewingDefinitions defs = BrewingDefinitions.server();

            // 1. preparation = none with override=true must make WorkshopProfiles.preparation return null & profile print "not prepared by hand".
            ProfileSelector.Choice<ReagentProfile> sugar = defs.reagentProfile(Items.SUGAR, null, null);
            h.assertTrue(sugar != null && sugar.value().preparation() == null, "sugar overridden to preparation=none");
            h.assertTrue(WorkshopProfiles.preparation(Items.SUGAR, sugar.value()) == null,
                    "WorkshopProfiles.preparation returns null when reagent.preparation() == null");

            List<String> profileChat = new ArrayList<>();
            net.minecraft.commands.CommandSource capture = new net.minecraft.commands.CommandSource() {
                @Override public void sendSystemMessage(net.minecraft.network.chat.Component msg) { profileChat.add(msg.getString()); }
                @Override public boolean acceptsSuccess() { return true; }
                @Override public boolean acceptsFailure() { return true; }
                @Override public boolean shouldInformAdmins() { return false; }
            };
            net.minecraft.commands.CommandSourceStack src = new net.minecraft.commands.CommandSourceStack(
                    capture, Vec3.atCenterOf(h.absolutePos(STATION)), net.minecraft.world.phys.Vec2.ZERO,
                    h.getLevel(), 2, "Tester", net.minecraft.network.chat.Component.literal("Tester"), h.getLevel().getServer(), null);
            h.getLevel().getServer().getCommands().performPrefixedCommand(src, "immersivebrewing profile minecraft:sugar");
            h.assertTrue(profileChat.stream().anyMatch(line -> line.contains("not prepared by hand")),
                    "profile command must print 'not prepared by hand', got: " + profileChat);

            // 2. WorkshopPractice rejects invalid explicit profiles / preparation=none, and resolves tag-only mappings to real tag items.
            h.assertTrue(com.otectus.immersivebrewing.workshop.WorkshopPractice.defaultFor(
                    h.getLevel().getServer(), com.otectus.immersivebrewing.session.SessionKind.PREPARATION, ImmersiveBrewing.id("does_not_exist")) == null,
                    "unknown explicit preparation profile returns null");
            h.assertTrue(com.otectus.immersivebrewing.workshop.WorkshopPractice.defaultFor(
                    h.getLevel().getServer(), com.otectus.immersivebrewing.session.SessionKind.DISTILLATION, ImmersiveBrewing.id("does_not_exist")) == null,
                    "unknown explicit distillation profile returns null");
            h.assertTrue(com.otectus.immersivebrewing.workshop.WorkshopPractice.defaultFor(
                    h.getLevel().getServer(), com.otectus.immersivebrewing.session.SessionKind.PREPARATION, ImmersiveBrewing.id("serverconfig/mapping_0")) == null,
                    "explicit preparation=none profile returns null");
            var coalPractice = com.otectus.immersivebrewing.workshop.WorkshopPractice.defaultFor(
                    h.getLevel().getServer(), com.otectus.immersivebrewing.session.SessionKind.PREPARATION, ImmersiveBrewing.id("serverconfig/mapping_1"));
            h.assertTrue(coalPractice != null, "tag-only mapping builds practice");
            ItemStack displayReagent = com.otectus.immersivebrewing.batch.LedgerCodec.loadStack(coalPractice.practice().getCompound("reagent"));
            h.assertTrue(displayReagent.is(net.minecraft.tags.ItemTags.COALS) && !displayReagent.is(Items.SUGAR),
                    "tag-only practice uses a real #minecraft:coals item, not Sugar: " + displayReagent);

            // 3. Previously forge:or shared profiles are now split into independent per-mod compat/<mod>/<item>.json resources.
            List<String[]> splitPairs = List.of(
                    new String[] { "brewing_notes", "cyclic", "chorus_fruit" },
                    new String[] { "brewing_notes", "sizeshiftingpotions", "red_mushroom" },
                    new String[] { "floral_tonics_and_tinctures", "eidolon", "nautilus_shell" },
                    new String[] { "apothecary", "morepotions", "magma_block" }
            );
            var rm = h.getLevel().getServer().getResourceManager();
            for (String[] pair : splitPairs) {
                for (int idx = 0; idx < 2; idx++) {
                    String mod = pair[idx];
                    String itemSlug = pair[2];
                    ResourceLocation profId = ImmersiveBrewing.id("compat/" + mod + "/" + itemSlug);
                    ResourceLocation fileLoc = ImmersiveBrewing.id("immersive_brewing/reagent_profiles/compat/" + mod + "/" + itemSlug + ".json");
                    var res = rm.getResource(fileLoc);
                    h.assertTrue(res.isPresent(), "missing split compat profile resource " + fileLoc);
                    try (var reader = res.get().openAsReader()) {
                        var obj = JsonParser.parseReader(reader).getAsJsonObject();
                        var conds = obj.getAsJsonArray("neoforge:conditions");
                        h.assertTrue(conds != null && conds.size() == 1 && "neoforge:mod_loaded".equals(conds.get(0).getAsJsonObject().get("type").getAsString())
                                && mod.equals(conds.get(0).getAsJsonObject().get("modid").getAsString()),
                                "split profile must condition only on " + mod + ": " + obj);
                        ReagentProfile parsed = ReagentProfile.parse(profId, obj, new ArrayList<>());
                        h.assertTrue(!parsed.selector().ids().isEmpty(), "parsed split profile has item selector");
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    }
                    h.assertTrue(mod.equals(com.otectus.immersivebrewing.integration.PotionMods.compatModOf(profId)),
                            "compatModOf maps " + profId + " -> " + mod);
                }
                h.assertTrue(!ServerConfig.isCompatEnabled(pair[0]) || !"brewing_notes".equals(pair[0]) && !"apothecary".equals(pair[0]),
                        "disabledCompatMods blocks " + pair[0]);
                h.assertTrue(ServerConfig.isCompatEnabled(pair[1]),
                        "disabling " + pair[0] + " leaves sibling " + pair[1] + " enabled");
            }
            h.assertTrue(rm.getResource(ImmersiveBrewing.id("immersive_brewing/reagent_profiles/compat/shared/magma_block.json")).isEmpty(),
                    "legacy shared magma_block resource must not exist");

            // 4. Live rejectInvalidReload=true preserves prior effective mapping set; false admits valid subset.
            ServerConfig.setTestReagentsOverride(
                    List.of("minecraft:sugar = immersive_brewing:viscous_ichor, crystalline, override=true"),
                    true, List.of(), true);
            BrewingDataLoader.applyServerConfig();
            int goodGen = BrewingDefinitions.server().generation();
            long goodEpoch = com.otectus.immersivebrewing.config.EffectivePolicy.serverEpoch();
            h.assertTrue(BrewingDefinitions.server().reagentProfile(Items.SUGAR, null, null).id()
                    .equals(ImmersiveBrewing.id("serverconfig/mapping_0")), "valid mapping committed");

            ServerConfig.setTestReagentsOverride(
                    List.of(
                            "minecraft:sugar = immersive_brewing:arcane_resonance, crystalline, override=true",
                            "minecraft:sugar = light_foam, cooling=0.05, addition_cooling=0.09"
                    ),
                    true, List.of(), true);
            BrewingDataLoader.applyServerConfig();
            h.assertTrue(BrewingDefinitions.server().generation() == goodGen
                            && com.otectus.immersivebrewing.config.EffectivePolicy.serverEpoch() == goodEpoch
                            && BrewingDataLoader.lastReport().keptPrevious(),
                    "rejectInvalidReload=true keeps previous generation and epoch on invalid live mapping edit");

            ServerConfig.setTestReagentsOverride(
                    List.of(
                            "minecraft:sugar = immersive_brewing:arcane_resonance, crystalline, override=true",
                            "minecraft:sugar = light_foam, cooling=0.05, addition_cooling=0.09"
                    ),
                    true, List.of(), false);
            BrewingDataLoader.applyServerConfig();
            h.assertTrue(BrewingDefinitions.server().generation() > goodGen
                            && !BrewingDataLoader.lastReport().keptPrevious()
                            && !BrewingDataLoader.lastReport().errors().isEmpty(),
                    "rejectInvalidReload=false admits valid subset and records indexed error");
        } finally {
            restoreAll(h.getLevel());
        }
        h.succeed();
    }

    private Extensibility141GameTests() {}
}
