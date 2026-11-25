package com.otectus.immersivebrewing.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.integration.diegesis.BrewingStations;
import com.otectus.immersivebrewing.integration.diegesis.HostPreference;
import com.otectus.immersivebrewing.interaction.EffectActor;
import com.otectus.immersivebrewing.interaction.WorkshopPresence;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.registry.ModBlocks;
import com.otectus.immersivebrewing.workshop.StationSceneOptions;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.scene.SceneDefinition;
import com.pockyl.diegesis.api.state.SlotRef;
import com.pockyl.diegesis.api.state.StationState;
import com.pockyl.diegesis.api.state.TankContents;
import com.pockyl.diegesis.api.station.Authority;
import com.pockyl.diegesis.api.station.StationContext;
import com.pockyl.diegesis.api.station.StationLogic;
import com.pockyl.diegesis.api.station.StationType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import static com.otectus.immersivebrewing.test.TestSupport.STATION;

/**
 * The 1.3.0 presentation-library boundary on the server (ADR-6, ADR-7): the four stations are Diegesis stations that the
 * library can never open on its own, that admit a session only through a single-use ticket issued for a validated working
 * view, that refuse every library-side mutation and never tick a process; the authored scenes parse with Brewing's
 * presentation invariants; the protocol is 7 and accepted effects can name their actor.
 */
