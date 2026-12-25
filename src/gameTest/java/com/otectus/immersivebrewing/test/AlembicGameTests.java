package com.otectus.immersivebrewing.test;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.batch.JobLedger;
import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.batch.Operation;
import com.otectus.immersivebrewing.blockentity.AlembicBlockEntity;
import com.otectus.immersivebrewing.item.RecoveryBatchItem;
import com.otectus.immersivebrewing.network.packet.StationActionC2S;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.potion.QualityMath;
import com.otectus.immersivebrewing.registry.ModBlocks;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.session.SessionManager;
import com.otectus.immersivebrewing.testing.DistillBot;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.world.item.alchemy.Potions;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.otectus.immersivebrewing.blockentity.AlembicBlockEntity.FUEL;
import static com.otectus.immersivebrewing.blockentity.AlembicBlockEntity.INPUT;
import static com.otectus.immersivebrewing.blockentity.AlembicBlockEntity.OUTPUT;
import static com.otectus.immersivebrewing.test.TestSupport.STATION;

/**
 * Milestone 4 gate (spec 11): purification turns three graded potions into two (six into four) with one bottle back,
 * raises quality only up to its cap and only once per lineage, refuses what it can not improve, and survives sealing,
 * resuming and a broken Alembic with no duplicated material; reclamation turns three potions into one Spent Alchemical
 * Salt and three bottles, can be cancelled for a full refund, and keeps running inside a Recovery Batch.
 */
