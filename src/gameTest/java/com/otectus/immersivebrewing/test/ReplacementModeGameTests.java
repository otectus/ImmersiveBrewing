package com.otectus.immersivebrewing.test;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.config.BrewingMode;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.event.BrewingStandGuard;
import com.otectus.immersivebrewing.event.StandBrewEvents;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.recipe.PotionSpec;
import com.otectus.immersivebrewing.session.SessionManager;
import com.otectus.immersivebrewing.testing.KettleBot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.brewing.PotionBrewEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * Milestone 3 (spec 14): the ordinary brewing stand. COEXIST never intercepts; REPLACE_COVERED stops a stand holding only
 * covered transformations before it spends fuel or time (the {@code isBrewable} mixin) with {@code PotionBrewEvent.Pre}
 * as the backstop, lets uncovered modifiers and mixed cycles through whole, and graded potions brewed at a stand keep
 * lineage with quality held at most at the baseline; DISABLED refuses new jobs but lets sealed ones resume.
 * The mode is a server setting, so each mode runs in its own batch and the default is restored afterwards.
 */
@GameTestHolder(ImmersiveBrewing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReplacementModeGameTests {
    private static final BlockPos STAND = new BlockPos(4, 1, 4);

    @BeforeBatch(batch = "replace_covered")
    public static void replaceCovered(ServerLevel level) {
        ServerConfig.BREWING_MODE.set(BrewingMode.REPLACE_COVERED);
    }

    @AfterBatch(batch = "replace_covered")
    public static void restoreAfterReplace(ServerLevel level) {
        ServerConfig.BREWING_MODE.set(BrewingMode.COEXIST);
    }

    @BeforeBatch(batch = "disabled_mode")
    public static void disable(ServerLevel level) {
        ServerConfig.BREWING_MODE.set(BrewingMode.DISABLED);
    }

    @AfterBatch(batch = "disabled_mode")
    public static void restoreAfterDisable(ServerLevel level) {
        ServerConfig.BREWING_MODE.set(BrewingMode.COEXIST);
    }

    private static ItemStack potion(Item item, net.minecraft.core.Holder<Potion> potion) {
        return PotionContents.createItemStack(item, potion);
    }

    private static BrewingStandBlockEntity stand(GameTestHelper h, ItemStack ingredient, ItemStack... bottles) {
        h.setBlock(STAND, Blocks.BREWING_STAND);
        BrewingStandBlockEntity stand = (BrewingStandBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(STAND));
        for (int i = 0; i < bottles.length; i++) stand.setItem(i, bottles[i]);
        stand.setItem(3, ingredient);
        stand.setItem(4, new ItemStack(Items.BLAZE_POWDER));
        return stand;
    }

    private static CompoundTag state(BrewingStandBlockEntity stand) {
        return stand.saveWithoutMetadata(TestSupport.regs());
    }

    // ---- COEXIST (default batch) ----

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void coexistLeavesTheStandAlone(GameTestHelper h) {
        BrewingStandBlockEntity stand = stand(h, new ItemStack(Items.NETHER_WART), TestSupport.water(), TestSupport.water(), TestSupport.water());
        h.succeedWhen(() -> {
            for (int i = 0; i < 3; i++) h.assertTrue(TestSupport.potion(stand.getItem(i)) == Potions.AWKWARD, "the stand brewed Awkward " + i);
            h.assertTrue(stand.getItem(3).isEmpty(), "and used its wart");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void standModifiersKeepLineageAtTheBaseline(GameTestHelper h) {
        ItemStack graded = potion(Items.POTION, Potions.SWIFTNESS);
        BrewingMetadata in = new BrewingMetadata(90, 95, 94, 0x5157L, 1, UUID.randomUUID(), "Brewer", null, "Label", null);
        BrewingMetadata.write(graded, in);
        BrewingStandBlockEntity stand = stand(h, new ItemStack(Items.REDSTONE), graded.copy());
        h.succeedWhen(() -> {
            ItemStack out = stand.getItem(0);
            h.assertTrue(TestSupport.potion(out) == Potions.LONG_SWIFTNESS, "the stand made long Swiftness");
            BrewingMetadata meta = BrewingMetadata.read(out).orElseThrow(() -> new IllegalStateException("metadata lost at the stand"));
            h.assertTrue(meta.quality() == 50 && meta.lineage() == in.lineage() && meta.purifications() == 1,
                    "no new score at the stand: baseline quality, same lineage and purification count (" + meta.quality() + ")");
            h.assertTrue(meta.label() == null, "a changed potion drops its label");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void standContainerStepsKeepQuality(GameTestHelper h) {
        ItemStack graded = potion(Items.POTION, Potions.SWIFTNESS);
        BrewingMetadata in = new BrewingMetadata(90, 95, 94, 0x5158L, 0, UUID.randomUUID(), "Brewer", null, "Label", null);
        BrewingMetadata.write(graded, in);
        BrewingStandBlockEntity stand = stand(h, new ItemStack(Items.GUNPOWDER), graded.copy());
        h.succeedWhen(() -> {
            ItemStack out = stand.getItem(0);
            h.assertTrue(out.is(Items.SPLASH_POTION) && TestSupport.potion(out) == Potions.SWIFTNESS, "a splash Swiftness");
            BrewingMetadata meta = BrewingMetadata.read(out).orElseThrow(() -> new IllegalStateException("metadata lost at the stand"));
            h.assertTrue(meta.quality() == 94 && "Label".equals(meta.label()), "the same potion in a new container keeps its quality and label");
        });
    }

    // ---- REPLACE_COVERED ----

    @GameTest(template = "empty", timeoutTicks = 200, batch = "replace_covered")
    public static void aCoveredStandNeverStarts(GameTestHelper h) {
        h.assertTrue(ServerConfig.brewingMode() == BrewingMode.REPLACE_COVERED, "batch mode");
        // Cold stand (fuel == 0, blaze powder in slot 4): must NOT consume blaze powder or start timer (§3.5).
        BrewingStandBlockEntity coldStand = stand(h, new ItemStack(Items.NETHER_WART), TestSupport.water(), TestSupport.water(), TestSupport.water());
        // Already-primed stand (fuel == 20): must keep Fuel == 20 and never start timer.
        BlockPos primedPos = STAND.east(2);
        h.setBlock(primedPos, Blocks.BREWING_STAND);
        BrewingStandBlockEntity primedStand = (BrewingStandBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(primedPos));
        for (int i = 0; i < 3; i++) primedStand.setItem(i, TestSupport.water());
        primedStand.setItem(3, new ItemStack(Items.NETHER_WART));
        CompoundTag primeTag = primedStand.saveWithoutMetadata(TestSupport.regs());
        primeTag.putByte("Fuel", (byte) 20);
        primedStand.loadWithComponents(primeTag, TestSupport.regs());

        NonNullList<ItemStack> items = NonNullList.withSize(5, ItemStack.EMPTY);
        for (int i = 0; i < 3; i++) items.set(i, TestSupport.water());
        items.set(3, new ItemStack(Items.NETHER_WART));
        h.assertTrue(net.neoforged.neoforge.event.EventHooks.onPotionAttemptBrew(items), "the PotionBrewEvent.Pre backstop cancels a covered brew");
        h.runAfterDelay(60, () -> {
            CompoundTag coldTag = state(coldStand);
            h.assertTrue(coldTag.getShort("BrewTime") == 0, "cold stand never started its timer");
            h.assertTrue(coldTag.getByte("Fuel") == 0, "cold stand did not prime blaze powder: " + coldTag.getByte("Fuel"));
            h.assertTrue(coldStand.getItem(4).is(Items.BLAZE_POWDER) && coldStand.getItem(4).getCount() == 1,
                    "cold stand blaze powder untouched: " + coldStand.getItem(4));
            h.assertTrue(coldStand.getItem(3).getCount() == 1, "the wart is untouched");
            for (int i = 0; i < 3; i++) h.assertTrue(TestSupport.potion(coldStand.getItem(i)) == Potions.WATER, "still water " + i);

            CompoundTag primedAfter = state(primedStand);
            h.assertTrue(primedAfter.getShort("BrewTime") == 0, "primed stand never started its timer");
            h.assertTrue(primedAfter.getByte("Fuel") == 20, "primed stand kept all 20 fuel charges: " + primedAfter.getByte("Fuel"));
            h.assertTrue(primedStand.getItem(3).getCount() == 1, "primed stand wart untouched");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "replace_covered")
    public static void uncoveredModifiersStillBrew(GameTestHelper h) {
        BrewingStandBlockEntity stand = stand(h, new ItemStack(Items.REDSTONE), potion(Items.POTION, Potions.SWIFTNESS));
        h.succeedWhen(() -> h.assertTrue(TestSupport.potion(stand.getItem(0)) == Potions.LONG_SWIFTNESS,
                "modifiers stay at the stand unless replaceModifiers is on"));
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "replace_covered")
    public static void aMixedCyclePassesThroughWhole(GameTestHelper h) {
        // Water + glowstone (Thick, covered) beside Swiftness + glowstone (a modifier, not covered): the stand brews both.
        BrewingStandBlockEntity stand = stand(h, new ItemStack(Items.GLOWSTONE_DUST), TestSupport.water(), potion(Items.POTION, Potions.SWIFTNESS));
        h.succeedWhen(() -> {
            h.assertTrue(TestSupport.potion(stand.getItem(0)) == Potions.THICK, "the covered bottle was brewed with the rest");
            h.assertTrue(TestSupport.potion(stand.getItem(1)) == Potions.STRONG_SWIFTNESS, "and the uncovered one");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1200, batch = "replace_covered")
    public static void theKettleStillBrewsCoveredPotions(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        TestSupport.load(kettle, 3, 1, new ItemStack(Items.NETHER_WART), new ItemStack(Items.SUGAR));
        FakePlayer player = TestSupport.player(h, "Replacer");
        TestSupport.openKettle(player, kettle);
        kettle.startBrew(player, TestSupport.plan(h, kettle, KettleGameTests.SWIFTNESS).key(), 1F, 1F);
        TestSupport.driveKettle(h, player, com.otectus.immersivebrewing.testing.KettleTender.competent());
        h.succeedWhen(() -> {
            h.assertTrue(kettle.ledger() == null, "still brewing");
            h.assertTrue(TestSupport.potion(kettle.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK)) == Potions.SWIFTNESS, "brewed at the Kettle");
        });
    }

    // ---- DISABLED ----

    @GameTest(template = "empty", timeoutTicks = 200, batch = "disabled_mode")
    public static void disabledRefusesNewJobsButResumesSealedOnes(GameTestHelper h) {
        h.assertTrue(ServerConfig.disabled(), "batch mode");
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        TestSupport.load(kettle, 3, 1, new ItemStack(Items.NETHER_WART), new ItemStack(Items.SUGAR));
        FakePlayer player = TestSupport.player(h, "Late");
        TestSupport.openKettle(player, kettle);
        kettle.startBrew(player, TestSupport.plan(h, kettle, KettleGameTests.SWIFTNESS).key(), 1F, 1F);
        h.assertTrue(kettle.ledger() == null && !TestSupport.working(player), "no new job while disabled");
        h.assertTrue(TestSupport.count(kettle, BrewersKettleBlockEntity.RACK, 6, Items.POTION) == 3, "nothing reserved");

        // A batch sealed before the switch still resumes.
        ServerConfig.BREWING_MODE.set(BrewingMode.COEXIST);
        kettle.startBrew(player, TestSupport.plan(h, kettle, KettleGameTests.SWIFTNESS).key(), 1F, 1F);
        ServerConfig.BREWING_MODE.set(BrewingMode.DISABLED);
        TestSupport.driveKettle(h, player, com.otectus.immersivebrewing.testing.KettleTender.competent());
        h.runAfterDelay(90, () -> {
            TestSupport.seal(player);
            h.assertTrue(kettle.ledger() != null && kettle.ledger().state() == JobState.SEALED, "sealed");
            TestSupport.unseal(player, kettle);
            h.assertTrue(TestSupport.working(player), "a sealed batch resumes even while disabled");
            TestSupport.seal(player);
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "replace_covered")
    public static void replaceModifiersBlocksSplashAndLingeringAtStand(GameTestHelper h) {
        boolean orig = ServerConfig.REPLACE_MODIFIERS.get();
        PlanIndex.invalidate();
        try {
            ServerConfig.REPLACE_MODIFIERS.set(false);
            PlanIndex.invalidate();
            NonNullList<ItemStack> splashItems = NonNullList.withSize(5, ItemStack.EMPTY);
            splashItems.set(0, potion(Items.POTION, Potions.SWIFTNESS));
            splashItems.set(3, new ItemStack(Items.GUNPOWDER));
            h.assertTrue(!BrewingStandGuard.blocks(TestSupport.brewing(), splashItems) && !net.neoforged.neoforge.event.EventHooks.onPotionAttemptBrew(splashItems),
                    "replaceModifiers=false permits Gunpowder -> Splash at the stand");

            NonNullList<ItemStack> lingerItems = NonNullList.withSize(5, ItemStack.EMPTY);
            lingerItems.set(0, potion(Items.SPLASH_POTION, Potions.SWIFTNESS));
            lingerItems.set(3, new ItemStack(Items.DRAGON_BREATH));
            h.assertTrue(!BrewingStandGuard.blocks(TestSupport.brewing(), lingerItems) && !net.neoforged.neoforge.event.EventHooks.onPotionAttemptBrew(lingerItems),
                    "replaceModifiers=false permits Dragon's Breath -> Lingering at the stand");

            ServerConfig.REPLACE_MODIFIERS.set(true);
            PlanIndex.invalidate();
            h.assertTrue(BrewingStandGuard.blocks(TestSupport.brewing(), splashItems) && net.neoforged.neoforge.event.EventHooks.onPotionAttemptBrew(splashItems),
                    "replaceModifiers=true blocks covered Gunpowder -> Splash at the stand");
            h.assertTrue(BrewingStandGuard.blocks(TestSupport.brewing(), lingerItems) && net.neoforged.neoforge.event.EventHooks.onPotionAttemptBrew(lingerItems),
                    "replaceModifiers=true blocks covered Dragon's Breath -> Lingering at the stand");
        } finally {
            ServerConfig.REPLACE_MODIFIERS.set(orig);
            PlanIndex.invalidate();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void standBrewWithCustomNbtResetsQualityAndPotionSpecEnforcesCanonical(GameTestHelper h) {
        ItemStack in = potion(Items.POTION, Potions.SWIFTNESS);
        BrewingMetadata metaIn = new BrewingMetadata(90, 95, 94, 0x5159L, 1, UUID.randomUUID(), "Brewer", null, "Custom", null);
        BrewingMetadata.write(in, metaIn);

        // Container conversion that mutates CustomPotionEffects or adds custom NBT must drop quality to 50 & clear label.
        ItemStack outWithCustomTag = potion(Items.SPLASH_POTION, Potions.SWIFTNESS);
        TestSupport.editCustomTag(outWithCustomTag, t -> t.putBoolean("Subtle", true));

        ItemStack outWithCustomEffect = potion(Items.SPLASH_POTION, Potions.SWIFTNESS);
        TestSupport.setCustomEffects(outWithCustomEffect, List.of(new MobEffectInstance(MobEffects.LUCK, 200)));

        NonNullList<ItemStack> before = NonNullList.withSize(5, ItemStack.EMPTY);
        before.set(0, in.copy());
        before.set(1, in.copy());
        // An anvil-renamed graded potion: vanilla mixing drops the name, which is cosmetic and must not cost the quality.
        ItemStack renamed = in.copy();
        renamed.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Morning Draught"));
        before.set(2, renamed);
        before.set(3, new ItemStack(Items.GUNPOWDER));
        StandBrewEvents.onPre(new PotionBrewEvent.Pre(before));

        NonNullList<ItemStack> after = NonNullList.withSize(5, ItemStack.EMPTY);
        after.set(0, outWithCustomTag);
        after.set(1, outWithCustomEffect);
        after.set(2, potion(Items.SPLASH_POTION, Potions.SWIFTNESS));
        StandBrewEvents.onPost(new PotionBrewEvent.Post(after));

        BrewingMetadata mRenamed = BrewingMetadata.read(after.get(2)).orElseThrow();
        h.assertTrue(mRenamed.quality() == metaIn.quality(),
                "a renamed graded potion keeps its quality through a container-only conversion: " + mRenamed);

        BrewingMetadata mTag = BrewingMetadata.read(after.get(0)).orElseThrow();
        h.assertTrue(mTag.quality() == 50 && mTag.label() == null && mTag.lineage() == metaIn.lineage() && mTag.purifications() == 1,
                "mutated custom NBT resets stand quality to 50 and clears label: " + mTag);
        BrewingMetadata mFx = BrewingMetadata.read(after.get(1)).orElseThrow();
        h.assertTrue(mFx.quality() == 50 && mFx.label() == null && mFx.lineage() == metaIn.lineage() && mFx.purifications() == 1,
                "mutated CustomPotionEffects resets stand quality to 50 and clears label: " + mFx);

        PotionSpec canonicalSplash = new PotionSpec(Items.SPLASH_POTION, Potions.SWIFTNESS, PotionSpec.Match.CANONICAL, false);
        h.assertTrue(canonicalSplash.accepts(potion(Items.SPLASH_POTION, Potions.SWIFTNESS), in),
                "Match.CANONICAL accepts canonical Splash Swiftness");
        h.assertTrue(!canonicalSplash.accepts(outWithCustomTag, in),
                "Match.CANONICAL rejects foreign NBT tag {Subtle: 1b}");
        h.assertTrue(!canonicalSplash.accepts(outWithCustomEffect, in),
                "Match.CANONICAL rejects CustomPotionEffects");
        PotionSpec canonicalSame = new PotionSpec(Items.SPLASH_POTION, null, PotionSpec.Match.CANONICAL, true);
        h.assertTrue(!canonicalSame.accepts(outWithCustomEffect, potion(Items.POTION, Potions.SWIFTNESS)),
                "Match.CANONICAL with same=true rejects mutated custom effects");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "replace_covered")
    public static void nbtDivergentReagentAndUncertainWinnerFailOpenToStand(GameTestHelper h) {
        // An NBT-variant reagent that produces a different output from Kettle's validated recipe must fail open (§3.5).
        ItemStack specialSugar = new ItemStack(Items.SUGAR);
        TestSupport.editCustomTag(specialSugar, t -> t.putBoolean("CustomSpecialVariant", true));
        ItemStack awkward = potion(Items.POTION, Potions.AWKWARD);
        ItemStack divergentOutput = potion(Items.POTION, Potions.REGENERATION);
        var coverage = com.otectus.immersivebrewing.recipe.CoverageIndex.server();
        PlanIndex.get(h.getLevel().getServer().getRecipeManager());
        coverage = com.otectus.immersivebrewing.recipe.CoverageIndex.server();
        h.assertTrue(coverage.coversLive(awkward, new ItemStack(Items.SUGAR), potion(Items.POTION, Potions.SWIFTNESS), false),
                "plain Awkward + Sugar -> Swiftness is covered");
        h.assertTrue(!coverage.coversLive(awkward, specialSugar, divergentOutput, false),
                "NBT-variant Sugar producing divergent Regeneration fails open to the stand");
        h.succeed();
    }

    private ReplacementModeGameTests() {}
}
