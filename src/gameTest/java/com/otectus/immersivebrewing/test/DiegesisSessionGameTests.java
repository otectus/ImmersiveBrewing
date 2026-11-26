package com.otectus.immersivebrewing.test;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.integration.diegesis.BrewingStations;
import com.otectus.immersivebrewing.integration.diegesis.HostPreference;
import com.otectus.immersivebrewing.interaction.WorkshopPresence;
import com.otectus.immersivebrewing.testing.WorkshopHand;
import com.otectus.immersivebrewing.workshop.WorkshopAction;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.state.SlotRef;
import com.pockyl.diegesis.api.state.TankContents;
import com.pockyl.diegesis.api.station.StationContext;
import com.pockyl.diegesis.api.station.StationListener;
import com.pockyl.diegesis.api.station.StationLogic;
import com.pockyl.diegesis.api.station.StationType;
import com.pockyl.diegesis.impl.Listeners;
import com.pockyl.diegesis.impl.action.StationAction;
import com.pockyl.diegesis.impl.network.Packets;
import com.pockyl.diegesis.impl.server.StationManager;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * What an open Diegesis session can and can not do to a Brewing station (ADR-6), on whichever Diegesis this run loaded: how its
 * end carries over to the working view, what a client can ask through the library, and what another mod that watches the station
 * ({@code Diegesis.addListener}) hears.
 *
 * <p>As in {@link DiegesisAdmissionGameTests}, fake players have no network channel: sessions open through the library's own test
 * seam, and a client's message is handed to the library where its channel would deliver it ({@code StationManager.handle}).
 * Library internals ({@code com.pockyl.diegesis.impl}) are used by test code only.</p>
 *
 * <p>Registered only when Diegesis is loaded ({@link DiegesisGameTests}).</p>
 */
@PrefixGameTestTemplate(false)
public final class DiegesisSessionGameTests {
    private static final String FAILING = "FailedWatch";

    /** Another mod's watcher: hears everything, allows everything it is asked, and fails for one player. */
    private static final class Watcher implements StationListener {
        private final Map<UUID, List<String>> heard = new ConcurrentHashMap<>();

        List<String> of(Player player) {
            return heard.getOrDefault(player.getUUID(), List.of());
        }

        private void hear(Player player, String what) {
            heard.computeIfAbsent(player.getUUID(), id -> new CopyOnWriteArrayList<>()).add(what);
        }

        @Override
        public void onOpen(StationContext station, Player player) {
            hear(player, "open");
            if (player.getGameProfile().getName().equals(FAILING)) throw new IllegalStateException("a watcher that fails (expected in this test)");
        }

        @Override
        public void onClose(StationContext station, Player player) {
            hear(player, "close");
        }

        @Override
        public boolean mayPlace(StationContext station, Player player, SlotRef slot, ItemStack stack) {
            hear(player, "mayPlace");
            return true;
        }

        @Override
        public boolean mayTake(StationContext station, Player player, SlotRef slot) {
            hear(player, "mayTake");
            return true;
        }

        @Override
        public boolean mayPour(StationContext station, Player player, String from, String to, TankContents liquid) {
            hear(player, "mayPour");
            return true;
        }

        @Override
        public void onControlChanged(StationContext station, Player player, String control, float value) {
            hear(player, "control " + control);
        }

        @Override
        public void onButton(StationContext station, Player player, String control) {
            hear(player, "button " + control);
        }

        @Override
        public void onCustomAction(StationContext station, Player player, String action, CompoundTag data) {
            hear(player, "custom " + action);
        }
    }

    private static final Watcher WATCHER = new Watcher();

    static {
        for (StationType type : BrewingStations.types().values()) Diegesis.addListener(type.id(), WATCHER);
    }

    private static boolean inLibrarySession(ServerPlayer player, BlockPos pos) {
        return Diegesis.activeStation(player.serverLevel(), pos).map(StationContext::users).map(u -> u.contains(player)).orElse(false);
    }

