package com.otectus.immersivebrewing.test;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.integration.diegesis.BrewingStations;
import com.otectus.immersivebrewing.interaction.StationOffsets;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.interaction.WorkshopPresence;
import com.otectus.immersivebrewing.interaction.WorkshopResult;
import com.otectus.immersivebrewing.network.packet.WorkshopIntentC2S;
import com.otectus.immersivebrewing.registry.ModBlocks;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.testing.WorkshopHand;
import com.otectus.immersivebrewing.workshop.Effort;
import com.otectus.immersivebrewing.workshop.WorkshopAction;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.station.StationContext;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.function.Supplier;

import static com.otectus.immersivebrewing.test.TestSupport.STATION;

/**
 * Admission of Diegesis sessions through the library's real server open path (handoff 5.3), on whichever Diegesis this run
 * loaded: Brewing's ticket, the library's own checks (a protection check of its own after Brewing's open condition) and
 * Brewing's revalidation of use permission, with a claim stand-in that refuses by cancelling or by {@code useBlock = DENY};
 * also the Rack's pack and unpack, and a logout and reconnect, while the library presents the view (handoff 5.2).
 *
 * <p><b>Limitation:</b> fake players have no network channel, so these tests enter the library through its own test seam
 * {@code StationManager.openWithoutChannelCheck} (public, documented by Diegesis for game tests and mock players), which runs
 * the same checks as a client's open request minus the channel test. Nothing about the client, the camera or the network is
 * certified here; the packaged client, dedicated-server and two-client runs (tools/run_dependency_matrix.py) cover those.</p>
 *
 * <p>Registered only when Diegesis is loaded ({@link DiegesisGameTests}).</p>
 */
@PrefixGameTestTemplate(false)
public final class DiegesisAdmissionGameTests {

    /** The library's real server open path for a player without its network channel (see the class comment). Test code only. */
    private static boolean libraryOpens(ServerPlayer player, BlockPos pos) {
        return com.pockyl.diegesis.impl.server.StationManager.get(player.server).openWithoutChannelCheck(player, pos);
    }

    private static boolean inLibrarySession(ServerPlayer player, BlockPos pos) {
        return Diegesis.activeStation(player.serverLevel(), pos).map(StationContext::users).map(u -> u.contains(player)).orElse(false);
    }

    private static void ticket(ServerPlayer player, BlockPos pos) {
        BrewingStations.issue(player, pos, WorkshopPresence.epoch(player.getUUID()));
    }

    /** The translation key a refusal names (a result's reason is a translatable component). */
    private static String key(WorkshopResult result) {
        return result.reason() != null && result.reason().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                ? t.getKey() : String.valueOf(result.reason());
    }

    private static String libraryVersion() {
        return ModList.get().getModContainerById("diegesis").map(c -> c.getModInfo().getVersion().toString()).orElse("none");
    }

    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void everyStationOpensThroughTheLibraryOnATicket(GameTestHelper h) {
        record Case(BlockPos at, Supplier<? extends Block> block, WorkshopKind kind) {}
        List<Case> cases = List.of(new Case(STATION, ModBlocks.BREWERS_KETTLE, WorkshopKind.KETTLE),
                new Case(STATION.east(), ModBlocks.APOTHECARY_MORTAR, WorkshopKind.MORTAR),
                new Case(STATION.west(), ModBlocks.ALEMBIC, WorkshopKind.ALEMBIC),
                new Case(STATION.north(), ModBlocks.APOTHECARY_RACK, WorkshopKind.RACK));
        FakePlayer player = TestSupport.player(h, "Admitted");
        for (Case c : cases) {
            h.setBlock(c.at(), c.block().get());
            BlockPos pos = h.absolutePos(c.at());
            if (h.getLevel().getBlockEntity(pos) instanceof StationBlockEntity station) station.openWorkingView(player);
            else WorkshopPresence.enter(player, pos, c.kind());
            h.assertTrue(WorkshopPresence.at(player, pos), c.kind() + ": the working view did not open");
            h.assertFalse(libraryOpens(player, pos), c.kind() + ": the library opened without a ticket");
            ticket(player, pos);
            h.assertTrue(libraryOpens(player, pos), c.kind() + ": the ticketed session was refused on Diegesis " + libraryVersion());
            h.assertTrue(inLibrarySession(player, pos), c.kind() + ": the library has no session for the player");
            h.assertFalse(BrewingStations.hasTicket(player.getUUID()), c.kind() + ": the ticket was not consumed");
            h.assertTrue(WorkshopPresence.at(player, pos), c.kind() + ": opening the session ended the working view");
            WorkshopPresence.leave(player, "");
            h.assertFalse(inLibrarySession(player, pos), c.kind() + ": leaving the view kept the library session");
        }
        h.succeed();
    }

    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void aClaimThatCancelsUseEndsTheViewInsteadOfOpening(GameTestHelper h) {
        deniedBeforeTheLibraryOpens(h, ClaimFixture.Mode.CANCEL, "Cancelled");
    }

    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void aClaimThatDeniesBlockUseEndsTheViewToo(GameTestHelper h) {
        // The library's own check reads only cancellation; Brewing's revalidation also honours useBlock = DENY.
        deniedBeforeTheLibraryOpens(h, ClaimFixture.Mode.DENY_BLOCK, "Denied");
    }

