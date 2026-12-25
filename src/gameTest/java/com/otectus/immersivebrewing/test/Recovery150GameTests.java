package com.otectus.immersivebrewing.test;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.batch.JobLedger;
import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.batch.LedgerCodec;
import com.otectus.immersivebrewing.batch.Operation;
import com.otectus.immersivebrewing.blockentity.AlembicBlockEntity;
import com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.OutputPlacement;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.item.RecoveryBatchItem;
import com.otectus.immersivebrewing.menu.ApothecaryRackMenu;
import com.otectus.immersivebrewing.network.DisplayStacks;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.PlanListS2C;
import com.otectus.immersivebrewing.network.packet.RackPreviewS2C;
import com.otectus.immersivebrewing.network.packet.RackTransferC2S;
import com.otectus.immersivebrewing.recipe.BrewPlan;
import com.otectus.immersivebrewing.registry.ModBlocks;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.testing.KettleTender;
import com.otectus.immersivebrewing.workshop.WorkshopAction;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static com.otectus.immersivebrewing.blockentity.AlembicBlockEntity.OUTPUT;
import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.RACK;
import static com.otectus.immersivebrewing.test.TestSupport.STATION;

/**
 * 1.5.0 Phase 2 regression suite (§3.1–§3.2, §3.6, §7 Phase 2):
 * ownership boundaries across two restart cycles, oversized/malformed opaque ledgers,
 * late output obstruction on Kettle and Alembic reclamation, unproductive purification refusal,
 * DisplayStacks shortening/omission, PlanListS2C fragmentation, and Rack preview/commit concurrency.
 */
