package com.otectus.immersivebrewing.test;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.batch.Operation;
import com.otectus.immersivebrewing.blockentity.BatchStaging;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.item.KitData;
import com.otectus.immersivebrewing.network.packet.BatchActionC2S;
import com.otectus.immersivebrewing.network.packet.BatchPreviewS2C;
import com.otectus.immersivebrewing.network.packet.PlanListS2C;
import com.otectus.immersivebrewing.network.packet.StationActionC2S;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.recipe.BrewPlan;
import com.otectus.immersivebrewing.recipe.InfusionRecipe;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.recipe.PlanKey;
import com.otectus.immersivebrewing.recipe.QuickFinishing;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.registry.ModRecipeTypes;
import com.otectus.immersivebrewing.session.SessionManager;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.BYPRODUCT;
import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.FUEL;
import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.PADDLE;
import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.RACK;
import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.TRAY;
import static com.otectus.immersivebrewing.test.TestSupport.STATION;

/** Focused regressions for the 1.1 batch transaction, passive finishing and incremental plan catalog. */
@GameTestHolder(ImmersiveBrewing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class Workflow110GameTests {
    private static final int CATALOG_WORK_CAP = 32_768;

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void stagingPreviewPrepareCarrierAndReplayAreAtomic(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = TestSupport.player(h, "BatchStager");
        BrewPlan plan = catalogPlan(h, TestSupport.water(), p -> samePotion(p.output(), Items.POTION, Potions.SWIFTNESS));

        int[] servings = {1, 3, 4, 6};
        int[] reagentCosts = {1, 1, 2, 2};
        int[] fuelCosts = {2, 2, 4, 4};
        for (int i = 0; i < servings.length; i++) {
            int expectedReagentCost = reagentCosts[i];
            List<BrewPlan.Cost> costs = plan.costs(servings[i]);
            h.assertTrue(costs.size() == 2, "Swiftness has wart and sugar costs at " + servings[i]);
            h.assertTrue(costs.stream().allMatch(c -> c.count() == expectedReagentCost),
                    "actual reagent cost at " + servings[i] + " servings is " + expectedReagentCost + ": " + costs);
            h.assertTrue(plan.fuelCharges(servings[i]) == fuelCosts[i],
                    "actual fuel cost at " + servings[i] + " servings is " + fuelCosts[i]);
        }

        ItemStack carrier = new ItemStack(ModItems.BATCH_CARRIER.get());
        List<ItemStack> carried = CarrierContents.read(carrier);
        carried.set(0, TestSupport.water());
        carried.set(1, TestSupport.water());
        CarrierContents.write(carrier, carried);
        player.getInventory().setItem(0, carrier);
        for (int i = 1; i <= 4; i++) player.getInventory().setItem(i, TestSupport.water());
        player.getInventory().setItem(5, new ItemStack(Items.NETHER_WART, 2));
        player.getInventory().setItem(6, new ItemStack(Items.SUGAR, 2));
        player.getInventory().setItem(7, new ItemStack(Items.BLAZE_POWDER));
        player.getInventory().setItem(8, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
        var profile = plan.costs(6).stream().map(BrewPlan.Cost::preparationProfile).filter(java.util.Objects::nonNull)
                .findFirst().orElse(BrewingDefinitions.GENERIC_PROFILE);
        ItemStack untouchedKit = new KitData(new ItemStack(Items.SUGAR), 1, profile, 91).toStack(1);
        player.getInventory().setItem(9, untouchedKit.copy());

        String before = ownership(kettle, player);
        long revision = BatchStaging.revision(kettle, player);
        BatchStaging.Preview preview = BatchStaging.preview(kettle, player, plan, 6, BatchStaging.Kits.RAW, 0);
        h.assertTrue(preview.ready(), "six-bottle preview is ready: " + preview.problem());
        h.assertTrue(revision == BatchStaging.revision(kettle, player) && before.equals(ownership(kettle, player)),
                "preview does not mutate station, player, carrier, fuel, or tool ownership");

        BatchStaging.Preview prepared = BatchStaging.prepare(kettle, player, plan, 6, BatchStaging.Kits.RAW, 0, revision);
        h.assertTrue(prepared.ready(), "prepare commits the preview");
        h.assertTrue(TestSupport.count(kettle, RACK, 6, Items.POTION) == 6, "all six exact bottles moved to the rack");
        h.assertTrue(TestSupport.count(kettle, TRAY, 6, Items.NETHER_WART) == 2
                        && TestSupport.count(kettle, TRAY, 6, Items.SUGAR) == 2,
                "six servings stage the exact two wart and two sugar cost");
        h.assertTrue(kettle.inventory().getStackInSlot(FUEL).is(Items.BLAZE_POWDER)
                        && kettle.inventory().getStackInSlot(PADDLE).is(ModItems.WOODEN_BREWING_PADDLE.get()),
                "fuel and paddle move to their direct slots");
        h.assertTrue(CarrierContents.read(player.getInventory().getItem(0)).stream().allMatch(ItemStack::isEmpty),
                "the explicitly selected carrier supplied exactly its two bottles");
        h.assertTrue(ItemStack.matches(player.getInventory().getItem(9), untouchedKit), "RAW mode preserves prepared kits exactly");

        String committed = ownership(kettle, player);
        long committedRevision = BatchStaging.revision(kettle, player);
        BatchStaging.Preview replay = BatchStaging.prepare(kettle, player, plan, 6, BatchStaging.Kits.RAW, 0, revision);
        h.assertTrue(!replay.ready(), "a replay with the spent revision is rejected");
        h.assertTrue(committedRevision == BatchStaging.revision(kettle, player) && committed.equals(ownership(kettle, player)),
                "stale prepare is a complete no-op");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void stagingFullInventoryFailureIsAtomic(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = TestSupport.player(h, "FullBatchStager");
        BrewPlan plan = catalogPlan(h, TestSupport.water(), p -> samePotion(p.output(), Items.POTION, Potions.SWIFTNESS));
        for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.DIAMOND_SWORD));
        for (int i = 0; i < 6; i++) player.getInventory().setItem(i, TestSupport.water());
        player.getInventory().setItem(6, new ItemStack(Items.NETHER_WART, 2));
        player.getInventory().setItem(7, new ItemStack(Items.SUGAR, 2));
        player.getInventory().setItem(8, new ItemStack(Items.BLAZE_POWDER));
        player.getInventory().setItem(9, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
        // Fourteen unrelated, unstackable station-owned items must be returned, but consuming the requested player
        // inputs only frees ten ordinary inventory slots.
        for (int i = 0; i <= PADDLE; i++) kettle.inventory().setStackInSlot(i, new ItemStack(Items.DIAMOND_SWORD));

        String before = ownership(kettle, player);
        long revision = BatchStaging.revision(kettle, player);
        BatchStaging.Preview preview = BatchStaging.preview(kettle, player, plan, 6, BatchStaging.Kits.RAW, -1);
        h.assertTrue(!preview.ready(), "full destination inventory refuses the draft");
        h.assertTrue(before.equals(ownership(kettle, player)) && revision == BatchStaging.revision(kettle, player),
                "failed preview changes no owner");
        BatchStaging.Preview prepare = BatchStaging.prepare(kettle, player, plan, 6, BatchStaging.Kits.RAW, -1, revision);
        h.assertTrue(!prepare.ready() && before.equals(ownership(kettle, player)), "failed prepare is also atomic");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void stagingDoesNotSplitOneMultiGroupKitAcrossRepeatedSteps(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = TestSupport.player(h, "RepeatedKitStager");
        BrewPlan base = catalogPlan(h, TestSupport.water(), p -> samePotion(p.output(), Items.POTION, Potions.SWIFTNESS));
        BrewPlan.Step step = base.steps().get(0);
        BrewPlan repeated = new BrewPlan(base.key(), base.input(), List.of(step, step), step.after(),
                base.brewProfile(), base.maxServings(), base.contextual());
        var profile = step.spec().preparationProfile() == null ? BrewingDefinitions.GENERIC_PROFILE : step.spec().preparationProfile();
        player.getInventory().setItem(0, TestSupport.water());
        player.getInventory().setItem(1, new KitData(new ItemStack(step.reagent()), 2, profile, 80).toStack(1));
        player.getInventory().setItem(2, new ItemStack(Items.BLAZE_POWDER));
        player.getInventory().setItem(3, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));

        BatchStaging.Preview shortPreview = BatchStaging.preview(kettle, player, repeated, 1, BatchStaging.Kits.PRESERVE_BEST, -1);
        h.assertTrue(!shortPreview.ready(), "one groups-2 kit cannot split across two independent one-cost steps");
        h.assertTrue(kettle.inventory().getStackInSlot(TRAY).isEmpty() && player.getInventory().getItem(1).getCount() == 1,
                "the rejected repeated-step preview is non-mutating");

        player.getInventory().setItem(1, new KitData(new ItemStack(step.reagent()), 2, profile, 80).toStack(2));
        long revision = BatchStaging.revision(kettle, player);
        BatchStaging.Preview exact = BatchStaging.preview(kettle, player, repeated, 1, BatchStaging.Kits.PRESERVE_BEST, -1);
        h.assertTrue(exact.ready(), "two groups-2 kits satisfy two independent repeated steps");
        BatchStaging.Preview committed = BatchStaging.prepare(kettle, player, repeated, 1,
                BatchStaging.Kits.PRESERVE_BEST, -1, revision);
        h.assertTrue(committed.ready() && TestSupport.count(kettle, TRAY, 6, ModItems.PREPARED_REAGENT_KIT.get()) == 2,
                "prepare stages one indivisible kit for each repeated step");
        h.assertTrue(kettle.check(repeated, 1).missing() == null, "reservation agrees with the staged allocation");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void quickFinishingGroupedReturnsBlockAndRecoverExactly(GameTestHelper h) {
        net.minecraft.world.item.Item priorRemainder = net.neoforged.fml.util.ObfuscationReflectionHelper
                .getPrivateValue(net.minecraft.world.item.Item.class, Items.DRAGON_BREATH, "craftingRemainingItem");
        net.neoforged.fml.util.ObfuscationReflectionHelper
                .setPrivateValue(net.minecraft.world.item.Item.class, Items.DRAGON_BREATH, Items.GLASS_BOTTLE, "craftingRemainingItem");
        try {
            BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
            FakePlayer player = TestSupport.player(h, "GroupedQuickFinisher");
            ItemStack splash = PotionContents.createItemStack(Items.SPLASH_POTION, Potions.SWIFTNESS);
            kettle.inventory().setStackInSlot(RACK, splash);
            kettle.inventory().setStackInSlot(TRAY, new KitData(new ItemStack(Items.DRAGON_BREATH), 4,
                    ImmersiveBrewing.id("dragon_breath"), 77).toStack(1));
            kettle.inventory().setStackInSlot(FUEL, new ItemStack(Items.BLAZE_POWDER));
            BrewPlan lingering = catalogPlan(h, splash, p -> samePotion(p.output(), Items.LINGERING_POTION, Potions.SWIFTNESS));
            BatchStaging.Preview transaction = BatchStaging.preview(kettle, player, lingering, 1,
                    BatchStaging.Kits.PRESERVE_BEST, -1);
            int stagedReturns = transaction.remainders().stream().filter(s -> s.is(Items.GLASS_BOTTLE))
                    .mapToInt(ItemStack::getCount).sum();
            h.assertTrue(transaction.ready() && stagedReturns == 4,
                    "transaction preview and eventual commit agree on four grouped-kit returns");

            for (int i = 0; i < 3; i++) kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.BYPRODUCT + i,
                    new ItemStack(Items.GLASS_BOTTLE, 63));
            var blocked = kettle.describePlan(player, lingering, 1);
            h.assertTrue(blocked != null && blocked.missing() != null && !blocked.finishReady(),
                    "four owed bottles fail preflight when only three shelf spaces remain");
            kettle.startFinishing(player, lingering.key());
            h.assertTrue(kettle.ledger() == null, "failed preflight reserves no potion, kit, or fuel");

            for (int i = 0; i < 3; i++) kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.BYPRODUCT + i, ItemStack.EMPTY);
            var ready = kettle.describePlan(player, lingering, 1);
            int previewReturns = ready == null ? 0 : ready.remainders().entries().stream()
                    .filter(e -> e.icon().is(Items.GLASS_BOTTLE))
                    .mapToInt(com.otectus.immersivebrewing.network.DisplayStacks.Entry::total).sum();
            h.assertTrue(ready != null && ready.finishReady() && previewReturns == 4,
                    "preview exposes the exact four returns represented by the groups-4 kit");
            kettle.startFinishing(player, lingering.key());
            h.assertTrue(kettle.ledger() != null && kettle.ledger().reserved().size() == 1,
                    "finishing owns the one indivisible groups-4 kit");
            TestSupport.finishByHand(player, kettle);

            for (int i = 0; i < 3; i++) kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.BYPRODUCT + i,
                    new ItemStack(Items.DIAMOND_SWORD));
            for (int i = 0; i < 2_000 && kettle.ledger() != null && kettle.ledger().state() == JobState.RUNNING; i++) kettle.serverTick();
            h.assertTrue(kettle.ledger() != null && kettle.ledger().state() == JobState.RECOVERY
                            && "recovery.immersive_brewing.output_blocked".equals(kettle.ledger().recoveryReason()),
                    "a shelf filled after reservation holds every owned item");
            for (int i = 0; i < 3; i++) kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.BYPRODUCT + i, ItemStack.EMPTY);
            kettle.revalidateRecovery();
            h.assertTrue(kettle.ledger().state() == JobState.SEALED, "freeing shelf room revalidates the held ledger");
            kettle.resume(player);
            kettle.serverTick();
            h.assertTrue(kettle.ledger() == null
                            && TestSupport.count(kettle, BrewersKettleBlockEntity.BYPRODUCT, 3, Items.GLASS_BOTTLE) == 4,
                    "resumed finishing commits exactly four owed bottles once");
            h.succeed();
        } finally {
            net.neoforged.fml.util.ObfuscationReflectionHelper
                    .setPrivateValue(net.minecraft.world.item.Item.class, Items.DRAGON_BREATH, priorRemainder, "craftingRemainingItem");
        }
    }

    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void manualBrewReturnsEveryContainerOwnedByGroupedKit(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = TestSupport.player(h, "GroupedManualBrewer");
        ItemStack splash = PotionContents.createItemStack(Items.SPLASH_POTION, Potions.SWIFTNESS);
        kettle.inventory().setStackInSlot(RACK, splash);
        kettle.inventory().setStackInSlot(TRAY, new KitData(new ItemStack(Items.DRAGON_BREATH), 2,
                ImmersiveBrewing.id("dragon_breath"), 73).toStack(1));
        kettle.inventory().setStackInSlot(FUEL, new ItemStack(Items.BLAZE_POWDER));
        kettle.inventory().setStackInSlot(PADDLE, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
        BrewPlan lingering = catalogPlan(h, splash, p -> samePotion(p.output(), Items.LINGERING_POTION, Potions.SWIFTNESS));
        int expectedReturns = new ItemStack(Items.DRAGON_BREATH).hasCraftingRemainingItem() ? 2 : 0;
        int preflightReturns = kettle.check(lingering, 1).remainders().stream().filter(s -> s.is(Items.GLASS_BOTTLE))
                .mapToInt(ItemStack::getCount).sum();
        h.assertTrue(preflightReturns == expectedReturns && kettle.check(lingering, 1).missing() == null,
                "manual preflight accounts for both containers owned by a groups-2 kit");
        TestSupport.openKettle(player, kettle);
        kettle.startBrew(player, lingering.key(), 1, 1);
        h.assertTrue(kettle.ledger() != null && kettle.ledger().reserved().size() == 1,
                "manual brew reserves the one indivisible kit");
        TestSupport.driveKettle(h, player, com.otectus.immersivebrewing.testing.KettleTender.competent());
        h.succeedWhen(() -> {
            h.assertTrue(kettle.ledger() == null, "manual grouped-kit brew still running");
            h.assertTrue(kettle.inventory().getStackInSlot(RACK).is(Items.LINGERING_POTION),
                    "manual grouped-kit brew produces its validated output");
            h.assertTrue(TestSupport.count(kettle, BrewersKettleBlockEntity.BYPRODUCT, 3, Items.GLASS_BOTTLE) == expectedReturns,
                    "manual completion returns both accounted containers exactly once");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1800)
    public static void schemaOneContainerStepDerivesPreservationProofAfterReload(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = TestSupport.player(h, "LegacyContainerBrewer");
        ItemStack splash = PotionContents.createItemStack(Items.SPLASH_POTION, Potions.SWIFTNESS);
        TestSupport.setCustomEffects(splash, List.of(new MobEffectInstance(MobEffects.NIGHT_VISION, 777, 1)));
        TestSupport.editCustomTag(splash, t -> t.putString("foreign_mod_payload", "legacy-keep"));
        BrewingMetadata originalMeta = new BrewingMetadata(88, 76, 82, 0x55AA7711L, 2, UUID.randomUUID(),
                "Legacy Brewer", "Legacy Refiner", "Legacy Label", "Legacy Note");
        BrewingMetadata.write(splash, originalMeta);
        kettle.inventory().setStackInSlot(RACK, splash);
        kettle.inventory().setStackInSlot(TRAY, new ItemStack(Items.DRAGON_BREATH));
        kettle.inventory().setStackInSlot(FUEL, new ItemStack(Items.BLAZE_POWDER));
        kettle.inventory().setStackInSlot(PADDLE, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
        BrewPlan lingering = catalogPlan(h, splash, p -> samePotion(p.output(), Items.LINGERING_POTION, Potions.SWIFTNESS));
        // A batch saved by 1.1 mid-reaction (legacy simulation arrays), then rewritten as a schema-1 ledger without the
        // container-role marker, exactly as the oldest saves hold it.
        BrewersKettleBlockEntity legacy = LegacyFixtures.sealedBrew(h, kettle, player, lingering, 100);
        long[] progress = legacy.ledger().simState().clone();
        h.assertTrue(progress.length > 0 && legacy.ledger().legacy(), "legacy fixture has real saved simulation progress");
        CompoundTag saved = legacy.saveWithFullMetadata(TestSupport.regs());
        saved.getCompound("Ledger").putInt("schema", 1);
        saved.getCompound("Ledger").getCompound("snapshot").getList("steps", Tag.TAG_COMPOUND).getCompound(0).remove("container");
        BlockPos pos = legacy.getBlockPos();
        h.getLevel().setBlockEntity(BlockEntity.loadStatic(pos, legacy.getBlockState(), saved, TestSupport.regs()));
        BrewersKettleBlockEntity loaded0 = (BrewersKettleBlockEntity) h.getLevel().getBlockEntity(pos);
        h.assertTrue(loaded0 != null && loaded0.ledger() != null && loaded0.ledger().state() == JobState.SEALED,
                "schema-1 step without the role marker reloads sealed");
        h.assertTrue(java.util.Arrays.equals(progress, loaded0.ledger().simState()),
                "migration does not reroll or alter saved simulation state");
        BrewersKettleBlockEntity[] resumed = {null};
        h.runAfterDelay(5, () -> {
            TestSupport.openKettle(player, loaded0);
            loaded0.resume(player);
            h.assertTrue(TestSupport.session(player).isPresent(), "the legacy batch resumes through its original interface");
            resumed[0] = loaded0;
        });
        TestSupport.driveLegacyKettle(h, player, com.otectus.immersivebrewing.testing.KettleBot.competent());
        h.succeedWhen(() -> {
                BrewersKettleBlockEntity loaded = resumed[0];
                h.assertTrue(loaded != null, "legacy container job has not resumed yet");
                h.assertTrue(loaded.ledger() == null, "legacy container job still running");
                ItemStack result = loaded.inventory().getStackInSlot(RACK);
                h.assertTrue(result.is(Items.LINGERING_POTION)
                                && "legacy-keep".equals(TestSupport.customTag(result).getString("foreign_mod_payload"))
                                && PotionContentsService.customEffects(result).size() == 1,
                        "derived legacy container proof preserves foreign NBT and custom effects");
                BrewingMetadata metadata = BrewingMetadata.read(result).orElseThrow();
                h.assertTrue(metadata.lineage() == originalMeta.lineage() && metadata.purifications() == 2
                                && "Legacy Label".equals(metadata.label()) && "Legacy Note".equals(metadata.note()),
                        "legacy lineage, purification history and labels survive completion");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void quickFinishingPreservesPotionAndCompletesOnceAcrossRecovery(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = TestSupport.player(h, "QuickFinisher");
        ItemStack original = PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS);
        TestSupport.setCustomEffects(original, List.of(new MobEffectInstance(MobEffects.NIGHT_VISION, 1_234, 2)));
        BrewingMetadata metadata = new BrewingMetadata(100, 100, 100, 0x1A2B3C4DL, 2, UUID.randomUUID(),
                "Brewer", "Refiner", "Expedition", "foreign effect kept");
        BrewingMetadata.write(original, metadata);
        TestSupport.editCustomTag(original, t -> t.putString("foreign_mod_payload", "keep-me"));
        CompoundTag expectedTag = TestSupport.customTag(original).copy();
        int resultsBefore = TestSupport.results(h, STATION);
        int experienceBefore = player.totalExperience;

        kettle.inventory().setStackInSlot(RACK, original.copy());
        kettle.inventory().setStackInSlot(TRAY, new ItemStack(Items.GUNPOWDER));
        kettle.inventory().setStackInSlot(FUEL, new ItemStack(Items.BLAZE_POWDER));
        BrewPlan splash = catalogPlan(h, original, p -> samePotion(p.output(), Items.SPLASH_POTION, Potions.SWIFTNESS));
        h.assertTrue(QuickFinishing.eligible(splash) && oneCost(splash, Items.GUNPOWDER), "splash is an eligible one-gunpowder finishing plan");
        kettle.startFinishing(player, splash.key());
        h.assertTrue(kettle.ledger() != null && kettle.ledger().operation() == Operation.FINISH
                        && kettle.ledger().reserved().size() == 1 && kettle.ledger().fuelCharges() == 1,
                "splash finishing owns one reagent and one fuel charge");
        TestSupport.finishByHand(player, kettle);
        runPassive(kettle, 2_000);
        ItemStack splashed = kettle.inventory().getStackInSlot(RACK);
        h.assertTrue(splashed.is(Items.SPLASH_POTION) && expectedTag.equals(TestSupport.customTag(splashed)),
                "Q100 schema-1 metadata, custom effects, foreign NBT, lineage, purification and label survive splash conversion");

        kettle.inventory().setStackInSlot(TRAY, new ItemStack(Items.DRAGON_BREATH));
        BrewPlan lingering = catalogPlan(h, splashed, p -> samePotion(p.output(), Items.LINGERING_POTION, Potions.SWIFTNESS));
        h.assertTrue(QuickFinishing.eligible(lingering) && oneCost(lingering, Items.DRAGON_BREATH),
                "lingering is an eligible one-breath finishing plan");
        kettle.startFinishing(player, lingering.key());
        h.assertTrue(kettle.ledger() != null && kettle.ledger().reserved().size() == 1 && kettle.ledger().fuelCharges() == 1,
                "lingering finishing owns one reagent and one fuel charge");
        TestSupport.finishByHand(player, kettle);
        for (int i = 0; i < 4; i++) kettle.serverTick();
        kettle.handleAction(player, StationActionC2S.Action.CANCEL_PASSIVE, 0);
        h.assertTrue(kettle.ledger().state() == JobState.SEALED, "finishing seals on request");
        CompoundTag progress = kettle.ledger().process().copy();
        h.assertTrue(progress.getDouble("settle") > 0 && progress.getDouble("settle") < 1, "with its settle part-way: " + progress);
        kettle.serverTick();
        h.assertTrue(kettle.ledger().process().equals(progress), "sealed finishing does not advance");

        BlockPos absolute = h.absolutePos(STATION);
        CompoundTag saved = kettle.saveWithFullMetadata(TestSupport.regs());
        h.getLevel().setBlockEntity(BlockEntity.loadStatic(absolute, kettle.getBlockState(), saved, TestSupport.regs()));
        BrewersKettleBlockEntity loaded = (BrewersKettleBlockEntity) h.getLevel().getBlockEntity(absolute);
        h.assertTrue(loaded != kettle && loaded.ledger() != null && loaded.ledger().state() == JobState.SEALED,
                "sealed finishing reloads with its exact ledger");
        loaded.openWorkingView(player);
        loaded.resume(player);
        h.assertTrue(loaded.ledger().state() == JobState.RUNNING, "reloaded finishing resumes");
        for (int i = 0; i < 3; i++) loaded.serverTick();

        h.getLevel().destroyBlock(absolute, true);
        List<net.minecraft.world.entity.item.ItemEntity> drops = TestSupport.drops(h, STATION);
        List<ItemStack> recoveries = TestSupport.droppedStacks(drops, ModItems.RECOVERY_BATCH.get());
        h.assertTrue(recoveries.size() == 1, "running finishing is packaged in exactly one recovery batch");
        ItemStack recovery = recoveries.get(0).copy();
        drops.forEach(Entity::discard);
        BrewersKettleBlockEntity recovered = TestSupport.kettle(h);
        h.assertTrue(TestSupport.use(player, recovered, recovery).isEmpty(), "the recovery batch installs once");
        h.assertTrue(recovered.ledger() != null && recovered.ledger().operation() == Operation.FINISH
                        && recovered.ledger().state() == JobState.SEALED,
                "installed finishing waits sealed with its fitting state, never progressing on its own");
        TestSupport.unseal(player, recovered);
        h.assertTrue(recovered.ledger().state() == JobState.RUNNING, "reopened, the closed fitting carries on settling");
        runPassive(recovered, 2_000);

        ItemStack result = recovered.inventory().getStackInSlot(RACK);
        h.assertTrue(result.is(Items.LINGERING_POTION) && expectedTag.equals(TestSupport.customTag(result)),
                "the recovered lingering potion retains the complete source payload");
        h.assertTrue(BrewingMetadata.read(result).orElseThrow().equals(metadata), "schema-1 quality and provenance are byte-stable");
        int expectedBottles = new ItemStack(Items.DRAGON_BREATH).hasCraftingRemainingItem() ? 1 : 0;
        h.assertTrue(TestSupport.count(recovered, BrewersKettleBlockEntity.BYPRODUCT, 3, Items.GLASS_BOTTLE) == expectedBottles,
                "dragon breath returns its active crafting remainder");
        String completed = ownership(recovered, player);
        for (int i = 0; i < 40; i++) recovered.serverTick();
        h.assertTrue(completed.equals(ownership(recovered, player)), "duplicate passive ticks issue no extra output or remainder");
        h.assertTrue(TestSupport.results(h, STATION) == resultsBefore && player.totalExperience == experienceBefore,
                "quick finishing grants no brew-result reward or experience, including after replay ticks");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void catalogBudgetsRejectedGenericCandidatesOneAtATime(GameTestHelper h) {
        PlanIndex index = PlanIndex.get(h.getLevel().getServer().getRecipeManager());
        PlanIndex.Catalog rejected = index.catalog(new ItemStack(Items.STICK));
        rejected.advance(1);
        h.assertTrue(rejected.work() == 1 && !rejected.done(),
                "one rejected generic candidate consumes one work unit and leaves the cursor resumable");
        for (int i = 0; i < 64 && !rejected.done(); i++) rejected.advance(1);
        h.assertTrue(rejected.done() && rejected.plans().isEmpty(),
                "all non-applicable generic candidates finish without inventing a plan");
        h.assertTrue(rejected.work() >= 2 && rejected.work() <= 64,
                "rejected candidates are individually counted inside the explicit budget: " + rejected.work());
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void directResolutionFetchesLateAuthoredSourceByStableId(GameTestHelper h) {
        var manager = h.getLevel().getServer().getRecipeManager();
        PlanIndex index = PlanIndex.get(manager);
        var lateHolder = manager.getAllRecipesFor(ModRecipeTypes.INFUSION.get()).stream()
                .filter(holder -> !holder.value().generic() && index.isValidated(holder.id()))
                .max(java.util.Comparator.comparing(holder -> holder.id().toString()))
                .orElseThrow();
        InfusionRecipe late = lateHolder.value();
        net.minecraft.resources.ResourceLocation lateId = lateHolder.id();
        ItemStack input = late.input().stack(null);
        PlanKey.Part part = new PlanKey.Part(lateId, 0, late.steps().size(), lateId);
        PlanKey key = new PlanKey(List.of(part));
        BrewPlan resolved = index.resolve(key, input, List.of());
        h.assertTrue(resolved != null && resolved.key().equals(key) && resolved.steps().size() == late.steps().size(),
                "the lexically late authored source resolves directly by stable ID and exact segment bounds");
        PlanKey wrongBounds = new PlanKey(List.of(new PlanKey.Part(lateId, 0, late.steps().size() - 1, lateId)));
        h.assertTrue(index.resolve(wrongBounds, input, List.of()) == null,
                "direct resolution rejects a forged partial segment instead of finding a path equivalent");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void catalogFindsAndReplaysLongLingeringSwiftnessWithoutTray(GameTestHelper h) {
        ItemStack water = TestSupport.water();
        PlanIndex index = PlanIndex.get(h.getLevel().getServer().getRecipeManager());
        PlanIndex.Catalog catalog = index.catalog(water);
        BrewPlan found = null;
        for (int slice = 0; slice < 1_024 && found == null && !catalog.done(); slice++) {
            catalog.advance(32);
            found = catalog.plans().stream()
                    .filter(p -> samePotion(p.output(), Items.LINGERING_POTION, Potions.LONG_SWIFTNESS))
                    .findFirst().orElse(null);
        }
        h.assertTrue(found != null, "bounded catalog reaches long lingering Swiftness from Water without a loaded tray");
        h.assertTrue(catalog.work() <= CATALOG_WORK_CAP, "incremental search stays inside its explicit edge-work cap");
        h.assertTrue(found.steps().size() >= 5, "the destination exercises a long multi-segment path: " + found.steps().size());
        BrewPlan replayed = index.resolve(found.key(), water, List.of());
        h.assertTrue(replayed != null && samePotion(replayed.output(), Items.LINGERING_POTION, Potions.LONG_SWIFTNESS),
                "direct key replay resolves without tray authority or the legacy 512-result page");
        h.assertTrue(replayed.key().equals(found.key()), "replay preserves the catalog's stable plan key");
        h.succeed();
    }

    private static boolean oneCost(BrewPlan plan, net.minecraft.world.item.Item item) {
        List<BrewPlan.Cost> costs = plan.costs(1);
        return plan.fuelCharges(1) == 1 && costs.size() == 1 && costs.get(0).item() == item && costs.get(0).count() == 1;
    }

    private static boolean samePotion(ItemStack stack, net.minecraft.world.item.Item item, net.minecraft.core.Holder<net.minecraft.world.item.alchemy.Potion> potion) {
        return stack.is(item) && TestSupport.potion(stack) == potion;
    }

    private static BrewPlan catalogPlan(GameTestHelper h, ItemStack input, Predicate<BrewPlan> wanted) {
        PlanIndex.Catalog catalog = PlanIndex.get(h.getLevel().getServer().getRecipeManager()).catalog(input);
        for (int slice = 0; slice < 1_024; slice++) {
            BrewPlan found = catalog.plans().stream().filter(wanted).findFirst().orElse(null);
            if (found != null) return found;
            if (catalog.done()) break;
            catalog.advance(32);
        }
        throw new IllegalStateException("catalog did not contain the requested potion path; work=" + catalog.work());
    }

    private static void runPassive(BrewersKettleBlockEntity kettle, int limit) {
        for (int i = 0; i < limit && kettle.ledger() != null; i++) kettle.serverTick();
        if (kettle.ledger() != null) throw new IllegalStateException("passive finishing did not complete: " + kettle.ledger().state());
    }

    private static String ownership(BrewersKettleBlockEntity kettle, FakePlayer player) {
        List<String> stacks = new ArrayList<>();
        for (int i = 0; i < kettle.inventory().getSlots(); i++) stacks.add(save(kettle.inventory().getStackInSlot(i)));
        stacks.add("fuel=" + kettle.fuelCharges());
        stacks.add("ledger=" + (kettle.ledger() == null ? "none" : kettle.ledger().jobId()));
        for (int i = 0; i < 36; i++) stacks.add(save(player.getInventory().getItem(i)));
        return String.join("\n", stacks);
    }

    private static String save(ItemStack stack) {
        return TestSupport.saveStack(stack).toString();
    }

    @GameTest(template = "empty")
    public static void over32NonStackableRemaindersEncodeSafelyWithoutThrowing(GameTestHelper h) {
        BrewPlan plan = catalogPlan(h, TestSupport.water(), p -> samePotion(p.output(), Items.POTION, Potions.SWIFTNESS));
        List<ItemStack> thirtySix = new ArrayList<>();
        for (int i = 0; i < 36; i++) thirtySix.add(new ItemStack(Items.WOODEN_SWORD));

        PlanListS2C.Entry entry = new PlanListS2C.Entry(
                plan.key(), plan.output(), List.of(), List.of(), 2, 1,
                thirtySix, true, null, false, 1, 10, false, 6, 50, 0, false);
        PlanListS2C listPkt = new PlanListS2C(BlockPos.ZERO, TestSupport.water(), 6, null, List.of(entry));
        net.minecraft.network.RegistryFriendlyByteBuf listBuf = new net.minecraft.network.RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        listPkt.encode(listBuf);
        PlanListS2C decodedList = PlanListS2C.decode(listBuf);
        h.assertTrue(listBuf.readableBytes() == 0, "PlanListS2C consumed cleanly");
        h.assertTrue(decodedList.entries().get(0).remainders().entries().size() == 1
                && decodedList.entries().get(0).remainders().entries().get(0).icon().getCount() == 1
                && decodedList.entries().get(0).remainders().entries().get(0).total() == 36,
                "36 identical display remainders encoded as count-1 icon + VarInt total 36: " + decodedList.entries().get(0).remainders());
        listBuf.release();

        BatchPreviewS2C previewPkt = BatchPreviewS2C.of(BlockPos.ZERO, 0, 0, 1, 1L, com.otectus.immersivebrewing.blockentity.StationVisual.NONE,
                plan.key().toString(), 6, BatchStaging.Kits.RAW, BatchStaging.NO_CARRIER, 42L, null, 50, 10, thirtySix);
        net.minecraft.network.RegistryFriendlyByteBuf prevBuf = new net.minecraft.network.RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        previewPkt.encode(prevBuf);
        BatchPreviewS2C decodedPreview = BatchPreviewS2C.decode(prevBuf);
        h.assertTrue(prevBuf.readableBytes() == 0, "BatchPreviewS2C consumed cleanly");
        h.assertTrue(decodedPreview.remainders().entries().size() == 1
                && decodedPreview.remainders().entries().get(0).icon().getCount() == 1
                && decodedPreview.remainders().entries().get(0).total() == 36,
                "BatchPreviewS2C summarized 36 display remainders safely");
        prevBuf.release();

        // Even with 40 distinct unstackable items, encode/decode bounds cleanly to <= 32 rows + omittedKinds=8, omittedUnits=8.
        List<ItemStack> fortyDistinct = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            ItemStack sword = new ItemStack(Items.WOODEN_SWORD);
            sword.setDamageValue(i);
            fortyDistinct.add(sword);
        }
        BatchPreviewS2C bounded = BatchPreviewS2C.of(BlockPos.ZERO, 0, 0, 2, 1L, com.otectus.immersivebrewing.blockentity.StationVisual.NONE,
                plan.key().toString(), 6, BatchStaging.Kits.RAW, BatchStaging.NO_CARRIER, 43L, null, 50, 10, fortyDistinct);
        net.minecraft.network.RegistryFriendlyByteBuf boundBuf = new net.minecraft.network.RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        bounded.encode(boundBuf);
        BatchPreviewS2C decodedBounded = BatchPreviewS2C.decode(boundBuf);
        h.assertTrue(boundBuf.readableBytes() == 0
                && decodedBounded.remainders().entries().size() == PlanListS2C.MAX_REMAINDERS
                && decodedBounded.remainders().omittedKinds() == 8
                && decodedBounded.remainders().omittedUnits() == 8,
                "distinct >32 remainders capped safely to MAX_REMAINDERS with omitted counts");
        boundBuf.release();
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void batchStagingSupportsOffhandAndCuriosCarriersAndDisplayTagGrouping(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = TestSupport.player(h, "CarrierStager");
        BrewPlan plan = catalogPlan(h, TestSupport.water(), p -> samePotion(p.output(), Items.POTION, Potions.SWIFTNESS));

        // 1. Offhand Batch Carrier + bottle grouping across cosmetic BrewingMetadata differences (different label/brewer).
        ItemStack waterAlpha = TestSupport.water();
        BrewingMetadata.write(waterAlpha, new BrewingMetadata(50, 50, 50, 0x1111L, 0, UUID.randomUUID(), "Alice", null, "Alpha", null));
        ItemStack waterBeta = TestSupport.water();
        BrewingMetadata.write(waterBeta, new BrewingMetadata(50, 50, 50, 0x1111L, 0, UUID.randomUUID(), "Bob", null, "Beta", null));
        ItemStack offhandCarrier = new ItemStack(ModItems.BATCH_CARRIER.get());
        List<ItemStack> offSlots = CarrierContents.read(offhandCarrier);
        offSlots.set(0, waterAlpha.copy());
        offSlots.set(1, waterBeta.copy());
        CarrierContents.write(offhandCarrier, offSlots);
        player.setItemInHand(InteractionHand.OFF_HAND, offhandCarrier);
        player.getInventory().setItem(0, new ItemStack(Items.NETHER_WART, 1));
        player.getInventory().setItem(1, new ItemStack(Items.SUGAR, 1));
        player.getInventory().setItem(2, new ItemStack(Items.BLAZE_POWDER, 1));
        player.getInventory().setItem(3, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));

        long revOff = BatchStaging.revision(kettle, player);
        BatchStaging.Preview prevOff = BatchStaging.preview(kettle, player, plan, 2, BatchStaging.Kits.RAW, BatchStaging.OFFHAND_CARRIER);
        h.assertTrue(prevOff.ready(), "offhand carrier preview ready across cosmetic metadata differences: " + prevOff.problem());
        BatchStaging.Preview prepOff = BatchStaging.prepare(kettle, player, plan, 2, BatchStaging.Kits.RAW, BatchStaging.OFFHAND_CARRIER, revOff);
        h.assertTrue(prepOff.ready() && CarrierContents.isEmpty(player.getOffhandItem()) && TestSupport.count(kettle, RACK, 6, Items.POTION) == 2,
                "offhand carrier staged 2 compatible bottles");

        // Verify BatchActionC2S round-trips OFFHAND_CARRIER and CURIOS_CARRIER.
        FriendlyByteBuf b1 = new net.minecraft.network.RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        new BatchActionC2S(kettle.getBlockPos(), BatchActionC2S.Action.PREPARE, plan.key().toString(), 2,
                BatchStaging.Kits.RAW, BatchStaging.OFFHAND_CARRIER, revOff, 0, 0, 1, 1L, kettle.incarnation()).encode(b1);
        h.assertTrue(BatchActionC2S.decode(b1).carrier() == BatchStaging.OFFHAND_CARRIER, "BatchActionC2S keeps OFFHAND_CARRIER");
        b1.release();

        // 2. Curios-equipped Batch Carrier via CuriosCarrierCompat.testOverride.
        for (int i = 0; i < kettle.inventory().getSlots(); i++) kettle.inventory().setStackInSlot(i, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        player.getInventory().setItem(0, new ItemStack(Items.NETHER_WART, 1));
        player.getInventory().setItem(1, new ItemStack(Items.SUGAR, 1));
        player.getInventory().setItem(2, new ItemStack(Items.BLAZE_POWDER, 1));
        player.getInventory().setItem(3, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
        ItemStack[] curioSlot = { new ItemStack(ModItems.BATCH_CARRIER.get()) };
        List<ItemStack> curioContents = CarrierContents.read(curioSlot[0]);
        curioContents.set(0, TestSupport.water());
        curioContents.set(1, TestSupport.water());
        CarrierContents.write(curioSlot[0], curioContents);
        try {
            CuriosCarrierCompat.testOverride = p -> p == player
                    ? new CuriosCarrierCompat.EquippedCarrier("belt", 0, curioSlot[0].copy(), (target, expected, updated) -> {
                        if (!ItemStack.matches(curioSlot[0], expected)) return CuriosCarrierCompat.CommitStatus.REJECTED;
                        curioSlot[0] = updated.copy();
                        return CuriosCarrierCompat.CommitStatus.COMMITTED;
                    })
                    : null;
            long revCurio = BatchStaging.revision(kettle, player);
            BatchStaging.Preview prepCurio = BatchStaging.prepare(kettle, player, plan, 2, BatchStaging.Kits.RAW, BatchStaging.CURIOS_CARRIER, revCurio);
            h.assertTrue(prepCurio.ready() && CarrierContents.isEmpty(curioSlot[0]) && TestSupport.count(kettle, RACK, 6, Items.POTION) == 2,
                    "Curios carrier staged 2 bottles and committed back to slot");
        } finally {
            CuriosCarrierCompat.testOverride = null;
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void kettlePhysicalFinishStatusRecoveryAndSessionCommandsWork(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        ItemStack gradedSwift = PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS);
        BrewingMetadata.write(gradedSwift, new BrewingMetadata(90, 90, 90, 0xBEEFL, 0, UUID.randomUUID(), "Brewer", null, null, null));
        kettle.inventory().setStackInSlot(RACK, gradedSwift);
        kettle.inventory().setStackInSlot(TRAY, new ItemStack(Items.GUNPOWDER));
        kettle.inventory().setStackInSlot(FUEL, new ItemStack(Items.BLAZE_POWDER));

        BrewPlan finishPlan = catalogPlan(h, gradedSwift, p -> samePotion(p.output(), Items.SPLASH_POTION, Potions.SWIFTNESS) && QuickFinishing.eligible(p));
        FakePlayer player = TestSupport.player(h, "Finisher");
        TestSupport.openKettle(player, kettle);
        kettle.startFinishing(player, finishPlan.key());
        h.assertTrue(kettle.ledger() != null && kettle.ledger().physical() && kettle.ledger().operation() == Operation.FINISH,
                "physical finishing batch running");
        Component st = com.otectus.immersivebrewing.blockentity.StationView.load(kettle.getUpdateTag(TestSupport.regs()).getCompound("View")).status();
        h.assertTrue(st.getContents() instanceof TranslatableContents tc
                        && "status.immersive_brewing.kettle.finishing_physical".equals(tc.getKey()),
                "physical finishing status uses finishing_physical instead of legacy 0%: " + st);

        // /immersivebrewing session list shows running hands-on physical batch; session seal <pos> and <player> seal it cleanly.
        List<String> listChat = new ArrayList<>();
        net.minecraft.commands.CommandSource capture = new net.minecraft.commands.CommandSource() {
            @Override public void sendSystemMessage(Component msg) { listChat.add(msg.getString()); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        };
        var src = new net.minecraft.commands.CommandSourceStack(
                capture, net.minecraft.world.phys.Vec3.atCenterOf(h.absolutePos(STATION)), net.minecraft.world.phys.Vec2.ZERO,
                h.getLevel(), 2, "Op", Component.literal("Op"), h.getLevel().getServer(), null);
        int listed = TestSupport.command(src, "immersivebrewing session list");
        h.assertTrue(listed > 0 && listChat.stream().anyMatch(line -> line.contains("[hands-on]")),
                "session list includes running hands-on batch: " + listChat);

        String posArg = kettle.getBlockPos().getX() + " " + kettle.getBlockPos().getY() + " " + kettle.getBlockPos().getZ();
        int sealedByPos = TestSupport.command(src, "immersivebrewing session seal " + posArg);
        h.assertTrue(sealedByPos > 0 && kettle.ledger().state() == JobState.SEALED,
                "session seal <pos> sealed physical batch cleanly");

        // Unseal, confirm session seal <name> AND session seal @s both seal running physical batch, then resume to test output_blocked recovery.
        h.assertTrue(kettle.unsealPhysical(player).accepted(), "reopened physical batch");
        int sealedByPlayer = TestSupport.command(src,
                "immersivebrewing session seal " + player.getGameProfile().getName());
        h.assertTrue(sealedByPlayer > 0 && kettle.ledger().state() == JobState.SEALED,
                "session seal <player> sealed physical batch cleanly: result " + sealedByPlayer + ", state " + kettle.ledger().state() + ", chat " + listChat);
        h.assertTrue(kettle.unsealPhysical(player).accepted(), "reopened physical batch for @s check");
        int sealedBySelf = TestSupport.command(src.withEntity(player),
                "immersivebrewing session seal @s");
        h.assertTrue(sealedBySelf > 0 && kettle.ledger().state() == JobState.SEALED,
                "session seal @s sealed physical batch cleanly");

        // Block target RACK slot 0, dose & close the fitting so completion hits recovery.immersive_brewing.output_blocked.
        h.assertTrue(kettle.unsealPhysical(player).accepted(), "reopened for completion");
        kettle.openWorkingView(player);
        var hand = TestSupport.hand(player, kettle);
        h.assertTrue(hand.act(com.otectus.immersivebrewing.workshop.WorkshopParts.K_CUP,
                com.otectus.immersivebrewing.workshop.WorkshopAction.DOSE, 0).accepted(), "dosed finishing cup");
        h.assertTrue(hand.act(com.otectus.immersivebrewing.workshop.WorkshopParts.K_LID,
                com.otectus.immersivebrewing.workshop.WorkshopAction.SET_CONTROL, 1).accepted(), "closed finishing fitting");
        kettle.inventory().setStackInSlot(RACK, TestSupport.water());
        kettle.inventory().setStackInSlot(BYPRODUCT, new ItemStack(Items.GLASS_BOTTLE));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(
                kettle.ledger() != null && kettle.ledger().state() == JobState.RECOVERY
                        && "recovery.immersive_brewing.output_blocked".equals(kettle.ledger().recoveryReason()),
                "finishing with blocked rack slot enters output_blocked recovery")).thenExecute(() -> {
            // Even with byproduct cleared, occupied target RACK slot must keep recovery active!
            kettle.inventory().setStackInSlot(BYPRODUCT, ItemStack.EMPTY);
            kettle.revalidateRecovery();
            h.assertTrue(kettle.ledger().state() == JobState.RECOVERY,
                    "occupied target RACK slot keeps finish in output_blocked recovery");
            // Clear target RACK slot -> revalidateRecovery transitions cleanly to SEALED.
            kettle.inventory().setStackInSlot(RACK, ItemStack.EMPTY);
            h.assertTrue(kettle.ledger().state() == JobState.SEALED && kettle.ledger().recoveryReason() == null,
                    "clearing both byproduct and target RACK slots exits output_blocked recovery");
            h.assertTrue(kettle.unsealPhysical(player).accepted(), "reopened to commit finish");
        }).thenWaitUntil(() -> h.assertTrue(kettle.ledger() == null, "finishing committed")).thenExecute(() -> {
            ItemStack finished = kettle.inventory().getStackInSlot(RACK);
            h.assertTrue(finished.is(Items.SPLASH_POTION) && TestSupport.potion(finished) == Potions.SWIFTNESS,
                    "splash Swiftness finished cleanly");
        }).thenSucceed();
    }

    private Workflow110GameTests() {}
}