    /** An already issued ticket, and permission withdrawn before the library opens (handoff 5.3, items 2 to 4 and 6). */
    private static void deniedBeforeTheLibraryOpens(GameTestHelper h, ClaimFixture.Mode mode, String name) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        TestSupport.load(kettle, 3, 1, new ItemStack(Items.NETHER_WART), new ItemStack(Items.SUGAR));
        FakePlayer player = TestSupport.player(h, name);
        BlockPos pos = kettle.getBlockPos();
        // A running batch with a bottle in hand: a real lease that a refusal must release.
        TestSupport.openKettle(player, kettle);
        kettle.startBrew(player, TestSupport.plan(h, kettle, KettleGameTests.SWIFTNESS).key(), 1F, 1F);
        h.assertTrue(TestSupport.working(player) && WorkshopPresence.at(player, pos), "the batch was set out at an open view");
        WorkshopHand hand = TestSupport.hand(player, kettle);
        h.assertTrue(hand.act(WorkshopParts.K_RACK, WorkshopAction.GRAB, 0).accepted(), "a bottle is lifted");
        h.assertFalse(kettle.buildWorkshopSnapshot().getList("held", 10).isEmpty(), "the carry lease is held");
        ticket(player, pos);
        CompoundTag before = kettle.saveWithoutMetadata();
        ClaimFixture.claim(player, pos, mode);
        try {
            h.assertFalse(libraryOpens(player, pos), mode + ": the library opened for a player who may not use the block");
            h.assertFalse(inLibrarySession(player, pos), mode + ": a library session exists");
            h.assertFalse(BrewingStations.hasTicket(player.getUUID()), mode + ": the refused ticket is still usable");
            h.assertFalse(WorkshopPresence.at(player, pos), mode + ": the working view outlived the refusal (a native fallback could use it)");
            h.assertTrue("workshop.immersive_brewing.refuse.protected".equals(TestSupport.lastFocusEnd(player)),
                    mode + ": the client was not told why the view ended: " + TestSupport.lastFocusEnd(player));
            h.assertTrue(kettle.buildWorkshopSnapshot().getList("held", 10).isEmpty(), mode + ": the carry lease survived");
            h.assertTrue(before.equals(kettle.saveWithoutMetadata()), mode + ": the refusal changed the kettle's contents");
            // Nothing is left to replay or to operate: no ticket, no view, and the claim lifted changes neither.
            WorkshopResult grab = hand.act(WorkshopParts.K_RACK, WorkshopAction.GRAB, 0);
            h.assertFalse(grab.accepted(), mode + ": an intent was accepted after the refusal (" + key(grab) + ")");
            ClaimFixture.release(player);
            h.assertFalse(libraryOpens(player, pos), mode + ": a replayed open was accepted after the claim lifted");
            h.assertTrue(before.equals(kettle.saveWithoutMetadata()), mode + ": the replays changed the kettle");
        } finally {
            ClaimFixture.release(player);
        }
        h.succeed();
    }

    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void theLibrarysOwnCheckComesAfterBrewingsAndTheTicketIsAlreadySpent(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = TestSupport.player(h, "Ordered");
        BlockPos pos = kettle.getBlockPos();
        TestSupport.openView(player, kettle);
        ticket(player, pos);
        // Allows the first hook call (Brewing's revalidation inside the open condition) and refuses any later one: only a
        // library that asks again itself, after the condition, is refused.
        ClaimFixture.claimAfter(player, pos, ClaimFixture.Mode.CANCEL, 1);
        int callsBefore = ClaimFixture.calls(player);
        boolean opened;
        try {
            opened = libraryOpens(player, pos);
        } finally {
            ClaimFixture.release(player);
        }
        int asked = ClaimFixture.calls(player) - callsBefore;
        String version = libraryVersion();
        ImmersiveBrewing.LOGGER.info("[admission order] Diegesis {}: {} block-use hook call(s) for one open, opened={}", version, asked, opened);
        h.assertTrue(asked == 2, "Diegesis " + version + ": expected Brewing's and the library's own hook call, saw " + asked);
        h.assertFalse(BrewingStations.hasTicket(player.getUUID()), "the ticket is spent by the first request, whatever its outcome");
        h.assertFalse(opened || inLibrarySession(player, pos), "the library's own check refused, yet the session opened");
        // Brewing's own validation allowed this use, so its view stays: the native host presents a view Brewing authorised.
        h.assertTrue(WorkshopPresence.at(player, pos), "a refusal by the library's second check must not cost a view Brewing allowed");
        WorkshopPresence.leave(player, "");
        h.succeed();
    }

    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void usedExpiredAndEarlierViewTicketsAreRefusedByTheLibrary(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = TestSupport.player(h, "Replayer");
        BlockPos pos = kettle.getBlockPos();
        TestSupport.openView(player, kettle);
        ticket(player, pos);
        h.assertTrue(libraryOpens(player, pos), "the first open");
        h.assertFalse(libraryOpens(player, pos), "a used ticket opened again");
        h.assertTrue(inLibrarySession(player, pos) && WorkshopPresence.at(player, pos), "the refused replay disturbed the open session");
        WorkshopPresence.leave(player, "");
        // A ticket from an earlier view of the same station: the view's epoch has moved on.
        TestSupport.openView(player, kettle);
        ticket(player, pos);
        TestSupport.hand(player, kettle).act(0, WorkshopAction.FOCUS, 0);
        h.assertFalse(libraryOpens(player, pos), "a ticket for an earlier view epoch was accepted");
        h.assertTrue(WorkshopPresence.at(player, pos), "a stale ticket is not a protection refusal: the view Brewing validated stays");
        // An expired ticket.
        ticket(player, pos);
        h.runAfterDelay(BrewingStations.TICKET_TICKS + 5, () -> {
            h.assertFalse(libraryOpens(player, pos), "an expired ticket was accepted");
            h.assertFalse(BrewingStations.hasTicket(player.getUUID()), "the expired ticket was kept");
            WorkshopPresence.leave(player, "");
            h.succeed();
        });
    }

    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void intentsFromAnEarlierViewOrAnotherDimensionChangeNothing(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        TestSupport.load(kettle, 3, 2);
        FakePlayer player = TestSupport.player(h, "Stale");
        TestSupport.openView(player, kettle);
        int first = WorkshopPresence.epoch(player.getUUID());
        WorkshopHand hand = TestSupport.hand(player, kettle);
        h.assertTrue(hand.act(0, WorkshopAction.FOCUS, 0).accepted(), "a resumed view");
        h.assertTrue(WorkshopPresence.epoch(player.getUUID()) != first, "the resumed view has a new epoch");
        CompoundTag before = kettle.saveWithoutMetadata();
        WorkshopIntentC2S grab = hand.envelope(hand.nextSequence(), WorkshopParts.K_PADDLE, WorkshopAction.GRAB, 0, 0, 0, false, Effort.NORMAL, false);
        h.assertFalse(com.otectus.immersivebrewing.interaction.WorkshopIntents.receive(player, hand.withEpoch(grab, first)).accepted(),
                "an intent from the earlier view was accepted");
        WorkshopIntentC2S nether = new WorkshopIntentC2S(Level.NETHER.location(), grab.pos(), grab.job(), grab.epoch(), hand.nextSequence() + 1,
                grab.part(), grab.action(), grab.argument(), grab.x(), grab.z(), grab.flags(), grab.expected());
        h.assertFalse(com.otectus.immersivebrewing.interaction.WorkshopIntents.receive(player, nether).accepted(),
                "an intent for another dimension was accepted");
        h.assertTrue(kettle.buildWorkshopSnapshot().getList("held", 10).isEmpty() && before.equals(kettle.saveWithoutMetadata()),
                "a refused intent changed the kettle");
        WorkshopPresence.leave(player, "");
        h.succeed();
    }

    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void aResumedViewAsksPermissionAgain(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        BlockPos pos = kettle.getBlockPos();
        for (ClaimFixture.Mode mode : ClaimFixture.Mode.values()) {
            FakePlayer player = TestSupport.player(h, "Resumer" + mode.ordinal());
            TestSupport.openView(player, kettle);
            WorkshopHand hand = TestSupport.hand(player, kettle);
            h.assertTrue(hand.act(0, WorkshopAction.FOCUS, 0).accepted(), mode + ": resuming an allowed view");
            ClaimFixture.claim(player, pos, mode);
            try {
                WorkshopResult resumed = hand.act(0, WorkshopAction.FOCUS, 0);
                h.assertTrue(!resumed.accepted() && "workshop.immersive_brewing.refuse.protected".equals(key(resumed)),
                        mode + ": a view was resumed for a player who may not use the block (" + resumed.kind() + " " + key(resumed) + ")");
                h.assertFalse(WorkshopPresence.at(player, pos), mode + ": the refused resume left the view open");
            } finally {
                ClaimFixture.release(player);
            }
        }
        h.succeed();
    }

    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void neighbourSwitchingHonoursBothKindsOfRefusal(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        BlockPos mortar = TestSupport.mortar(h, STATION.east()).getBlockPos();
        for (ClaimFixture.Mode mode : ClaimFixture.Mode.values()) {
            FakePlayer player = TestSupport.player(h, "Switcher" + mode.ordinal());
            TestSupport.openView(player, kettle);
            ClaimFixture.claim(player, mortar, mode);
            try {
                WorkshopResult moved = TestSupport.hand(player, kettle).act(0, WorkshopAction.SWITCH_STATION, StationOffsets.pack(kettle.getBlockPos(), mortar));
                h.assertTrue(!moved.accepted() && "workshop.immersive_brewing.refuse.protected".equals(key(moved)),
                        mode + ": the view went over to a station the player may not use (" + moved.kind() + " " + key(moved) + ")");
                h.assertTrue(WorkshopPresence.at(player, kettle.getBlockPos()), mode + ": the refused switch lost the view");
            } finally {
                ClaimFixture.release(player);
            }
            WorkshopPresence.leave(player, "");
        }
        h.succeed();
    }

    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void interruptionsEndTheLibrarySessionWithTheView(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        BlockPos kettlePos = kettle.getBlockPos();
        FakePlayer walker = TestSupport.player(h, "Walker2");
        TestSupport.openView(walker, kettle);
        ticket(walker, kettlePos);
        h.assertTrue(libraryOpens(walker, kettlePos) && inLibrarySession(walker, kettlePos), "the walker's session opened");
        BlockPos mortarPos = TestSupport.mortar(h, STATION.east()).getBlockPos();
        FakePlayer breaker = TestSupport.player(h, "Breaker");
        TestSupport.openView(breaker, (StationBlockEntity) h.getLevel().getBlockEntity(mortarPos));
        ticket(breaker, mortarPos);
        h.assertTrue(libraryOpens(breaker, mortarPos) && inLibrarySession(breaker, mortarPos), "the second session opened");
        // Walking out of reach (Brewing's presence ends the view) and breaking the station under an open session.
        walker.setPos(walker.getX() + 20, walker.getY(), walker.getZ());
        h.destroyBlock(STATION.east());
        h.runAfterDelay(10, () -> {
            h.assertFalse(WorkshopPresence.at(walker, kettlePos), "the view outlived the walk out of reach");
            h.assertFalse(inLibrarySession(walker, kettlePos), "the library session outlived the view it presented");
            h.assertFalse(WorkshopPresence.at(breaker, mortarPos), "a view outlived its station");
            h.assertFalse(inLibrarySession(breaker, mortarPos), "a library session outlived its station");
            h.assertFalse(BrewingStations.hasTicket(walker.getUUID()) || BrewingStations.hasTicket(breaker.getUUID()), "a ticket survived");
            h.succeed();
        });
    }

    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void noStationsLibraryLogicCanChangeAnything(GameTestHelper h) {
        FakePlayer player = TestSupport.player(h, "Inert");
        record Case(BlockPos at, Supplier<? extends Block> block) {}
        for (Case c : List.of(new Case(STATION, ModBlocks.BREWERS_KETTLE), new Case(STATION.east(), ModBlocks.APOTHECARY_MORTAR),
                new Case(STATION.west(), ModBlocks.ALEMBIC), new Case(STATION.north(), ModBlocks.APOTHECARY_RACK))) {
            h.setBlock(c.at(), c.block().get());
            BlockPos pos = h.absolutePos(c.at());
            var be = h.getLevel().getBlockEntity(pos);
            var type = Diegesis.stationFor(be.getBlockState()).orElseThrow();
            CompoundTag before = be.saveWithoutMetadata();
            var context = new LibraryContexts.Context(type, be, List.of(player));
            var logic = type.logic().create(context);
            h.assertFalse(logic.mayPlace(context, player, new com.pockyl.diegesis.api.state.SlotRef("any", 0), new ItemStack(Items.SUGAR)), type.id() + " placement");
            h.assertFalse(logic.mayTake(context, player, new com.pockyl.diegesis.api.state.SlotRef("any", 0)), type.id() + " take");
            h.assertTrue(logic.takeOutput(context, player, "output").isEmpty(), type.id() + " output");
            logic.onControlChanged(context, player, "any", 1F);
            logic.onButton(context, player, "any");
            logic.onCustomAction(context, player, "any", new CompoundTag());
            for (int i = 0; i < 20; i++) logic.tick(context);
            h.assertTrue(before.equals(be.saveWithoutMetadata()), type.id() + ": a library callback changed the station");
        }
        h.succeed();
    }

    /**
     * The Rack's pack and unpack through its working view while the library presents it (handoff 5.2): exact counts both
     * ways, a full position refuses a second bottle, and the bottles are only ever in the Rack or the carrier.
     */
    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void theRacksPackAndUnpackStayExactInTheLibrarySession(GameTestHelper h) {
        h.setBlock(STATION, ModBlocks.APOTHECARY_RACK.get());
        BlockPos pos = h.absolutePos(STATION);
        ApothecaryRackBlockEntity rack = (ApothecaryRackBlockEntity) h.getLevel().getBlockEntity(pos);
        for (int i = 0; i < 3; i++) rack.inventory().setStackInSlot(i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.SWIFTNESS));
        FakePlayer player = TestSupport.player(h, "Packer");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.BATCH_CARRIER.get()));
        WorkshopPresence.enter(player, pos, WorkshopKind.RACK);
        ticket(player, pos);
        h.assertTrue(libraryOpens(player, pos) && inLibrarySession(player, pos), "the library does not present the Rack's view");
        WorkshopHand hand = new WorkshopHand(player, pos);

        WorkshopResult pack = hand.act(WorkshopParts.R_POSITION, WorkshopAction.PACK, 0);
        h.assertTrue(pack.accepted(), "packing was refused: " + key(pack));
        h.assertTrue(CarrierContents.count(player.getMainHandItem()) == 3 && bottles(rack) == 0,
                "packing moved " + CarrierContents.count(player.getMainHandItem()) + " bottles, left " + bottles(rack) + " in the Rack");

        WorkshopResult unpack = hand.act(WorkshopParts.R_POSITION + 4, WorkshopAction.UNPACK, 0);
        h.assertTrue(unpack.accepted(), "unpacking was refused: " + key(unpack));
        h.assertTrue(PotionUtils.getPotion(rack.inventory().getStackInSlot(4)) == Potions.SWIFTNESS && bottles(rack) == 1
                && CarrierContents.count(player.getMainHandItem()) == 2, "unpacking did not move exactly one bottle to the targeted position");

        h.assertTrue(CarrierContents.setSelected(player.getMainHandItem(), 1), "the carrier's selection could not be set");
        WorkshopResult occupied = hand.act(WorkshopParts.R_POSITION + 4, WorkshopAction.UNPACK, 0);
        h.assertTrue(!occupied.accepted() && "workshop.immersive_brewing.rack.position_refuses".equals(key(occupied)),
                "a full position was not refused: " + key(occupied));
        h.assertTrue(bottles(rack) == 1 && CarrierContents.count(player.getMainHandItem()) == 2, "a refused unpack moved bottles");
        h.assertTrue(inLibrarySession(player, pos), "the library session ended during the work");

        WorkshopPresence.leave(player, "");
        h.assertFalse(inLibrarySession(player, pos), "closing the view kept the library session");
        h.assertTrue(bottles(rack) == 1 && CarrierContents.count(player.getMainHandItem()) == 2, "closing the view moved bottles");
        h.succeed();
    }

    private static int bottles(ApothecaryRackBlockEntity rack) {
        int n = 0;
        for (int i = 0; i < ApothecaryRackBlockEntity.SLOTS; i++) n += rack.inventory().getStackInSlot(i).getCount();
        return n;
    }

    /**
     * A logout, posted as the server posts it, ends the view, its library session and an unused ticket, and the same player
     * reconnecting starts clean (handoff 5.2 interruptions). Fake players: there is no channel to close.
     */
    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void aLogoutEndsTheViewSessionAndTicketAndAReconnectStartsClean(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        BlockPos kettlePos = kettle.getBlockPos();
        FakePlayer leaver = TestSupport.player(h, "Leaver3");
        TestSupport.openView(leaver, kettle);
        ticket(leaver, kettlePos);
        h.assertTrue(libraryOpens(leaver, kettlePos) && inLibrarySession(leaver, kettlePos), "the session opened");
        BlockPos mortarPos = TestSupport.mortar(h, STATION.east()).getBlockPos();
        FakePlayer waiting = TestSupport.player(h, "Waiting");
        TestSupport.openView(waiting, (StationBlockEntity) h.getLevel().getBlockEntity(mortarPos));
        ticket(waiting, mortarPos);
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(leaver));
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(waiting));
        h.assertFalse(WorkshopPresence.at(leaver, kettlePos) || WorkshopPresence.at(waiting, mortarPos), "a view outlived its player's logout");
        h.assertFalse(inLibrarySession(leaver, kettlePos), "the library session outlived the logout");
        h.assertFalse(BrewingStations.hasTicket(leaver.getUUID()) || BrewingStations.hasTicket(waiting.getUUID()), "a ticket outlived the logout");
        // The same player reconnecting: a new player object with the same profile, as the server creates on login.
        FakePlayer back = new FakePlayer(h.getLevel(), leaver.getGameProfile());
        back.setPos(leaver.getX(), leaver.getY(), leaver.getZ());
        h.assertFalse(libraryOpens(back, kettlePos), "a reconnected player opened the library without a view and ticket");
        TestSupport.openView(back, kettle);
        h.assertTrue(WorkshopPresence.at(back, kettlePos), "the reconnected player's view did not open");
        ticket(back, kettlePos);
        h.assertTrue(libraryOpens(back, kettlePos) && inLibrarySession(back, kettlePos), "the reconnected player's session was refused");
        WorkshopPresence.leave(back, "");
        h.assertFalse(inLibrarySession(back, kettlePos), "leaving kept the reconnected player's session");
        h.succeed();
    }

    private DiegesisAdmissionGameTests() {}
}
