package com.otectus.immersivebrewing.test;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.data.BrewingDataLoader;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.data.ProfileSelector;
import com.otectus.immersivebrewing.data.ReagentProfile;
import com.otectus.immersivebrewing.item.KitData;
import com.otectus.immersivebrewing.network.packet.StationActionC2S;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.recipe.BrewPlan;
import com.otectus.immersivebrewing.recipe.DiscoveryIndex;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.testing.KettleBot;
import com.otectus.immersivebrewing.testing.MortarBot;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.world.item.alchemy.Potions;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.RACK;

/**
 * Milestone 5 gate (spec 16): the example pack {@code data/ib_test} (GameTest resources only) adds, without Java, a
 * working infusion plan with its own brew profile and a reagent profile; its invalid recipe and invalid definition are
 * reported and never offered; two equal profiles resolve deterministically with a tie diagnostic; and the item it
 * excludes stays out of every path: catalog, contextual query, preparation, discovery.
 */
@GameTestHolder(ImmersiveBrewing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DataGameTests {
    static final ResourceLocation PACK_PLAN = ResourceLocation.fromNamespaceAndPath("ib_test", "infusion/mundane_from_redstone");
    static final ResourceLocation WRONG_RESULT = ResourceLocation.fromNamespaceAndPath("ib_test", "infusion/wrong_result");
    static final ResourceLocation STILL_WATER = ResourceLocation.fromNamespaceAndPath("ib_test", "still_water");

    private static PlanIndex index(GameTestHelper h) {
        return PlanIndex.get(h.getLevel().getServer().getRecipeManager());
    }

    private static BrewPlan packPlan(GameTestHelper h) {
        return index(h).plansFrom(TestSupport.water()).stream()
                .filter(p -> p.steps().size() == 1 && p.steps().get(0).source().equals(PACK_PLAN))
                .findFirst().orElseThrow(() -> new IllegalStateException("the ib_test plan is not offered"));
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void aDatapackPlanAndProfileWorkWithoutJava(GameTestHelper h) {
        PlanIndex.Entry entry = index(h).entry(PACK_PLAN);
        h.assertTrue(entry != null && (entry.status() == PlanIndex.Status.SUPPORTED || entry.status() == PlanIndex.Status.METADATA_ONLY),
                "the pack's recipe validated: " + entry);
        BrewPlan plan = packPlan(h);
        h.assertTrue(plan.steps().get(0).reagent() == Items.REDSTONE && TestSupport.potion(plan.output()) == Potions.MUNDANE, "water + redstone -> mundane");
        h.assertTrue(plan.brewProfile().equals(STILL_WATER), "with the pack's own brew profile: " + plan.brewProfile());
        h.assertTrue(BrewingDefinitions.server().hasBrewProfile(STILL_WATER), "which loaded");

        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        TestSupport.load(kettle, 3, 1, new ItemStack(Items.REDSTONE));
        FakePlayer player = TestSupport.player(h, "Packer");
        TestSupport.openKettle(player, kettle);
        kettle.startBrew(player, plan.key(), 1F, 1F);
        h.assertTrue(TestSupport.working(player), "the datapack plan brews at the Kettle");
        TestSupport.driveKettle(h, player, com.otectus.immersivebrewing.testing.KettleTender.competent());
        h.succeedWhen(() -> {
            h.assertTrue(kettle.ledger() == null, "still brewing");
            for (int i = 0; i < 3; i++) {
                ItemStack out = kettle.inventory().getStackInSlot(RACK + i);
                h.assertTrue(TestSupport.potion(out) == Potions.MUNDANE && BrewingMetadata.read(out).isPresent(), "graded mundane " + i);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void aDatapackReagentProfilePrepares(GameTestHelper h) {
        ProfileSelector.Choice<ReagentProfile> choice = BrewingDefinitions.server().reagentProfile(Items.RABBIT_HIDE, null, null);
        h.assertTrue(choice != null && choice.id().equals(ResourceLocation.fromNamespaceAndPath("ib_test", "hide_tie_a")),
                "equal priority resolves to the smallest id: " + (choice == null ? null : choice.id()));
        h.assertTrue(ResourceLocation.fromNamespaceAndPath("ib_test", "hide_tie_b").equals(choice.tiedWith()), "and records what it tied with");
        BlockPos at = new BlockPos(1, 1, 1);
        ApothecaryMortarBlockEntity mortar = TestSupport.mortar(h, at);
        mortar.inventory().setStackInSlot(ApothecaryMortarBlockEntity.INPUT, new ItemStack(Items.RABBIT_HIDE, 2));
        FakePlayer player = TestSupport.player(h, "Tanner");
        player.setPos(h.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1, 2.5)));
        TestSupport.openMortar(player, mortar);
        mortar.start(player, StationActionC2S.withAssist(1, 1, 1));
        h.assertTrue(mortar.ledger() != null, "the Mortar prepares a reagent only the pack profiles");
        TestSupport.driveMortar(h, player, com.otectus.immersivebrewing.testing.MortarTender.competent());
        h.succeedWhen(() -> {
            h.assertTrue(mortar.ledger() == null, "still preparing");
            ItemStack kit = ItemStack.EMPTY;
            for (int i = 0; i < ApothecaryMortarBlockEntity.OUTPUT_SIZE; i++) {
                ItemStack s = mortar.inventory().getStackInSlot(ApothecaryMortarBlockEntity.OUTPUT + i);
                if (s.is(ModItems.PREPARED_REAGENT_KIT.get())) kit = s;
            }
            KitData data = KitData.read(kit).orElseThrow(() -> new IllegalStateException("no kit"));
            h.assertTrue(data.source().is(Items.RABBIT_HIDE) && data.profile().equals(ResourceLocation.fromNamespaceAndPath("ib_test", "hide_tie_a")),
                    "a rabbit-hide kit under the pack's profile");
        });
    }

    @GameTest(template = "empty")
    public static void invalidDataIsReportedAndNeverOffered(GameTestHelper h) {
        PlanIndex.Entry wrong = index(h).entry(WRONG_RESULT);
        h.assertTrue(wrong != null && wrong.status() == PlanIndex.Status.UNSUPPORTED && wrong.reason().startsWith("plan.immersive_brewing.unsupported.result_differs"),
                "a recipe whose registry result differs is reported: " + wrong);
        ItemStack awkward = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
        h.assertTrue(index(h).plansFrom(awkward).stream().flatMap(p -> p.steps().stream()).noneMatch(s -> s.source().equals(WRONG_RESULT)),
                "and never offered");
        BrewingDataLoader.Report report = BrewingDataLoader.lastReport();
        h.assertTrue(report.errors().stream().anyMatch(e -> e.contains("ib_test:inverted_endpoint") && e.contains("endpoint")),
                "the invalid definition is named in the report: " + report.errors());
        h.assertTrue(!report.keptPrevious() && report.generation() > 0, "on first load it is skipped and the rest activates");
        h.assertTrue(BrewingDefinitions.server().reagentProfiles().stream().noneMatch(p -> p.id().getPath().equals("inverted_endpoint")),
                "the invalid profile is not active");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void workshopProfilesValidateRefineAndFallBack(GameTestHelper h) {
        BrewingDataLoader.Report report = BrewingDataLoader.lastReport();
        h.assertTrue(report.errors().stream().anyMatch(e -> e.contains("bad_overwork") && e.contains("overwork_starts")),
                "an unreachable overwork start is named in the report: " + report.errors());
        h.assertTrue(report.errors().stream().anyMatch(e -> e.contains("unknown_target") && e.contains("unknown brew profile")),
                "a workshop profile for a brew profile that does not exist is named: " + report.errors());
        var all = com.otectus.immersivebrewing.workshop.WorkshopProfiles.all();
        h.assertTrue(all.stream().noneMatch(p -> p.id().getPath().equals("bad_overwork") || p.id().getPath().equals("unknown_target")),
                "invalid workshop profiles are not active");
        BrewingDefinitions defs = BrewingDefinitions.server();
        // A shipped profile refines sugar; a pack profile refines the pack's own reagent profile by source_profile.
        var sugar = com.otectus.immersivebrewing.workshop.WorkshopProfiles.preparation(Items.SUGAR,
                defs.reagentProfile(Items.SUGAR, null, null).value());
        h.assertTrue(sugar != null && !sugar.fallback() && sugar.source().equals("immersive_brewing:preparation/sugar")
                && sugar.value().material() == com.otectus.immersivebrewing.minigame.preparation.PreparationMode.CRYSTALLINE,
                "sugar uses the shipped crystalline profile: " + (sugar == null ? null : sugar.source()));
        var hide = com.otectus.immersivebrewing.workshop.WorkshopProfiles.preparation(Items.RABBIT_HIDE,
                defs.reagentProfile(Items.RABBIT_HIDE, null, null).value());
        h.assertTrue(hide != null && hide.source().equals("ib_test:hide_working") && hide.value().requiredWork() == 1.5,
                "the pack's profile refines its reagent: " + (hide == null ? null : hide.source()));
        // No profile at all: the translator builds a conservative process from the reagent profile, and says so.
        var translated = com.otectus.immersivebrewing.workshop.WorkshopProfiles.translate(defs.reagentProfile(Items.SUGAR, null, null).value().preparation());
        h.assertTrue(translated.material() == com.otectus.immersivebrewing.minigame.preparation.PreparationMode.CRYSTALLINE
                && translated.endpointLow() == 0.6 && translated.overworkStarts() > translated.endpointHigh(), "the fallback keeps the family and endpoint");
        // An item with no reagent profile is never ground, whatever a recipe names it for.
        h.assertTrue(com.otectus.immersivebrewing.workshop.WorkshopProfiles.preparation(Items.ANVIL, null) == null, "unknown items are not preparable");
        // Brewing: a shipped profile per reaction; a brew profile without one is translated, never refused.
        var foam = com.otectus.immersivebrewing.workshop.WorkshopProfiles.brewing(ImmersiveBrewing.id("light_foam"), defs);
        h.assertTrue(!foam.fallback() && foam.value().family() == com.otectus.immersivebrewing.workshop.ReactionFamily.LIGHT_FOAM, "light foam is profiled");
        var still = com.otectus.immersivebrewing.workshop.WorkshopProfiles.brewing(STILL_WATER, defs);
        h.assertTrue(still.fallback() && still.source().startsWith("translated:"), "a pack's brew profile without a workshop profile is translated");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void anExcludedItemStaysExcluded(GameTestHelper h) {
        BrewingDefinitions defs = BrewingDefinitions.server();
        h.assertTrue(defs.exclusions().excludesItem(Items.PHANTOM_MEMBRANE), "the pack excludes phantom membrane");
        ItemStack awkward = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
        List<BrewPlan> catalog = index(h).plansFrom(awkward);
        h.assertTrue(catalog.stream().flatMap(p -> p.steps().stream()).noneMatch(s -> s.reagent() == Items.PHANTOM_MEMBRANE), "no catalog plan uses it");
        h.assertTrue(index(h).contextualPlans(awkward, List.of(new ItemStack(Items.PHANTOM_MEMBRANE)), catalog).isEmpty(), "no contextual query offers it");
        h.assertTrue(defs.reagentProfile(Items.PHANTOM_MEMBRANE, null, null) == null, "its built-in profile no longer applies");
        PlanIndex.Entry recipe = index(h).entry(ImmersiveBrewing.id("infusion/potion/awkward__phantom_membrane"));
        h.assertTrue(recipe != null && recipe.status() == PlanIndex.Status.EXCLUDED, "the built-in recipe using it reports as excluded: " + recipe);

        ApothecaryMortarBlockEntity mortar = TestSupport.mortar(h, new BlockPos(1, 1, 1));
        mortar.inventory().setStackInSlot(ApothecaryMortarBlockEntity.INPUT, new ItemStack(Items.PHANTOM_MEMBRANE));
        FakePlayer player = TestSupport.player(h, "Excluded");
        player.setPos(h.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1, 2.5)));
        TestSupport.openMortar(player, mortar);
        mortar.start(player, StationActionC2S.withAssist(1, 1, 1));
        h.assertTrue(mortar.ledger() == null, "the Mortar will not prepare it");

        DiscoveryIndex discovery = DiscoveryIndex.get(h.getLevel().getServer().getRecipeManager());
        h.assertTrue(discovery.found().stream().anyMatch(f -> f.ingredient() == Items.PHANTOM_MEMBRANE && f.excluded() && !f.covered()),
                "discovery still sees the registry transformation, marked excluded");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void compatOwnershipManifestAndReportDiagnosticsAreComplete(GameTestHelper h) {
        h.assertTrue(com.otectus.immersivebrewing.integration.PotionMods.totalPackagedCount() == 1412,
                "bundled compat ownership resource tracks all 1,412 shipped compat files");
        List<String> lines = com.otectus.immersivebrewing.recipe.CoverageReport.build(h.getLevel().getServer());
        h.assertTrue(lines.stream().anyMatch(l -> l.contains("37 integrations")),
                "coverage report lists 37 integrations");
        h.assertTrue(lines.stream().anyMatch(l -> l.contains("contextual") && l.contains("registry queries")),
                "coverage report separates contextual registry queries from packaged plans");
        h.assertTrue(lines.stream().anyMatch(l -> l.contains("kettle outputs")),
                "coverage report summarizes kettle_outputs definitions");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void datapackNonPotionKettleOutputBrewsPreflightsAndSkipsStandCoverage(GameTestHelper h) {
        ResourceLocation xpPlanId = ResourceLocation.fromNamespaceAndPath("ib_test", "infusion/xp_bottle_from_prismarine");
        PlanIndex.Entry entry = index(h).entry(xpPlanId);
        h.assertTrue(entry != null && entry.status() == PlanIndex.Status.METADATA_ONLY,
                "datapack_output plan validated as METADATA_ONLY: " + entry);

        // Unsafe shulker-box and spawn-egg kettle_outputs definitions are default-denied and reported.
        BrewingDataLoader.Report report = BrewingDataLoader.lastReport();
        h.assertTrue(report.errors().stream().anyMatch(e -> e.contains("rejected_shulker") && e.contains("unsafe item")),
                "shulker box output rejected in report: " + report.errors());
        h.assertTrue(report.errors().stream().anyMatch(e -> e.contains("rejected_spawn_egg") && e.contains("unsafe item")),
                "spawn egg output rejected in report: " + report.errors());
        h.assertTrue(com.otectus.immersivebrewing.data.KettleOutputs.all().stream()
                        .noneMatch(d -> d.id().getPath().startsWith("rejected_")),
                "rejected unsafe definitions never activate");

        ItemStack awkward = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
        ItemStack prismarine = new ItemStack(Items.PRISMARINE_CRYSTALS);
        h.assertTrue(!com.otectus.immersivebrewing.recipe.CoverageIndex.server().coversStand(prismarine, awkward),
                "datapack_output never joins vanilla stand REPLACE_COVERED blocking");

        BrewPlan plan = index(h).plansFrom(awkward).stream()
                .filter(p -> p.steps().size() == 1 && p.steps().get(0).source().equals(xpPlanId))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("xp_bottle_from_prismarine plan missing"));
        h.assertTrue(plan.output().is(Items.EXPERIENCE_BOTTLE), "plan output is experience_bottle");

        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        for (int i = 0; i < 3; i++) kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.RACK + i, awkward.copy());
        kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY, prismarine.copy());
        kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER, 2));
        kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.PADDLE, new ItemStack(com.otectus.immersivebrewing.registry.ModItems.WOODEN_BREWING_PADDLE.get()));

        // Preflight check: filling all 3 BYPRODUCT slots blocks startBrew cleanly with zero consumption.
        for (int i = 0; i < BrewersKettleBlockEntity.BYPRODUCT_SIZE; i++) {
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.BYPRODUCT + i, new ItemStack(Items.COBBLESTONE, 64));
        }
        FakePlayer player = TestSupport.player(h, "ItemCrafter");
        TestSupport.openKettle(player, kettle);
        kettle.startBrew(player, plan.key(), 1F, 1F);
        h.assertTrue(kettle.ledger() == null && kettle.inventory().getStackInSlot(BrewersKettleBlockEntity.TRAY).getCount() == 1,
                "obstructed byproduct shelf refuses startBrew without consuming inputs");

        // Clear obstruction and brew 3 servings -> 3 quality-neutral experience bottles + 2 spent alchemical salt.
        for (int i = 0; i < BrewersKettleBlockEntity.BYPRODUCT_SIZE; i++) {
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.BYPRODUCT + i, ItemStack.EMPTY);
        }
        kettle.startBrew(player, plan.key(), 1F, 1F);
        h.assertTrue(kettle.ledger() != null, "datapack_output brew started once byproduct shelf cleared");
        TestSupport.driveKettle(h, player, com.otectus.immersivebrewing.testing.KettleTender.competent());
        h.succeedWhen(() -> {
            h.assertTrue(kettle.ledger() == null, "still brewing experience bottles");
            for (int i = 0; i < 3; i++) {
                ItemStack out = kettle.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + i);
                h.assertTrue(out.is(Items.EXPERIENCE_BOTTLE) && out.getCount() == 1
                                && com.otectus.immersivebrewing.potion.BrewingMetadata.read(out).isEmpty()
                                && !out.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA),
                        "quality-neutral stackable experience_bottle in slot " + i + ": " + out
                                + " customData=" + out.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA));
            }
            int salt = 0;
            for (int i = 0; i < BrewersKettleBlockEntity.BYPRODUCT_SIZE; i++) {
                ItemStack by = kettle.inventory().getStackInSlot(BrewersKettleBlockEntity.BYPRODUCT + i);
                if (by.is(com.otectus.immersivebrewing.registry.ModItems.SPENT_ALCHEMICAL_SALT.get())) salt += by.getCount();
            }
            h.assertTrue(salt == 2, "pooled explicit remainder paid 2 spent_alchemical_salt (got " + salt + ")");
            h.assertTrue(kettle.lastResult() != null && kettle.lastResult().output().is(Items.EXPERIENCE_BOTTLE),
                    "station lastResult recorded experience_bottle completion");
        });
    }

    private DataGameTests() {}
}