@GameTestHolder(ImmersiveBrewing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class Recovery150GameTests {

    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void kettlePartialFillSurvivesTwoRestartCyclesAndPromptsExactHole(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        TestSupport.load(kettle, 3, 1, new ItemStack(Items.NETHER_WART), new ItemStack(Items.SUGAR));
        FakePlayer player = TestSupport.player(h, "TwoRestarts");
        TestSupport.openKettle(player, kettle);
        kettle.startBrew(player, TestSupport.plan(h, kettle, KettleGameTests.SWIFTNESS).key(), 1F, 1F);
        h.assertTrue(TestSupport.working(player), "batch started");
        TestSupport.driveKettle(h, player, KettleTender.competent());
        BlockPos pos = h.absolutePos(STATION);

        // Wait until READY (finalized) before bottling, then test partial fill + 2 restarts + occupied hole.
        boolean[] phaseDone = {false};
        h.onEachTick(() -> {
            if (phaseDone[0]) return;
            BrewersKettleBlockEntity cur = (BrewersKettleBlockEntity) h.getLevel().getBlockEntity(pos);
            if (cur == null || cur.liveProcess() == null || !cur.liveProcess().finalized()) return;
            phaseDone[0] = true;
            // Fill hole 0 only (1 of 3 paid).
            var hand = TestSupport.hand(player, cur);
            h.assertTrue(hand.act(WorkshopParts.K_RACK, WorkshopAction.FILL, 0).accepted(), "hole 0 filled");
            h.assertTrue(cur.ledger() != null && cur.ledger().inputs().size() == 2, "exactly 2 unpaid servings remain");

            // Restart cycle #1: save -> reload from NBT.
            CompoundTag save1 = cur.saveWithFullMetadata(h.getLevel().registryAccess());
            h.getLevel().setBlockEntity(BlockEntity.loadStatic(pos, cur.getBlockState(), save1, h.getLevel().registryAccess()));
            BrewersKettleBlockEntity reloaded1 = (BrewersKettleBlockEntity) h.getLevel().getBlockEntity(pos);
            h.assertTrue(reloaded1 != null && reloaded1.ledger() != null
                    && reloaded1.ledger().state() == JobState.SEALED
                    && reloaded1.ledger().inputs().size() == 2,
                    "restart 1 preserves exact 2 unpaid servings");
            h.assertTrue(!reloaded1.inventory().getStackInSlot(RACK).isEmpty(), "hole 0 finished bottle stays in rack");

            // Restart cycle #2: save -> reload from NBT again.
            CompoundTag save2 = reloaded1.saveWithFullMetadata(h.getLevel().registryAccess());
            h.getLevel().setBlockEntity(BlockEntity.loadStatic(pos, reloaded1.getBlockState(), save2, h.getLevel().registryAccess()));
            BrewersKettleBlockEntity reloaded2 = (BrewersKettleBlockEntity) h.getLevel().getBlockEntity(pos);
            h.assertTrue(reloaded2 != null && reloaded2.ledger() != null
                    && reloaded2.ledger().inputs().size() == 2,
                    "restart 2 still preserves exact 2 unpaid servings");

            // Unseal and obstruct hole 1 with a bottle in rack slot 1 (via direct put/inventory).
            TestSupport.unseal(player, reloaded2);
            reloaded2.inventory().setStackInSlot(RACK + 1, new ItemStack(Items.GLASS_BOTTLE));
            var hand2 = TestSupport.hand(player, reloaded2);
            var blocked = hand2.act(WorkshopParts.K_RACK + 1, WorkshopAction.FILL, 0);
            h.assertTrue(!blocked.accepted() && blocked.reason() != null
                    && blocked.reason().getString().contains("2"),
                    "occupied hole 1 reports 1-based hole 2: " + blocked.reason());
            // Clear obstruction and fill remaining 2 servings without replaying reaction.
            reloaded2.inventory().setStackInSlot(RACK + 1, ItemStack.EMPTY);
            h.assertTrue(hand2.act(WorkshopParts.K_RACK + 1, WorkshopAction.FILL, 0).accepted(), "hole 1 filled after clearing");
            h.assertTrue(hand2.act(WorkshopParts.K_RACK + 2, WorkshopAction.FILL, 0).accepted(), "hole 2 filled to close batch");
            h.assertTrue(reloaded2.ledger() == null, "batch closed cleanly");
            h.assertTrue(TestSupport.count(reloaded2, RACK, 6, Items.POTION) == 3, "total 3 potions exact across 2 restarts");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void alembicLateNoRoomOnReclaimPreservesElapsedAndResumesCleanly(GameTestHelper h) {
        AlembicBlockEntity alembic = AlembicGameTests.load(h, 1,
                AlembicGameTests.copies(PotionContents.createItemStack(Items.POTION, Potions.AWKWARD), 3));
        FakePlayer player = TestSupport.player(h, "ReclaimLate");
        TestSupport.openAlembic(player, alembic);
        alembic.startReclamation(player);
        h.assertTrue(alembic.ledger() != null && alembic.ledger().operation() == Operation.RECLAIM, "reclaim started");

        // Block all 6 output slots AFTER start so completion hits late no_room!
        for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE; i++) {
            alembic.inventory().setStackInSlot(OUTPUT + i, new ItemStack(Items.DIAMOND_SWORD));
        }
        int duration = Math.max(1, alembic.ledger().snapshot().getInt("duration"));
        for (int t = 0; t < duration + 5; t++) alembic.serverTick();

        h.assertTrue(alembic.ledger() != null && alembic.ledger().state() == JobState.RECOVERY
                && "recovery.immersive_brewing.no_room".equals(alembic.ledger().recoveryReason()),
                "late obstruction holds reclaim in RECOVERY with no_room instead of dropping");
        h.assertTrue(alembic.ledger().simState().length > 0 && alembic.ledger().simState()[0] == duration,
                "elapsed ticks persisted capped at duration: " + (alembic.ledger().simState().length > 0 ? alembic.ledger().simState()[0] : -1));
        h.assertTrue(TestSupport.drops(h, STATION).isEmpty(), "nothing dropped loose on late obstruction");

        // Save and reload across restart while held in RECOVERY.
        BlockPos pos = h.absolutePos(STATION);
        CompoundTag saved = alembic.saveWithFullMetadata(h.getLevel().registryAccess());
        h.getLevel().setBlockEntity(BlockEntity.loadStatic(pos, alembic.getBlockState(), saved, h.getLevel().registryAccess()));
        AlembicBlockEntity reloaded = (AlembicBlockEntity) h.getLevel().getBlockEntity(pos);
        h.assertTrue(reloaded != null && reloaded.ledger() != null && reloaded.ledger().state() == JobState.RECOVERY,
                "held reclaim survives restart");

        // Clear output slots -> auto-revalidates to SEALED!
        for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE; i++) {
            reloaded.inventory().setStackInSlot(OUTPUT + i, ItemStack.EMPTY);
        }
        h.assertTrue(reloaded.ledger().state() == JobState.SEALED, "clearing outputs moves RECLAIM from RECOVERY to SEALED");

        // Passive resume() moves back to RUNNING, and next tick completes since duration already elapsed!
        TestSupport.openAlembic(player, reloaded);
        reloaded.resume(player);
        h.assertTrue(reloaded.ledger() != null && reloaded.ledger().state() == JobState.RUNNING, "passive RECLAIM resumed");
        reloaded.serverTick();
        h.assertTrue(reloaded.ledger() == null, "due RECLAIM finished on next loaded tick");
        h.assertTrue(TestSupport.count(reloaded, OUTPUT, AlembicBlockEntity.OUTPUT_SIZE, ModItems.SPENT_ALCHEMICAL_SALT.get()) == 1
                && TestSupport.count(reloaded, OUTPUT, AlembicBlockEntity.OUTPUT_SIZE, Items.GLASS_BOTTLE) == 3,
                "exact salt + 3 bottles placed without drops");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void alembicUnproductivePurificationRefusedAndPreviewChecksCoolant(GameTestHelper h) {
        int prevCap = ServerConfig.PURIFICATION_QUALITY_CAP.get();
        try {
            // Even with configured cap 89, QualityMath.purified(70, 100, 89) == 70 <= 70 -> refused!
            ServerConfig.PURIFICATION_QUALITY_CAP.set(89);
            AlembicBlockEntity alembic = AlembicGameTests.load(h, 1,
                    AlembicGameTests.copies(AlembicGameTests.graded(Potions.STRENGTH, 70, 0), 3));
            h.assertTrue(alembic.purifyPlan().problem() != null,
                    "unproductive quality 70 purification refused even when cap=89");

            // Preview checks coolant independently from reclaimProblem.
            AlembicBlockEntity dry = AlembicGameTests.load(h, 1,
                    AlembicGameTests.copies(AlembicGameTests.graded(Potions.STRENGTH, 40, 0), 3));
            IFluidHandler fluid = TestSupport.fluids(dry, Direction.UP);
            if (fluid != null) {
                fluid.drain(1000, IFluidHandler.FluidAction.EXECUTE);
            }
            AlembicBlockEntity.OperationPreview preview = dry.operationPreview();
            h.assertTrue(preview.problem() != null, "operationPreview reports missing coolant on purify");
            h.assertTrue(preview.reclaimProblem() == null, "reclaimProblem stays independent when dry jacket blocks purify");
            h.assertTrue(preview.coolantAvailable() == 0 && preview.coolantNeeded() == 250, "coolant counts reported");
        } finally {
            ServerConfig.PURIFICATION_QUALITY_CAP.set(prevCap);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void oversizedAndMalformedLedgersNeverCrashChunkSaveOrExtractUnsafely(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        BlockPos pos = h.absolutePos(STATION);

        // 1. Oversized (>256 KiB) opaque ledger loads as unknown(oversizedRaw=true), saves safely without throwing,
        // omits internals from getUpdateTag, and refuses RecoveryBatchItem.create().
        CompoundTag hugeLedger = new CompoundTag();
        hugeLedger.putInt("schema", 3);
        hugeLedger.putString("state", "SEALED");
        hugeLedger.putString("operation", "BREW");
        hugeLedger.putByteArray("huge_opaque", new byte[LedgerCodec.MAX_BYTES + 1024]);

        CompoundTag stationSave = kettle.saveWithFullMetadata(h.getLevel().registryAccess());
        stationSave.put("Ledger", hugeLedger);
        h.getLevel().setBlockEntity(BlockEntity.loadStatic(pos, kettle.getBlockState(), stationSave, h.getLevel().registryAccess()));
        BrewersKettleBlockEntity loaded = (BrewersKettleBlockEntity) h.getLevel().getBlockEntity(pos);
        h.assertTrue(loaded != null && loaded.ledger() != null && loaded.ledger().oversizedRaw()
                && loaded.ledger().state() == JobState.RECOVERY
                && "recovery.immersive_brewing.oversized".equals(loaded.ledger().recoveryReason()),
                "oversized ledger held in RECOVERY with oversizedRaw=true");

        // Chunk save must succeed without throwing!
        CompoundTag resaved = loaded.saveWithFullMetadata(h.getLevel().registryAccess());
        h.assertTrue(resaved.getCompound("Ledger").getByteArray("huge_opaque").length == LedgerCodec.MAX_BYTES + 1024,
                "oversized raw disk payload retained verbatim on resave");
        // Observer update tag must stay bounded (<= 128 KiB) and never include Ledger!
        CompoundTag updateTag = loaded.getUpdateTag(h.getLevel().registryAccess());
        h.assertTrue(!updateTag.contains("Ledger") && DisplayStacks.measuredNbtSize(updateTag) <= DisplayStacks.MAX_UPDATE_TAG_BYTES,
                "getUpdateTag excludes ledger and stays within 128 KiB");
        // RecoveryBatchItem refuses unsafe extraction.
        boolean refusedExtract = false;
        try {
            RecoveryBatchItem.create(new ItemStack(ModItems.RECOVERY_BATCH.get()), loaded.stationId(), loaded.ledger(),
                    Component.empty());
        } catch (IllegalStateException expected) {
            refusedExtract = true;
        }
        h.assertTrue(refusedExtract, "RecoveryBatchItem blocks extracting oversizedRaw ledger");

        // 2. Malformed list (>32 inputs) is rejected into JobLedger.unknown rather than truncated to 32.
        CompoundTag overList = new CompoundTag();
        overList.putInt("schema", 2);
        overList.putString("state", "SEALED");
        overList.putString("operation", "BREW");
        ListTag tooMany = new ListTag();
        for (int i = 0; i < LedgerCodec.MAX_STACKS + 3; i++) {
            tooMany.add(LedgerCodec.saveStack(TestSupport.water(), h.getLevel().registryAccess()));
        }
        overList.put("inputs", tooMany);
        JobLedger rejected = LedgerCodec.load(overList, h.getLevel().registryAccess());
        h.assertTrue(rejected.unknownSchema() != null && rejected.state() == JobState.RECOVERY,
                "oversized list rejected as opaque unknown rather than truncated");

        // 3. Repeated onBroken drops contents at most once.
        BrewersKettleBlockEntity freshKettle = TestSupport.kettle(h);
        freshKettle.inventory().setStackInSlot(RACK, TestSupport.water());
        freshKettle.onBroken();
        freshKettle.onBroken();
        List<ItemEntity> drops = TestSupport.drops(h, STATION);
        h.assertTrue(TestSupport.dropped(drops, Items.POTION) == 1, "repeated onBroken drops inventory exactly once");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void displayStacksShorteningAndPlanFragmentationRoundTrip(GameTestHelper h) {
        // Oversized (>4 KiB) display stack is projected safely with shortened marker; distinct NBT stays separate.
        ItemStack hugePotion = PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS);
        TestSupport.editCustomTag(hugePotion, t -> t.putByteArray("mod_blob", new byte[DisplayStacks.MAX_STACK_BYTES + 512]));
        ItemStack plainBottle = new ItemStack(Items.GLASS_BOTTLE, 7);
        DisplayStacks.Summary summary = DisplayStacks.summarize(List.of(hugePotion, hugePotion.copy(), plainBottle));
        h.assertTrue(summary.entries().size() == 2 && summary.entries().get(0).total() == 2
                && summary.entries().get(0).shortened()
                && summary.entries().get(0).icon().getCount() == 1
                && DisplayStacks.measuredItemSize(summary.entries().get(0).icon()) <= DisplayStacks.MAX_STACK_BYTES
                && summary.entries().get(1).total() == 7 && !summary.entries().get(1).shortened(),
                "DisplayStacks groups before projection, shortens >4 KiB stack, keeps count-1 icons");

        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            summary.write(buf);
            DisplayStacks.Summary decoded = DisplayStacks.Summary.read(buf);
            h.assertTrue(buf.readableBytes() == 0 && decoded.entries().size() == 2
                    && decoded.entries().get(0).shortened() && decoded.entries().get(0).total() == 2,
                    "DisplayStacks.Summary wire round-trip exact");
        } finally {
            buf.release();
        }

        // PlanListS2C fragmentation + FragmentAssembler round-trip.
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        TestSupport.load(kettle, 3, 1, new ItemStack(Items.NETHER_WART), new ItemStack(Items.SUGAR));
        BrewPlan plan = TestSupport.plan(h, kettle, KettleGameTests.SWIFTNESS);
        List<PlanListS2C.Entry> many = new ArrayList<>();
        List<ItemStack> rem = new ArrayList<>();
        for (int i = 0; i < 32; i++) {
            final int idx = i;
            ItemStack s = new ItemStack(Items.WOODEN_SWORD);
            TestSupport.editCustomTag(s, t -> t.putString("big", ("x" + idx).repeat(800)));
            rem.add(s);
        }
        PlanListS2C.Entry heavy = new PlanListS2C.Entry(plan.key(), plan.output(), List.of(), List.of(),
                2, 20, rem, true, null, false, 1, 15, true, 6, 50, 0, false);
        for (int i = 0; i < 10; i++) many.add(heavy);
        PlanListS2C full = new PlanListS2C(BlockPos.ZERO, 1L, 0, 0, 1, 5, 0, TestSupport.water(), 3, null, many, 0, 10, false, 0, "");
        List<PlanListS2C> parts = PlanListS2C.fragment(full);
        h.assertTrue(parts.size() >= 2 && parts.size() <= PlanListS2C.MAX_PARTS,
                "heavy plan list split into multiple fragments: " + parts.size());
        PlanListS2C.FragmentAssembler assembler = new PlanListS2C.FragmentAssembler();
        PlanListS2C reassembled = null;
        for (PlanListS2C p : parts) {
            RegistryFriendlyByteBuf fb = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
            try {
                p.encode(fb);
                h.assertTrue(fb.readableBytes() <= DisplayStacks.MAX_PAGE_BYTES, "each fragment <= 256 KiB");
                reassembled = assembler.accept(PlanListS2C.decode(fb));
            } finally {
                fb.release();
            }
        }
        h.assertTrue(reassembled != null && reassembled.entries().size() == 10, "all 10 entries reassembled cleanly");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void rackTransferPreviewRejectsStaleConcurrentEditAndLegacyButton10(GameTestHelper h) {
        h.setBlock(STATION, ModBlocks.APOTHECARY_RACK.get());
        ApothecaryRackBlockEntity rack = (ApothecaryRackBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(STATION));
        h.assertTrue(rack != null, "rack created");
        ItemStack swift = PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS);
        rack.inventory().setStackInSlot(0, swift.copy());

        FakePlayer player = TestSupport.player(h, "RackTester");
        ItemStack carrier = new ItemStack(ModItems.BATCH_CARRIER.get());
        player.getInventory().setItem(0, carrier);
        ApothecaryRackMenu menu = new ApothecaryRackMenu(5, player.getInventory(), rack.getBlockPos());
        player.containerMenu = menu;

        // Old PACK_BUTTON (10) is rejected under Protocol 10.
        h.assertTrue(!menu.clickMenuButton(player, ApothecaryRackMenu.PACK_BUTTON),
                "legacy PACK_BUTTON 10 must be rejected");
        h.assertTrue(!rack.inventory().getStackInSlot(0).isEmpty(), "rack unchanged after rejected button 10");

        List<RackPreviewS2C> replies = new ArrayList<>();
        var prevSink = ModNetwork.fakePlayerSink;
        ModNetwork.fakePlayerSink = (sp, msg) -> {
            if (msg instanceof RackPreviewS2C p) replies.add(p);
        };
        try {
            // 1. Request preview (req=1, PACK, carrierSlot=0).
            rack.handleRackTransfer(player, menu, new RackTransferC2S(rack.getBlockPos(), 5, 1, RackTransferC2S.Direction.PACK, 0, false));
            h.assertTrue(replies.size() == 1 && replies.get(0).movable() == 1 && replies.get(0).remaining() == 0,
                    "preview reports 1 movable item");

            // 2. Concurrent edit invalidates bound preview before commit.
            rack.inventory().setStackInSlot(1, TestSupport.water());
            rack.handleRackTransfer(player, menu, new RackTransferC2S(rack.getBlockPos(), 5, 1, RackTransferC2S.Direction.PACK, 0, true));
            h.assertTrue(!rack.inventory().getStackInSlot(0).isEmpty() && CarrierContents.isEmpty(player.getInventory().getItem(0)),
                    "concurrent edit prevented stale commit");
            h.assertTrue(replies.size() == 2 && "staging.immersive_brewing.changed".equals(replies.get(1).reasonKey()),
                    "stale commit returned refreshed changed preview");

            // 3. Fresh preview + matching commit moves both items cleanly.
            rack.handleRackTransfer(player, menu, new RackTransferC2S(rack.getBlockPos(), 5, 2, RackTransferC2S.Direction.PACK, 0, false));
            h.assertTrue(replies.size() == 3 && replies.get(2).movable() == 2, "fresh preview sees 2 items");
            rack.handleRackTransfer(player, menu, new RackTransferC2S(rack.getBlockPos(), 5, 2, RackTransferC2S.Direction.PACK, 0, true));
            h.assertTrue(rack.inventory().getStackInSlot(0).isEmpty() && rack.inventory().getStackInSlot(1).isEmpty()
                    && CarrierContents.count(player.getInventory().getItem(0)) == 2,
                    "confirmed commit packed both items into explicit carrier");
        } finally {
            ModNetwork.fakePlayerSink = prevSink;
            player.containerMenu = player.inventoryMenu;
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void outputPlacementMergesFirstAndChecksFixedDestinations(GameTestHelper h) {
        ItemStack bottle1 = new ItemStack(Items.GLASS_BOTTLE, 60);
        ItemStack bottle2 = new ItemStack(Items.GLASS_BOTTLE, 10);
        var plan = OutputPlacement.planPooled(
                14,
                List.of(bottle1.copy(), ItemStack.EMPTY, ItemStack.EMPTY),
                new int[] {64, 64, 64},
                new boolean[] {false, false, false},
                List.of(bottle2),
                false,
                "no_room");
        h.assertTrue(plan.ok()
                && plan.finalSlots().get(0).getCount() == 64
                && plan.finalSlots().get(1).getCount() == 6
                && plan.finalSlots().get(2).isEmpty(),
                "pooled placement merges into existing stack first then ascending empty slot");

        var dupFixed = OutputPlacement.planFixed(
                0,
                List.of(ItemStack.EMPTY, ItemStack.EMPTY),
                new int[] {1, 1},
                new boolean[] {false, false},
                new int[] {0, 0},
                List.of(TestSupport.water(), TestSupport.water()),
                true,
                "blocked");
        h.assertTrue(!dupFixed.ok(), "fixed placement rejects duplicate slot indices");
        h.succeed();
    }

    private Recovery150GameTests() {}
}