    /** A kettle's working view presented by the library, for a player whose client asked for that. */
    private static FakePlayer presented(GameTestHelper h, BrewersKettleBlockEntity kettle, String name) {
        FakePlayer player = TestSupport.player(h, name);
        BlockPos pos = kettle.getBlockPos();
        HostPreference.set(player.getUUID(), HostPreference.Host.DIEGESIS);
        TestSupport.openView(player, kettle);
        BrewingStations.issue(player, pos, WorkshopPresence.epoch(player.getUUID()));
        h.assertTrue(StationManager.get(player.server).openWithoutChannelCheck(player, pos) && inLibrarySession(player, pos), "the session did not open");
        h.assertTrue(WorkshopPresence.at(player, pos), "opening the session ended the working view");
        return player;
    }

    private static void clientSays(FakePlayer player, Packets.ClientPacket packet) {
        StationManager.get(player.server).handle(player, packet);
    }

    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void theLibraryEndingASessionEndsTheViewItPresents(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = presented(h, kettle, "Escaper");
        clientSays(player, new Packets.Close());
        h.assertFalse(inLibrarySession(player, kettle.getBlockPos()), "the session is still open");
        h.assertFalse(WorkshopPresence.at(player, kettle.getBlockPos()), "the view outlived the session that presented it");
        HostPreference.forget(player.getUUID());
        h.succeed();
    }

    /**
     * A client whose library failed in the middle of a view hands it to its native host (it says so with its host preference)
     * before its library session ends: the view, what is held and the batch go on under Brewing's own checks.
     */
    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void aViewHandedToTheNativeHostOutlivesItsSession(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        TestSupport.load(kettle, 3, 1, new ItemStack(Items.NETHER_WART), new ItemStack(Items.SUGAR));
        FakePlayer player = presented(h, kettle, "HandedOver");
        BlockPos pos = kettle.getBlockPos();
        TestSupport.openKettle(player, kettle);
        kettle.startBrew(player, TestSupport.plan(h, kettle, KettleGameTests.SWIFTNESS).key(), 1F, 1F);
        h.assertTrue(WorkshopPresence.at(player, pos), "starting the batch kept the view");
        WorkshopHand hand = TestSupport.hand(player, kettle);
        h.assertTrue(hand.act(WorkshopParts.K_RACK, WorkshopAction.GRAB, 0).accepted(), "a bottle is lifted");
        int epoch = WorkshopPresence.epoch(player.getUUID());

        HostPreference.set(player.getUUID(), HostPreference.Host.NATIVE);
        clientSays(player, new Packets.Close());
        h.assertFalse(inLibrarySession(player, pos), "the failed session is still open");
        h.assertTrue(WorkshopPresence.at(player, pos) && WorkshopPresence.epoch(player.getUUID()) == epoch, "the handed-over view ended or was entered again");
        h.assertFalse(kettle.buildWorkshopSnapshot().getList("held", 10).isEmpty(), "the lifted bottle was put down");
        h.assertFalse(BrewingStations.hasTicket(player.getUUID()), "a native view left a ticket behind");
        h.assertFalse(StationManager.get(player.server).openWithoutChannelCheck(player, pos), "the library opened again without a ticket");
        // The view is a full one: the next action is accepted in it, and leaving it ends it as any native view.
        h.assertTrue(hand.act(WorkshopParts.K_RACK, WorkshopAction.RELEASE, 0).accepted(), "the native view refused its next action");
        WorkshopPresence.leave(player, "");
        h.assertFalse(WorkshopPresence.at(player, pos), "the native view did not end");
        h.succeed();
    }

