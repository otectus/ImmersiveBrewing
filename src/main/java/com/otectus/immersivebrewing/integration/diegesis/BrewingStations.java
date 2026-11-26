package com.otectus.immersivebrewing.integration.diegesis;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.interaction.WorkshopIntents;
import com.otectus.immersivebrewing.interaction.WorkshopPresence;
import com.otectus.immersivebrewing.registry.ModBlocks;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.state.StationSchema;
import com.pockyl.diegesis.api.station.StationType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The four Brewing stations as Diegesis stations (ADR-6): {@code immersive_brewing:brewers_kettle}, {@code apothecary_mortar},
 * {@code alembic} and {@code apothecary_rack}. Diegesis hosts the close-up working view (the station session, its scene, the
 * camera flight and framing, neighbour glides, the HUD handling); Brewing keeps everything that changes an item or a batch.
 *
 * <ul>
 * <li><b>Server stations with an empty schema.</b> No library slots, tanks, controls, outputs, seats or custom actions: every
 * item moves through Brewing's {@code WorkshopIntentC2S} path and its acknowledgements, validated against Brewing's part
 * leases. {@link BrewingStationLogic} refuses every library mutation.</li>
 * <li><b>Shared, never {@code exclusive()}.</b> Brewing cooperates per part (60-tick renewable leases), not per station.</li>
 * <li><b>Scoped admission.</b> Diegesis begins a session from the client (the block-use event it listens to last), and the server
 * confirms it through the {@link #admits open condition}. That condition is false everywhere except for one single-use
 * {@linkplain #issue ticket}, which {@link DiegesisHost} issues only after Brewing's own ordinary, validated block use (or a
 * validated neighbour switch) opened the player's working view ({@code WorkshopPresence.enter}): one player, one station, the
 * view's epoch, a few seconds. The library's open consumes it, so it can not be replayed, can not admit another player or
 * position and never outlives the view it was issued for; admission also asks use permission again and ends the view when it
 * was withdrawn meanwhile. On the client the condition is true only for the station the
 * client host is starting a session for, which it does only after the server opened the working view; an ordinary block use
 * therefore always reaches Brewing first.</li>
 * <li><b>Reach.</b> Generous ({@value #REACH} blocks): Brewing's own presence enforces the configured station distance and
 * closes the session through {@link DiegesisHost}; the library must never refuse or end a view Brewing allows.</li>
 * </ul>
 * Only public {@code com.pockyl.diegesis.api} types are used. Block entities and saved data never refer to the library.
 *
 * <p>Diegesis is optional: this class (with {@link BrewingStationLogic}) is the only common code that names library types, and it
 * is reached only once {@link DiegesisPresence#loaded()} said the library is installed: from the mod constructor, through
 * {@link DiegesisHost}, and on the client from the Diegesis host ({@code client/workshop/host}).</p>
 */
public final class BrewingStations {
    public static final double REACH = 17.5;

    /** How long a ticket stays valid after the working view opened, in server ticks. */
    public static final int TICKET_TICKS = 100;

    /** A single-use permission for one library session: the view's epoch and the server tick it expires at. */
    private record Ticket(BlockPos pos, int epoch, long expires) {}

    /** Decides on the client whether the local player's use of a station starts its session (set by the client host). */
    @FunctionalInterface
    public interface ClientGate {
        boolean opens(Player player, BlockPos pos);
    }

    private static final Map<WorkshopKind, StationType> TYPES = new EnumMap<>(WorkshopKind.class);
    private static final Map<UUID, Ticket> TICKETS = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile ClientGate clientGate = (player, pos) -> false;

    /** Registers the four stations with Diegesis; from the mod constructor, the same on both sides. */
    public static void register() {
        if (!TYPES.isEmpty()) return;
        TYPES.put(WorkshopKind.KETTLE, station(WorkshopKind.KETTLE, "brewers_kettle", ModBlocks.BREWERS_KETTLE));
        TYPES.put(WorkshopKind.MORTAR, station(WorkshopKind.MORTAR, "apothecary_mortar", ModBlocks.APOTHECARY_MORTAR));
        TYPES.put(WorkshopKind.ALEMBIC, station(WorkshopKind.ALEMBIC, "alembic", ModBlocks.ALEMBIC));
        TYPES.put(WorkshopKind.RACK, station(WorkshopKind.RACK, "apothecary_rack", ModBlocks.APOTHECARY_RACK));
    }

    private static StationType station(WorkshopKind kind, String path, Supplier<? extends Block> block) {
        return Diegesis.station(ImmersiveBrewing.id(path))
                .block(block)
                .schema(StationSchema.EMPTY)
                // The stations are authored facing north and turned by their FACING property, as Brewing's own geometry is.
                .orientation(StationType.Orientation.BLOCK)
                .reach(REACH)
                .openWhen(BrewingStations::admits)
                .logic(context -> new BrewingStationLogic(kind))
                .register();
    }

    /** Set once by the client host during client setup. */
    public static void setClientGate(ClientGate gate) {
        clientGate = gate == null ? (player, pos) -> false : gate;
    }

    /**
     * The open condition. Server: true once, for the holder of a valid ticket at its station while their working view is
     * still open there and they may still use the block (the ticket is consumed by the first request, whatever its outcome).
     * Client: whatever the client host decides for its own pending session.
     *
     * <p>The library session stands in for a right-click the client never sent, so use permission is asked again here, exactly
     * as for a neighbour switch ({@link WorkshopIntents#mayUse}): spawn protection, the world border and Forge's block-use hook,
     * cancelled or {@code DENY}. A refusal ends the working view at once, so a protection that changed after the view opened
     * leaves nothing to work through, neither in this host nor in the native one it would otherwise fall back to. The library asks
     * a similar question of its own after this condition (cancellation only), and refuses just its session.</p>
     */
    static boolean admits(Player player, BlockPos pos, BlockState state) {
        if (player.isSpectator()) return false;
        if (player.level().isClientSide()) return clientGate.opens(player, pos);
        if (!(player instanceof ServerPlayer sp)) return false;
        Ticket ticket = TICKETS.remove(sp.getUUID());
        if (ticket == null || !ticket.pos().equals(pos) || sp.server.getTickCount() > ticket.expires()) return false;
        var presence = WorkshopPresence.of(sp.getUUID());
        if (presence == null || !presence.pos().equals(pos) || presence.epoch() != ticket.epoch()
                || presence.dimension() != sp.level().dimension()) {
            return false;
        }
        Direction face = state.hasProperty(HorizontalDirectionalBlock.FACING) ? state.getValue(HorizontalDirectionalBlock.FACING) : Direction.UP;
        if (!WorkshopIntents.mayUse(sp, pos, face)) {
            WorkshopPresence.leave(sp, "workshop.immersive_brewing.refuse.protected");
            return false;
        }
        return true;
    }

    /** Lets this player's client start one library session for the working view just opened (server thread; also the tests' seam). */
    public static void issue(ServerPlayer player, BlockPos pos, int epoch) {
        TICKETS.put(player.getUUID(), new Ticket(pos.immutable(), epoch, player.server.getTickCount() + (long) TICKET_TICKS));
    }

    /** Withdraws this player's unused ticket (the view closed first). */
    static void withdraw(UUID player) {
        TICKETS.remove(player);
    }

    /** Whether this player holds an unused ticket (tests). */
    public static boolean hasTicket(UUID player) {
        return TICKETS.containsKey(player);
    }

    /** Forgets every ticket (server stop). */
    public static void clearTickets() {
        TICKETS.clear();
    }

    /** Whether this player is a user of the library session at {@code pos} (server). */
    static boolean inSession(ServerPlayer player, BlockPos pos) {
        return Diegesis.activeStation(player.serverLevel(), pos).map(station -> station.users().contains(player)).orElse(false);
    }

    /** Ends this player's library session, wherever it is (server). */
    static void close(ServerPlayer player) {
        Diegesis.close(player);
    }

    /** The Diegesis station type of a kind of station; null before {@link #register}. */
    @Nullable
    public static StationType type(WorkshopKind kind) {
        return TYPES.get(kind);
    }

    /** Whether this kind of station is registered with the library (naming no library type, for {@link DiegesisHost}). */
    static boolean registered(WorkshopKind kind) {
        return TYPES.containsKey(kind);
    }

    /** Which Brewing station a Diegesis station id is, or null for another mod's station. */
    @Nullable
    public static WorkshopKind kindOf(ResourceLocation stationId) {
        for (Map.Entry<WorkshopKind, StationType> entry : TYPES.entrySet()) {
            if (entry.getValue().id().equals(stationId)) return entry.getKey();
        }
        return null;
    }

    /** The station ids, in kind order (scene loading, tests). */
    public static Map<WorkshopKind, StationType> types() {
        return Map.copyOf(TYPES);
    }

    private BrewingStations() {}
}