@GameTestHolder(ImmersiveBrewing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AlembicGameTests {
    static final long LINEAGE = 0xA1EB1CL;

    static ItemStack graded(net.minecraft.core.Holder<Potion> potion, int quality, int purifications) {
        ItemStack stack = PotionContents.createItemStack(Items.POTION, potion);
        BrewingMetadata.write(stack, new BrewingMetadata(60, 40, quality, LINEAGE, purifications, UUID.nameUUIDFromBytes(new byte[] {1}), "Brewer",
                null, null, null));
        return stack;
    }

    static AlembicBlockEntity load(GameTestHelper h, int powder, ItemStack... inputs) {
        AlembicBlockEntity alembic = TestSupport.alembic(h);
        // Placing the same block again keeps the existing block entity: start from empty slots.
        for (int i = 0; i < alembic.inventory().getSlots(); i++) alembic.inventory().setStackInSlot(i, ItemStack.EMPTY);
        for (int i = 0; i < inputs.length; i++) alembic.inventory().setStackInSlot(INPUT + i, inputs[i]);
        if (powder > 0) alembic.inventory().setStackInSlot(FUEL, new ItemStack(Items.BLAZE_POWDER, powder));
        TestSupport.coolant(alembic, 1000);
        return alembic;
    }

    static ItemStack[] copies(ItemStack stack, int n) {
        ItemStack[] out = new ItemStack[n];
        for (int i = 0; i < n; i++) out[i] = stack.copy();
        return out;
    }

    static List<ItemStack> outputs(AlembicBlockEntity alembic, Item item) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE; i++) {
            ItemStack s = alembic.inventory().getStackInSlot(OUTPUT + i);
            if (s.is(item)) out.add(s);
        }
        return out;
    }

    static int count(List<ItemStack> stacks) {
        return stacks.stream().mapToInt(ItemStack::getCount).sum();
    }

    static String problemKey(AlembicBlockEntity alembic) {
        Component problem = alembic.purifyPlan().problem();
        return problem != null && problem.getContents() instanceof TranslatableContents t ? t.getKey() : null;
    }

    static FakePlayer purify(GameTestHelper h, AlembicBlockEntity alembic, String name) {
        FakePlayer player = TestSupport.player(h, name);
        TestSupport.openAlembic(player, alembic);
        String problem = problemKey(alembic);
        alembic.startPurification(player, 0);
        h.assertTrue(TestSupport.working(player), "purification started (" + problem + ")");
        TestSupport.driveAlembic(h, player, com.otectus.immersivebrewing.testing.AlembicTender.competent());
        return player;
    }

    /** The D score the server reported to the player for the last purification. */
    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void purifyThreeIntoTwo(GameTestHelper h) {
        AlembicBlockEntity alembic = load(h, 1, copies(graded(Potions.STRENGTH, 40, 0), 3));
        FakePlayer player = purify(h, alembic, "Refiner");
        JobLedger ledger = alembic.ledger();
        h.assertTrue(ledger != null && ledger.operation() == Operation.PURIFY && ledger.inputs().size() == 3, "the job owns the three bottles");
        h.assertTrue(alembic.fuelCharges() == 19 && alembic.inventory().getStackInSlot(FUEL).isEmpty(), "one charge reserved from one powder");
        h.succeedWhen(() -> {
            h.assertTrue(alembic.ledger() == null, "still distilling");
            List<ItemStack> potions = outputs(alembic, Items.POTION);
            h.assertTrue(count(potions) == 2, "two potions out of three: " + count(potions));
            h.assertTrue(count(outputs(alembic, Items.GLASS_BOTTLE)) == 1, "the third bottle returns empty");
            int d = alembic.lastResult().control();
            int expected = QualityMath.purified(40, d, 70);
            for (ItemStack p : potions) {
                BrewingMetadata meta = BrewingMetadata.read(p).orElseThrow();
                h.assertTrue(TestSupport.potion(p) == Potions.STRENGTH, "still Strength");
                h.assertTrue(meta.quality() == expected && meta.quality() > 40, "quality " + meta.quality() + " = purified(40, " + d + ", 70)");
                h.assertTrue(meta.purifications() == 1 && meta.lineage() == LINEAGE, "one purification on the same lineage");
                h.assertTrue("Refiner".equals(meta.refinerName()) && "Brewer".equals(meta.brewerName()), "refiner recorded, brewer kept");
            }
            h.assertTrue(alembic.fuelCharges() == 19, "one charge spent");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void purifySixIntoFour(GameTestHelper h) {
        AlembicBlockEntity alembic = load(h, 1, copies(graded(Potions.SWIFTNESS, 30, 0), 6));
        purify(h, alembic, "Refiner6");
        h.assertTrue(alembic.fuelCharges() == 18, "two groups, two charges");
        h.succeedWhen(() -> {
            h.assertTrue(alembic.ledger() == null, "still distilling");
            h.assertTrue(count(outputs(alembic, Items.POTION)) == 4 && count(outputs(alembic, Items.GLASS_BOTTLE)) == 2, "six into four plus two bottles");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void ordinaryPotionsStartFromTheBaseline(GameTestHelper h) {
        AlembicBlockEntity alembic = load(h, 1, copies(PotionContents.createItemStack(Items.POTION, Potions.STRENGTH), 3));
        purify(h, alembic, "Plain");
        h.succeedWhen(() -> {
            h.assertTrue(alembic.ledger() == null, "still distilling");
            List<ItemStack> batch = outputs(alembic, Items.POTION);
            h.assertTrue(count(batch) == 2, "three ordinary bottles yield two potions, regardless of legal stacking");
            long lineage = BrewingMetadata.read(batch.get(0)).orElseThrow().lineage();
            for (ItemStack p : batch) {
                BrewingMetadata meta = BrewingMetadata.read(p).orElseThrow();
                h.assertTrue(meta.purifications() == 1 && meta.quality() >= QualityMath.BASELINE && meta.lineage() != 0, "graded from 50 with a new lineage");
                h.assertTrue(meta.lineage() == lineage, "one lineage for the whole ordinary batch");
            }
        });
    }

    @GameTest(template = "empty")
    public static void whatCanNotImproveIsRefused(GameTestHelper h) {
        AlembicBlockEntity alembic = load(h, 1, copies(graded(Potions.STRENGTH, 75, 0), 3));
        h.assertTrue("alembic.immersive_brewing.purify.too_good".equals(problemKey(alembic)), "at or above the cap: " + problemKey(alembic));
        alembic = load(h, 1, copies(graded(Potions.STRENGTH, 40, 1), 3));
        h.assertTrue("alembic.immersive_brewing.purify.once".equals(problemKey(alembic)), "once per lineage: " + problemKey(alembic));
        alembic = load(h, 1, graded(Potions.STRENGTH, 40, 0), graded(Potions.STRENGTH, 40, 0), graded(Potions.STRENGTH, 41, 0));
        h.assertTrue("alembic.immersive_brewing.purify.mismatch.quality".equals(problemKey(alembic)), "quality mismatch is exact: " + problemKey(alembic));
        alembic = load(h, 1, copies(graded(Potions.STRENGTH, 40, 0), 4));
        h.assertTrue("alembic.immersive_brewing.purify.group".equals(problemKey(alembic)), "groups of three: " + problemKey(alembic));
        alembic = load(h, 0, copies(graded(Potions.STRENGTH, 40, 0), 3));
        h.assertTrue("plan.immersive_brewing.missing.fuel".equals(problemKey(alembic)), "fuel needed: " + problemKey(alembic));
        alembic = load(h, 1, copies(TestSupport.water(), 3));
        h.assertTrue("alembic.immersive_brewing.purify.unsupported".equals(problemKey(alembic)), "water has nothing to purify: " + problemKey(alembic));
        FakePlayer player = TestSupport.player(h, "Refused");
        TestSupport.openAlembic(player, alembic);
        alembic.startPurification(player, 0);
        h.assertTrue(alembic.ledger() == null && !TestSupport.working(player), "a refused start reserves nothing");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void previewExplainsEconomyAndGroupingPreservesExactStacks(GameTestHelper h) {
        ItemStack compatible = graded(Potions.STRENGTH, 40, 0);
        ItemStack otherQuality = graded(Potions.STRENGTH, 41, 0);
        ItemStack otherPotion = graded(Potions.SWIFTNESS, 40, 0);
        AlembicBlockEntity alembic = load(h, 1, compatible.copy(), compatible.copy(), compatible.copy(), otherQuality.copy(), otherPotion.copy());
        h.assertTrue("alembic.immersive_brewing.purify.mismatch.quality".equals(problemKey(alembic)), "preview names the quality mismatch");
        FakePlayer player = TestSupport.player(h, "Sorter");
        int moved = alembic.selectCompatibleGroup(player);
        h.assertTrue(moved == 2 && TestSupport.count(alembic, INPUT, AlembicBlockEntity.INPUT_SIZE, Items.POTION) == 3,
                "the largest complete compatible group remains");
        h.assertTrue(player.getInventory().items.stream().anyMatch(s -> ItemStack.matches(s, otherQuality)), "mismatched exact tags were returned intact");
        h.assertTrue(player.getInventory().items.stream().anyMatch(s -> ItemStack.matches(s, otherPotion)), "different contents were returned intact");
        AlembicBlockEntity.OperationPreview preview = alembic.operationPreview();
        h.assertTrue(preview.problem() == null && preview.inputCount() == 3 && preview.purifyOutput() == 2
                && preview.returnedContainers() == 1 && preview.returnedContainer().is(Items.GLASS_BOTTLE), "three-to-two and returned bottle are explicit");
        h.assertTrue(preview.purifyFuel() == 1 && preview.qualityMinimum() == 40 && preview.qualityMaximum() == 70
                && preview.attemptsRemaining() == 1, "fuel, possible quality and one lineage attempt are explicit");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aChargeReservesItsCoolantAndReturnsItUntouched(GameTestHelper h) {
        AlembicBlockEntity alembic = load(h, 1, copies(graded(Potions.STRENGTH, 40, 0), 3));
        h.assertTrue(alembic.coolantMb() == 1000, "one bucket fills the jacket");
        h.assertTrue(TestSupport.coolant(alembic, 250) == 0, "a full jacket accepts no more water: fluid is conserved");
        FakePlayer player = TestSupport.player(h, "Measured");
        TestSupport.openAlembic(player, alembic);
        alembic.startPurification(player, 0);
        h.assertTrue(alembic.ledger() != null && alembic.coolantMb() == 750, "a group of three reserves 250 mB at the start: " + alembic.coolantMb());
        h.assertTrue(TestSupport.coolant(alembic, 1000) == 0, "the reservation still counts against the jacket's capacity");
        var hand = TestSupport.hand(player, alembic);
        h.assertTrue(hand.act(com.otectus.immersivebrewing.workshop.WorkshopParts.A_CLAMP, com.otectus.immersivebrewing.workshop.WorkshopAction.CANCEL, 0).accepted(),
                "an untouched charge can be withdrawn");
        h.assertTrue(alembic.ledger() == null && alembic.coolantMb() == 1000, "and its coolant returns exactly: " + alembic.coolantMb());
        h.assertTrue(TestSupport.count(alembic, INPUT, AlembicBlockEntity.INPUT_SIZE, Items.POTION) == 3 && alembic.fuelCharges() == 20,
                "every bottle and the fuel charge are back");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aRunWithoutCoolantIsRefusedBeforeAnythingMoves(GameTestHelper h) {
        AlembicBlockEntity alembic = load(h, 1, copies(graded(Potions.STRENGTH, 40, 0), 3));
        var fluid = TestSupport.fluids(alembic, net.minecraft.core.Direction.UP);
        if (fluid != null) fluid.drain(1000, net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
        FakePlayer player = TestSupport.player(h, "Dry");
        TestSupport.openAlembic(player, alembic);
        alembic.startPurification(player, 0);
        h.assertTrue(alembic.ledger() == null && alembic.fuelCharges() == 0
                && alembic.inventory().getStackInSlot(FUEL).getCount() == 1, "no charge, no fuel spent, nothing reserved");
        h.assertTrue(TestSupport.count(alembic, INPUT, AlembicBlockEntity.INPUT_SIZE, Items.POTION) == 3, "the bottles stay in the rack");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void collectingEverythingEarnsLessThanRoutingTheHeart(GameTestHelper h) {
        AlembicBlockEntity careful = load(h, 1, copies(graded(Potions.STRENGTH, 40, 0), 3));
        FakePlayer player = TestSupport.player(h, "Careless");
        TestSupport.openAlembic(player, careful);
        careful.startPurification(player, 0);
        TestSupport.driveAlembic(h, player, com.otectus.immersivebrewing.testing.AlembicTender.sloppy());
        h.succeedWhen(() -> {
            h.assertTrue(careful.ledger() == null, "still distilling");
            int d = careful.lastResult().control();
            h.assertTrue(d < 80, "collecting cloudy and hazy condensate lowers the purification: D " + d);
            h.assertTrue(count(outputs(careful, Items.POTION)) == 2, "the yield is the recipe's, whatever the routing");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1800)
    public static void anInterruptedPurificationResumesWithoutDuplicates(GameTestHelper h) {
        AlembicBlockEntity alembic = load(h, 1, copies(graded(Potions.STRENGTH, 40, 0), 3));
        FakePlayer player = purify(h, alembic, "Paused");
        h.runAfterDelay(140, () -> {
            TestSupport.seal(player);
            h.assertTrue(alembic.ledger() != null && alembic.ledger().state() == JobState.SEALED, "sealed");
            h.assertTrue(count(outputs(alembic, Items.POTION)) == 0 && alembic.ledger().inputs().size() == 3, "nothing issued, all three held");
            alembic.handleAction(player, StationActionC2S.Action.START_RECLAMATION, 0);
            h.assertTrue(alembic.ledger().operation() == Operation.PURIFY, "no other job can start on a sealed Alembic");
            TestSupport.openAlembic(player, alembic);
            alembic.resume(player);
            h.assertTrue(TestSupport.working(player), "resumed");
        });
        h.succeedWhen(() -> {
            h.assertTrue(alembic.ledger() == null, "still distilling");
            h.assertTrue(count(outputs(alembic, Items.POTION)) == 2 && count(outputs(alembic, Items.GLASS_BOTTLE)) == 1, "exactly two and one");
            for (int i = 0; i < AlembicBlockEntity.INPUT_SIZE; i++) h.assertTrue(alembic.inventory().getStackInSlot(INPUT + i).isEmpty(), "no input reappeared");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1800)
    public static void breakingAPurificationPackagesIt(GameTestHelper h) {
        AlembicBlockEntity alembic = load(h, 1, copies(graded(Potions.STRENGTH, 40, 0), 3));
        FakePlayer player = purify(h, alembic, "Clumsy");
        h.runAfterDelay(120, () -> {
            h.getLevel().destroyBlock(h.absolutePos(STATION), true);
            List<ItemEntity> drops = TestSupport.drops(h, STATION);
            List<ItemStack> batches = TestSupport.droppedStacks(drops, ModItems.RECOVERY_BATCH.get());
            h.assertTrue(batches.size() == 1, "one Recovery Batch");
            h.assertTrue(TestSupport.dropped(drops, Items.POTION) == 0, "no potion dropped loose");
            JobLedger ledger = RecoveryBatchItem.ledger(batches.get(0), TestSupport.regs()).orElseThrow();
            h.assertTrue(ledger.state() == JobState.SEALED && ledger.inputs().size() == 3, "the sealed purification with its three bottles");
            drops.forEach(Entity::discard);
            h.setBlock(STATION, ModBlocks.ALEMBIC.get());
            AlembicBlockEntity fresh = (AlembicBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(STATION));
            h.assertTrue(TestSupport.use(player, fresh, batches.get(0).copy()).isEmpty(), "installed");
            TestSupport.openAlembic(player, fresh);
            fresh.resume(player);
            h.assertTrue(TestSupport.working(player), "resumed at the new Alembic");
        });
        h.succeedWhen(() -> {
            AlembicBlockEntity fresh = (AlembicBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(STATION));
            h.assertTrue(fresh != null && fresh != alembic && fresh.ledger() == null, "still distilling");
            h.assertTrue(count(outputs(fresh, Items.POTION)) == 2 && count(outputs(fresh, Items.GLASS_BOTTLE)) == 1, "two and one, once");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void reclamationConservesMaterial(GameTestHelper h) {
        AlembicBlockEntity alembic = load(h, 1, copies(PotionContents.createItemStack(Items.POTION, Potions.AWKWARD), 4));
        FakePlayer player = TestSupport.player(h, "Recycler");
        TestSupport.openAlembic(player, alembic);
        alembic.startReclamation(player);
        h.assertTrue(alembic.ledger() != null && alembic.ledger().operation() == Operation.RECLAIM && alembic.ledger().inputs().size() == 3,
                "one group of three taken");
        h.assertTrue(TestSupport.count(alembic, INPUT, AlembicBlockEntity.INPUT_SIZE, Items.POTION) == 1, "the fourth potion waits");
        h.succeedWhen(() -> {
            h.assertTrue(alembic.ledger() == null, "still reclaiming");
            h.assertTrue(count(outputs(alembic, ModItems.SPENT_ALCHEMICAL_SALT.get())) == 1, "one Spent Alchemical Salt");
            h.assertTrue(count(outputs(alembic, Items.GLASS_BOTTLE)) == 3, "three bottles back");
            h.assertTrue(TestSupport.count(alembic, INPUT, AlembicBlockEntity.INPUT_SIZE, Items.POTION) == 1, "the fourth potion untouched");
            h.assertTrue(alembic.fuelCharges() == 19, "one charge");
        });
    }

    @GameTest(template = "empty")
    public static void reclamationCanBeCancelled(GameTestHelper h) {
        AlembicBlockEntity alembic = load(h, 1, copies(PotionContents.createItemStack(Items.POTION, Potions.AWKWARD), 3));
        FakePlayer player = TestSupport.player(h, "Undecided");
        TestSupport.openAlembic(player, alembic);
        alembic.startReclamation(player);
        h.assertTrue(alembic.ledger() != null, "started");
        alembic.handleAction(player, StationActionC2S.Action.CANCEL_PASSIVE, 0);
        h.assertTrue(alembic.ledger() == null, "cancelled");
        h.assertTrue(TestSupport.count(alembic, INPUT, AlembicBlockEntity.INPUT_SIZE, Items.POTION) == 3, "all three potions back");
        h.assertTrue(alembic.fuelCharges() == 20, "and the charge refunded");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aReclamationKeepsRunningInsideARecoveryBatch(GameTestHelper h) {
        AlembicBlockEntity alembic = load(h, 1, copies(PotionContents.createItemStack(Items.POTION, Potions.AWKWARD), 3));
        FakePlayer player = TestSupport.player(h, "Mover");
        TestSupport.openAlembic(player, alembic);
        alembic.startReclamation(player);
        h.runAfterDelay(60, () -> {
            h.getLevel().destroyBlock(h.absolutePos(STATION), true);
            List<ItemEntity> drops = TestSupport.drops(h, STATION);
            List<ItemStack> batches = TestSupport.droppedStacks(drops, ModItems.RECOVERY_BATCH.get());
            h.assertTrue(batches.size() == 1 && TestSupport.dropped(drops, Items.POTION) == 0, "one batch, no loose potions");
            drops.forEach(Entity::discard);
            h.setBlock(STATION, ModBlocks.ALEMBIC.get());
            AlembicBlockEntity fresh = (AlembicBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(STATION));
            h.assertTrue(TestSupport.use(player, fresh, batches.get(0).copy()).isEmpty(), "installed");
            h.assertTrue(fresh.ledger() != null && fresh.ledger().state() == JobState.RUNNING, "a passive job carries on where it was");
        });
        h.succeedWhen(() -> {
            AlembicBlockEntity fresh = (AlembicBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(STATION));
            h.assertTrue(fresh != null && fresh != alembic && fresh.ledger() == null, "still reclaiming");
            h.assertTrue(count(outputs(fresh, ModItems.SPENT_ALCHEMICAL_SALT.get())) == 1 && count(outputs(fresh, Items.GLASS_BOTTLE)) == 3,
                    "finished once at the new Alembic");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1800)
    public static void noRoomRecoveryRevalidatesOnRoomAndRecoverCommand(GameTestHelper h) {
        AlembicBlockEntity alembic = load(h, 1, copies(graded(Potions.STRENGTH, 40, 0), 3));
        FakePlayer player = purify(h, alembic, "BlockedOut");
        // Fill every output slot with full stacks so compatible returns cannot merge into occupied slots.
        for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE; i++) {
            alembic.inventory().setStackInSlot(OUTPUT + i, new ItemStack(Items.GLASS_BOTTLE, 64));
        }
        h.startSequence().thenWaitUntil(() -> h.assertTrue(alembic.ledger() != null && alembic.ledger().state() == JobState.RECOVERY,
                "waiting for no_room recovery")).thenExecute(() -> {
            h.assertTrue("recovery.immersive_brewing.no_room".equals(alembic.ledger().recoveryReason()),
                    "unexpected recovery reason: " + alembic.ledger().recoveryReason());
            // Compute exact required output slots (2 identical potions merge into 1 slot when another mod raises potion stack size).
            int potionSlots = new ItemStack(Items.POTION).getMaxStackSize() >= 2 ? 1 : 2;
            int needed = potionSlots + 1; // purified potions + 1 sacrificed glass bottle
            for (int i = 0; i < needed - 1; i++) {
                alembic.inventory().setStackInSlot(OUTPUT + i, ItemStack.EMPTY);
            }
            h.assertTrue(alembic.ledger().state() == JobState.RECOVERY, "partial free room still holds in RECOVERY");
            // Clear the final required slot -> onInventoryChanged automatically revalidates to SEALED.
            alembic.inventory().setStackInSlot(OUTPUT + needed - 1, ItemStack.EMPTY);
            h.assertTrue(alembic.ledger().state() == JobState.SEALED && alembic.ledger().recoveryReason() == null,
                    "freeing required output slots clears no_room to SEALED");

            // Also verify direct /immersivebrewing recover <pos> transitions RECOVERY -> SEALED cleanly.
            alembic.ledger().hold("recovery.immersive_brewing.no_room");
            String posArg = alembic.getBlockPos().getX() + " " + alembic.getBlockPos().getY() + " " + alembic.getBlockPos().getZ();
            int[] resHolder = {0};
            var source = h.getLevel().getServer().createCommandSourceStack().withPermission(2).withSuppressedOutput()
                    .withCallback((success, result) -> resHolder[0] = result);
            h.getLevel().getServer().getCommands().performPrefixedCommand(source, "immersivebrewing recover " + posArg);
            int res = resHolder[0];
            h.assertTrue(res > 0 && alembic.ledger().state() == JobState.SEALED && alembic.ledger().recoveryReason() == null,
                    "/immersivebrewing recover <pos> revalidates held job to SEALED");

            // Remove all remaining blocker bottles so only this batch's output is inspected.
            for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE; i++) alembic.inventory().setStackInSlot(OUTPUT + i, ItemStack.EMPTY);
            TestSupport.openAlembic(player, alembic);
            alembic.resume(player);
            h.assertTrue(TestSupport.working(player), "resumed out of cleared no_room");
        }).thenWaitUntil(() -> h.assertTrue(alembic.ledger() == null, "finishing completion")).thenExecute(() -> {
            List<ItemStack> potions = outputs(alembic, Items.POTION);
            h.assertTrue(count(potions) == 2, "two purified potions committed once: " + count(potions));
            h.assertTrue(count(outputs(alembic, Items.GLASS_BOTTLE)) == 1, "one sacrificed bottle returned");
            for (ItemStack p : potions) {
                BrewingMetadata meta = BrewingMetadata.read(p).orElseThrow();
                h.assertTrue(meta.lineage() == LINEAGE && meta.purifications() == 1, "lineage & purification count preserved");
            }
        }).thenSucceed();
    }

    private AlembicGameTests() {}
}