    /** Everything a client can send through the library at an open Brewing station, honest or not, changes nothing there. */
    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void nothingAClientSaysThroughTheLibraryChangesTheStation(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        TestSupport.load(kettle, 3, 1, new ItemStack(Items.NETHER_WART), new ItemStack(Items.SUGAR));
        FakePlayer player = presented(h, kettle, "Speaker");
        player.getInventory().setItem(9, new ItemStack(Items.GLOWSTONE_DUST, 5));
        BlockPos pos = kettle.getBlockPos();
        CompoundTag before = kettle.saveWithoutMetadata();
        CompoundTag snapshot = kettle.buildWorkshopSnapshot();
        SlotRef slot = new SlotRef("rack", 0);
        for (StationAction action : List.of(
                new StationAction.Click(new StationAction.Target.Station(slot), 0, StationAction.ClickKind.PICKUP),
                new StationAction.Click(new StationAction.Target.Station(slot), 0, StationAction.ClickKind.SPILL),
                new StationAction.Click(new StationAction.Target.Inventory(9), 0, StationAction.ClickKind.QUICK_MOVE),
                new StationAction.Click(new StationAction.Target.Output("output"), 0, StationAction.ClickKind.PICKUP),
                new StationAction.SetControl("burner", 1F), new StationAction.Press("start"), new StationAction.Pour("cauldron", "rack", 250),
                new StationAction.Custom("brew", new CompoundTag()),
                new StationAction.Effect(ImmersiveBrewing.id("bubbles"), "", new CompoundTag()))) {
            clientSays(player, new Packets.Action(pos, action));
            h.assertTrue(before.equals(kettle.saveWithoutMetadata()) && snapshot.equals(kettle.buildWorkshopSnapshot()), action + " changed the kettle");
        }
        h.assertTrue(player.getInventory().getItem(9).getCount() == 5 && player.inventoryMenu.getCarried().isEmpty(), "an item left the inventory for the station");
        h.assertTrue(inLibrarySession(player, pos) && WorkshopPresence.at(player, pos), "a refused message ended the session or the view");
        WorkshopPresence.leave(player, "");
        HostPreference.forget(player.getUUID());
        h.succeed();
    }

    /**
     * A mod that watches a Brewing station with {@code Diegesis.addListener} hears players come and go. It is asked nothing
     * (Brewing refuses first, and a listener can only refuse more), and what it allows opens nothing.
     */
    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void aWatchingModHearsSessionsAndIsNeverAsked(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = presented(h, kettle, "Watched");
        h.assertTrue(WATCHER.of(player).equals(List.of("open")), "an open session was heard as " + WATCHER.of(player));
        // The same composition the library makes for an open station: its logic, then the watchers.
        StationType type = Diegesis.stationFor(kettle.getBlockState()).orElseThrow();
        var context = new LibraryContexts.Context(type, kettle, List.of(player));
        StationLogic watched = Listeners.wrap(type.id(), type.logic().create(context));
        SlotRef slot = new SlotRef("rack", 0);
        h.assertFalse(watched.mayPlace(context, player, slot, new ItemStack(Items.SUGAR)), "a watcher let an item in");
        h.assertFalse(watched.mayTake(context, player, slot), "a watcher let an item out");
        h.assertFalse(watched.mayPour(context, player, "a", "b", TankContents.EMPTY), "a watcher let a liquid through");
        h.assertTrue(watched.takeOutput(context, player, "output").isEmpty(), "a watched station produced an item");
        h.assertTrue(WATCHER.of(player).equals(List.of("open")), "the watcher was asked: " + WATCHER.of(player));
        WorkshopPresence.leave(player, "");
        h.assertTrue(WATCHER.of(player).equals(List.of("open", "close")), "the end of the session was heard as " + WATCHER.of(player));
        HostPreference.forget(player.getUUID());
        h.succeed();
    }

    @GameTest(templateNamespace = ImmersiveBrewing.MOD_ID, template = "empty")
    public static void aWatchingModThatFailsDoesNoHarm(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = presented(h, kettle, FAILING);
        h.assertTrue(WATCHER.of(player).equals(List.of("open")), "the failing watcher was not called");
        h.assertTrue(TestSupport.hand(player, kettle).act(0, WorkshopAction.FOCUS, 0).accepted(), "the view no longer works");
        WorkshopPresence.leave(player, "");
        h.assertFalse(inLibrarySession(player, kettle.getBlockPos()), "the session outlived its view");
        HostPreference.forget(player.getUUID());
        h.succeed();
    }

    private DiegesisSessionGameTests() {}
}