@GameTestHolder(ImmersiveBrewing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LibraryIntegrationGameTests {

    @GameTest(template = "empty")
    public static void diegesisStationsAreRegisteredSharedAndEmpty(GameTestHelper h) {
        BlockState[] states = {ModBlocks.BREWERS_KETTLE.get().defaultBlockState(), ModBlocks.APOTHECARY_MORTAR.get().defaultBlockState(),
                ModBlocks.ALEMBIC.get().defaultBlockState(), ModBlocks.APOTHECARY_RACK.get().defaultBlockState()};
        WorkshopKind[] kinds = {WorkshopKind.KETTLE, WorkshopKind.MORTAR, WorkshopKind.ALEMBIC, WorkshopKind.RACK};
        for (int i = 0; i < states.length; i++) {
            StationType type = Diegesis.stationFor(states[i]).orElse(null);
            h.assertTrue(type != null, "no Diegesis station for " + states[i]);
            h.assertTrue(BrewingStations.kindOf(type.id()) == kinds[i], "station id " + type.id() + " is not " + kinds[i]);
            h.assertTrue(type.shared(), type.id() + " must be shared (part leases, not an exclusive operator)");
            h.assertTrue(type.authority() == Authority.SERVER, type.id() + " must be a server station");
            h.assertTrue(type.schema().slotGroups().isEmpty() && type.schema().tanks().isEmpty() && type.schema().controls().isEmpty()
                    && type.schema().outputs().isEmpty(), type.id() + " must declare no library slots, tanks, controls or outputs");
            h.assertTrue(type.seats().isEmpty(), type.id() + " must have no seats");
            h.assertTrue(type.orientation() == StationType.Orientation.BLOCK, type.id() + " turns with the block");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theLibraryAdmitsOnlyOneTicketedSession(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = TestSupport.player(h, "Viewer");
        BlockPos pos = kettle.getBlockPos();
        StationType type = Diegesis.stationFor(kettle.getBlockState()).orElseThrow();
        // No working view, no ticket: the library may not open the station, not even for an explicit open.
        h.assertFalse(type.openCondition().test(player, pos, kettle.getBlockState()), "opened without a working view");
        TestSupport.openView(player, kettle);
        h.assertTrue(WorkshopPresence.at(player, pos), "the working view did not open");
        // The default host is native: no ticket is issued (a fake player never gets one either).
        h.assertFalse(BrewingStations.hasTicket(player.getUUID()), "a ticket without the cinematic host");
        h.assertFalse(type.openCondition().test(player, pos, kettle.getBlockState()), "opened without a ticket");
        int epoch = WorkshopPresence.epoch(player.getUUID());
        BrewingStations.issue(player, pos, epoch);
        h.assertFalse(type.openCondition().test(player, pos.east(), kettle.getBlockState()), "a ticket admitted another position");
        BrewingStations.issue(player, pos, epoch);
        h.assertTrue(type.openCondition().test(player, pos, kettle.getBlockState()), "the ticketed session was refused");
        h.assertFalse(type.openCondition().test(player, pos, kettle.getBlockState()), "a ticket was used twice");
        // A ticket for an earlier view (another epoch) is stale.
        BrewingStations.issue(player, pos, epoch + 1);
        h.assertFalse(type.openCondition().test(player, pos, kettle.getBlockState()), "a stale view's ticket was accepted");
        // Ending the view withdraws an unused ticket.
        BrewingStations.issue(player, pos, epoch);
        WorkshopPresence.leave(player, "");
        h.assertFalse(BrewingStations.hasTicket(player.getUUID()), "the ticket outlived its view");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void ticketsExpire(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = TestSupport.player(h, "Late");
        TestSupport.openView(player, kettle);
        BrewingStations.issue(player, kettle.getBlockPos(), WorkshopPresence.epoch(player.getUUID()));
        StationType type = Diegesis.stationFor(kettle.getBlockState()).orElseThrow();
        h.runAfterDelay(BrewingStations.TICKET_TICKS + 5, () -> {
            h.assertFalse(type.openCondition().test(player, kettle.getBlockPos(), kettle.getBlockState()), "an expired ticket was accepted");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void hostPreferenceDefaultsToNative(GameTestHelper h) {
        UUID someone = UUID.randomUUID();
        h.assertTrue(HostPreference.of(someone) == HostPreference.Host.NATIVE, "an unknown client must get the native host");
        HostPreference.set(someone, HostPreference.Host.DIEGESIS);
        h.assertTrue(HostPreference.of(someone) == HostPreference.Host.DIEGESIS, "the preference was not kept");
        HostPreference.forget(someone);
        h.assertTrue(HostPreference.of(someone) == HostPreference.Host.NATIVE, "a logout must forget the preference");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theLibraryNeverMutatesWorkOrTicks(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        TestSupport.load(kettle, 3, 1);
        FakePlayer player = TestSupport.player(h, "Lib");
        StationType type = Diegesis.stationFor(kettle.getBlockState()).orElseThrow();
        StationContext context = context(type, kettle, List.of(player));
        StationLogic logic = type.logic().create(context);
        CompoundTag before = kettle.saveWithoutMetadata();
        h.assertFalse(logic.mayPlace(context, player, new SlotRef("any", 0), new ItemStack(net.minecraft.world.item.Items.SUGAR)), "library placement allowed");
        h.assertFalse(logic.mayTake(context, player, new SlotRef("any", 0)), "library take allowed");
        h.assertTrue(logic.takeOutput(context, player, "output").isEmpty(), "library output produced an item");
        h.assertFalse(logic.mayPour(context, player, "a", "b", TankContents.EMPTY), "library pour allowed");
        logic.onControlChanged(context, player, "burner", 1F);
        logic.onButton(context, player, "start");
        logic.onCustomAction(context, player, "brew", new CompoundTag());
        for (int i = 0; i < 40; i++) logic.tick(context);
        h.assertTrue(before.equals(kettle.saveWithoutMetadata()), "a library callback changed the station");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void authoredScenesParseWithBrewingsInvariants(GameTestHelper h) {
        StationSceneOptions.Shot shot = new StationSceneOptions.Shot(new double[] {8, 26, -6}, new double[] {8, 7, 6.5}, 44);
        for (String station : List.of("brewers_kettle", "apothecary_mortar", "alembic", "apothecary_rack")) {
            JsonObject json;
            try (Reader reader = new InputStreamReader(LibraryIntegrationGameTests.class.getResourceAsStream(
                    "/assets/immersive_brewing/diegesis/stations/" + station + ".json"), StandardCharsets.UTF_8)) {
                json = JsonParser.parseReader(reader).getAsJsonObject();
            } catch (Exception e) {
                throw new AssertionError("could not read the scene of " + station, e);
            }
            for (StationSceneOptions.Options options : List.of(new StationSceneOptions.Options(0.35, 0.35, null, null, 16.0 / 9.0),
                    new StationSceneOptions.Options(0, 0.2, shot, shot, 1.3), new StationSceneOptions.Options(99, 99, shot, null, 0))) {
                var result = SceneDefinition.CODEC.parse(JsonOps.INSTANCE, StationSceneOptions.apply(json.deepCopy(), options));
                h.assertTrue(result.error().isEmpty(), station + ": " + result.error().map(e -> e.message()).orElse(""));
                SceneDefinition scene = result.result().orElseThrow();
                h.assertFalse(scene.ui().hideHud(), station + " hides the HUD");
                h.assertTrue(scene.ui().hidePlayer(), station + " draws the player's own body in the close-up");
                h.assertFalse(scene.clearView().blocks(), station + " makes walls see-through");
                h.assertFalse(scene.camera().neighbors().enabled(), station + " lets the library go over to neighbours");
                h.assertFalse(scene.putAway(), station + " puts things away");
                h.assertTrue(scene.hud().keepVignette(), station + " hides the screen overlays that warn the player");
                h.assertTrue(scene.feedback().reactions().isEmpty() && scene.feedback().sounds().isEmpty(), station + " declares feedback of its own");
                h.assertTrue(scene.nodes().isEmpty(), station + " declares nodes (Brewing renders its own apparatus)");
                h.assertTrue(scene.camera().glances().stream().anyMatch(g -> g.id().equals(StationSceneOptions.INSPECT)), station + " has no inspect glance");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void protocolSevenAndEffectActors(GameTestHelper h) {
        h.assertTrue("7".equals(ModNetwork.VERSION), "the 1.3.0 wire changes need protocol 7");
        UUID actor = UUID.randomUUID();
        h.assertTrue(EffectActor.current().equals(EffectActor.NONE), "an actor leaked outside an action");
        UUID seen = EffectActor.as(actor, EffectActor::current);
        h.assertTrue(actor.equals(seen), "the actor was not current during the action");
        h.assertTrue(EffectActor.current().equals(EffectActor.NONE), "the actor outlived the action");
        UUID nested = EffectActor.as(actor, () -> EffectActor.as(null, EffectActor::current));
        h.assertTrue(EffectActor.NONE.equals(nested), "a nested tick-driven effect must not borrow an actor");
        h.succeed();
    }

    /** A minimal library context for one station (only what the logic reads). */
    private static StationContext context(StationType type, BrewersKettleBlockEntity be, List<Player> users) {
        StationState state = new StationState(type.schema());
        return new StationContext() {
            @Override
            public StationType type() {
                return type;
            }

            @Override
            public Level level() {
                return be.getLevel();
            }

            @Override
            public BlockPos pos() {
                return be.getBlockPos();
            }

            @Override
            public BlockState blockState() {
                return be.getBlockState();
            }

            @Override
            public Direction facing() {
                return Direction.NORTH;
            }

            @Override
            public StationState state() {
                return state;
            }

            @Override
            public Collection<? extends Player> users() {
                return users;
            }

            @Override
            public void effect(ResourceLocation effect, String node, CompoundTag data) {}
        };
    }

    private LibraryIntegrationGameTests() {}
}
