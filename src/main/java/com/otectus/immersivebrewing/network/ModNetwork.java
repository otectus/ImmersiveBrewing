package com.otectus.immersivebrewing.network;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.data.BrewingDataLoader;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.event.CommonEvents;
import com.otectus.immersivebrewing.network.packet.AlembicGroupC2S;
import com.otectus.immersivebrewing.network.packet.BatchActionC2S;
import com.otectus.immersivebrewing.network.packet.BatchPreviewS2C;
import com.otectus.immersivebrewing.network.packet.CarrierSettingsC2S;
import com.otectus.immersivebrewing.network.packet.CatalogQueryC2S;
import com.otectus.immersivebrewing.network.packet.CatalogSupportS2C;
import com.otectus.immersivebrewing.network.packet.DefinitionsSyncS2C;
import com.otectus.immersivebrewing.network.packet.EquipCarrierSelectedC2S;
import com.otectus.immersivebrewing.network.packet.GuideSyncS2C;
import com.otectus.immersivebrewing.network.packet.InputFramesC2S;
import com.otectus.immersivebrewing.network.packet.LeaveSessionC2S;
import com.otectus.immersivebrewing.network.packet.NotebookPrefsC2S;
import com.otectus.immersivebrewing.network.packet.OpenPracticeS2C;
import com.otectus.immersivebrewing.network.packet.PauseSessionC2S;
import com.otectus.immersivebrewing.network.packet.PlanListS2C;
import com.otectus.immersivebrewing.network.packet.RackLabelC2S;
import com.otectus.immersivebrewing.network.packet.RackPreviewS2C;
import com.otectus.immersivebrewing.network.packet.RackTransferC2S;
import com.otectus.immersivebrewing.network.packet.RequestDefinitionsC2S;
import com.otectus.immersivebrewing.network.packet.ResumePresentationC2S;
import com.otectus.immersivebrewing.network.packet.SelectPlanC2S;
import com.otectus.immersivebrewing.network.packet.SelectRecipeC2S;
import com.otectus.immersivebrewing.network.packet.SessionEndS2C;
import com.otectus.immersivebrewing.network.packet.SessionResultS2C;
import com.otectus.immersivebrewing.network.packet.SessionStartS2C;
import com.otectus.immersivebrewing.network.packet.SetLabelC2S;
import com.otectus.immersivebrewing.network.packet.StartBrewC2S;
import com.otectus.immersivebrewing.network.packet.StateSnapshotS2C;
import com.otectus.immersivebrewing.network.packet.StationActionC2S;
import com.otectus.immersivebrewing.network.packet.StationEffectEvent;
import com.otectus.immersivebrewing.network.packet.StationNoticeS2C;
import com.otectus.immersivebrewing.network.packet.StationVisualS2C;
import com.otectus.immersivebrewing.network.packet.WorkshopAckS2C;
import com.otectus.immersivebrewing.network.packet.WorkshopFocusS2C;
import com.otectus.immersivebrewing.network.packet.WorkshopIntentC2S;
import com.otectus.immersivebrewing.network.packet.WorkshopSnapshotS2C;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Small, purpose-specific packets (spec 21, 1.5.0 Protocol 10). Clients send intent: a plan key, a station button,
 * input frames, a pause, a label. The server sends validated plans, negotiated parameters, snapshots, results and
 * reasons. No client packet carries an item, a score, an outcome or an effect list. The protocol is required on both
 * sides with strict equality.
 */
public final class ModNetwork {
    /**
     * Protocol 10 (1.5.0): paired epoch sync with effective server policy, bounded display counts, correlated previews,
     * rack transfer preview/commit, and dimension/incarnation-stamped visuals and snapshots. Protocol 9 and older are
     * refused at login.
     */
    public static final String VERSION = "10";
    public static final int SYNC_RETRY_COOLDOWN_TICKS = 200;

    /** Test hook: receives every server-to-client message sent to a fake player (automated tests only). */
    public static volatile BiConsumer<ServerPlayer, Object> fakePlayerSink;

    private static final Map<UUID, Long> RETRY_COOLDOWNS = new ConcurrentHashMap<>();

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(VERSION);
        registrar.playToServer(WorkshopIntentC2S.TYPE, WorkshopIntentC2S.STREAM_CODEC, WorkshopIntentC2S::handle);
        registrar.playToClient(WorkshopFocusS2C.TYPE, WorkshopFocusS2C.STREAM_CODEC, WorkshopFocusS2C::handle);
        registrar.playToClient(WorkshopSnapshotS2C.TYPE, WorkshopSnapshotS2C.STREAM_CODEC, WorkshopSnapshotS2C::handle);
        registrar.playToServer(ResumePresentationC2S.TYPE, ResumePresentationC2S.STREAM_CODEC, ResumePresentationC2S::handle);
        registrar.playToClient(StationVisualS2C.TYPE, StationVisualS2C.STREAM_CODEC, StationVisualS2C::handle);
        registrar.playToClient(StationEffectEvent.TYPE, StationEffectEvent.STREAM_CODEC, StationEffectEvent::handle);
        registrar.playToServer(SelectPlanC2S.TYPE, SelectPlanC2S.STREAM_CODEC, SelectPlanC2S::handle);
        registrar.playToServer(AlembicGroupC2S.TYPE, AlembicGroupC2S.STREAM_CODEC, AlembicGroupC2S::handle);
        registrar.playToServer(SelectRecipeC2S.TYPE, SelectRecipeC2S.STREAM_CODEC, SelectRecipeC2S::handle);
        registrar.playToServer(CatalogQueryC2S.TYPE, CatalogQueryC2S.STREAM_CODEC, CatalogQueryC2S::handle);
        registrar.playToClient(CatalogSupportS2C.TYPE, CatalogSupportS2C.STREAM_CODEC, CatalogSupportS2C::handle);
        registrar.playToServer(BatchActionC2S.TYPE, BatchActionC2S.STREAM_CODEC, BatchActionC2S::handle);
        registrar.playToClient(BatchPreviewS2C.TYPE, BatchPreviewS2C.STREAM_CODEC, BatchPreviewS2C::handle);
        registrar.playToServer(CarrierSettingsC2S.TYPE, CarrierSettingsC2S.STREAM_CODEC, CarrierSettingsC2S::handle);
        registrar.playToServer(EquipCarrierSelectedC2S.TYPE, EquipCarrierSelectedC2S.STREAM_CODEC, EquipCarrierSelectedC2S::handle);
        registrar.playToServer(RackLabelC2S.TYPE, RackLabelC2S.STREAM_CODEC, RackLabelC2S::handle);
        registrar.playToServer(InputFramesC2S.TYPE, InputFramesC2S.STREAM_CODEC, InputFramesC2S::handle);
        registrar.playToServer(LeaveSessionC2S.TYPE, LeaveSessionC2S.STREAM_CODEC, LeaveSessionC2S::handle);
        registrar.playToServer(StationActionC2S.TYPE, StationActionC2S.STREAM_CODEC, StationActionC2S::handle);
        registrar.playToServer(StartBrewC2S.TYPE, StartBrewC2S.STREAM_CODEC, StartBrewC2S::handle);
        registrar.playToServer(SetLabelC2S.TYPE, SetLabelC2S.STREAM_CODEC, SetLabelC2S::handle);
        registrar.playToServer(NotebookPrefsC2S.TYPE, NotebookPrefsC2S.STREAM_CODEC, NotebookPrefsC2S::handle);
        registrar.playToServer(PauseSessionC2S.TYPE, PauseSessionC2S.STREAM_CODEC, PauseSessionC2S::handle);
        registrar.playToClient(PlanListS2C.TYPE, PlanListS2C.STREAM_CODEC, PlanListS2C::handle);
        registrar.playToClient(SessionStartS2C.TYPE, SessionStartS2C.STREAM_CODEC, SessionStartS2C::handle);
        registrar.playToClient(StateSnapshotS2C.TYPE, StateSnapshotS2C.STREAM_CODEC, StateSnapshotS2C::handle);
        registrar.playToClient(SessionEndS2C.TYPE, SessionEndS2C.STREAM_CODEC, SessionEndS2C::handle);
        registrar.playToClient(SessionResultS2C.TYPE, SessionResultS2C.STREAM_CODEC, SessionResultS2C::handle);
        registrar.playToClient(StationNoticeS2C.TYPE, StationNoticeS2C.STREAM_CODEC, StationNoticeS2C::handle);
        registrar.playToClient(DefinitionsSyncS2C.TYPE, DefinitionsSyncS2C.STREAM_CODEC, DefinitionsSyncS2C::handle);
        registrar.playToClient(GuideSyncS2C.TYPE, GuideSyncS2C.STREAM_CODEC, GuideSyncS2C::handle);
        registrar.playToClient(OpenPracticeS2C.TYPE, OpenPracticeS2C.STREAM_CODEC, OpenPracticeS2C::handle);
        registrar.playToClient(WorkshopAckS2C.TYPE, WorkshopAckS2C.STREAM_CODEC, WorkshopAckS2C::handle);
        // 1.5.0 Protocol 10 additions
        registrar.playToServer(RequestDefinitionsC2S.TYPE, RequestDefinitionsC2S.STREAM_CODEC, RequestDefinitionsC2S::handle);
        registrar.playToServer(RackTransferC2S.TYPE, RackTransferC2S.STREAM_CODEC, RackTransferC2S::handle);
        registrar.playToClient(RackPreviewS2C.TYPE, RackPreviewS2C.STREAM_CODEC, RackPreviewS2C::handle);
    }

    public static void sendTo(ServerPlayer player, CustomPacketPayload message) {
        if (player instanceof FakePlayer) {
            BiConsumer<ServerPlayer, Object> sink = fakePlayerSink;
            if (sink != null) sink.accept(player, message);
            return;
        }
        if (player == null || player.connection == null) return;
        PacketDistributor.sendToPlayer(player, message);
    }

    public static void tracking(StationBlockEntity station, CustomPacketPayload message) {
        if (station.getLevel() instanceof ServerLevel level) {
            trackingAt(level, station.getBlockPos(), message);
        }
    }

    /** Sends to every player tracking the chunk of {@code pos} (stations that are not {@code StationBlockEntity}s: the rack). */
    public static void trackingAt(ServerLevel level, BlockPos pos, CustomPacketPayload message) {
        PacketDistributor.sendToPlayersTrackingChunk(level, new ChunkPos(pos), message);
    }

    public static void sendToServer(CustomPacketPayload message) {
        PacketDistributor.sendToServer(message);
    }

    public static void notice(ServerPlayer player, Component text, boolean failure) {
        sendTo(player, new StationNoticeS2C(text, failure));
    }

    /** Pre-encoded, preflight-verified paired definitions + policy + catalog support packets for one server epoch. */
    public static SyncCodec.SyncBundle encodeSyncBundle(
            long syncEpoch,
            EffectivePolicy policy,
            BrewingDefinitions defs,
            int indexGeneration,
            List<PlanIndex.Entry> report,
            boolean arrowConflict) {
        return SyncCodec.encode(syncEpoch, policy, defs, indexGeneration, report, arrowConflict);
    }

    /** Sends the active preflighted sync bundle to one player. */
    public static void sendSyncBundle(ServerPlayer player, SyncCodec.SyncBundle bundle) {
        for (DefinitionsSyncS2C chunk : bundle.defChunks()) {
            sendTo(player, chunk);
        }
        for (CatalogSupportS2C page : bundle.catalogPages()) {
            sendTo(player, page);
        }
    }

    /** Sends the committed dataset + policy + catalog pair to one player. */
    public static void syncDefinitions(ServerPlayer player, BrewingDefinitions defs) {
        MinecraftServer server = player.server;
        SyncCodec.SyncBundle bundle = server != null ? BrewingDataLoader.ensureSyncBundle(server) : null;
        if (bundle != null && bundle.definitionGeneration() == defs.generation()) {
            sendSyncBundle(player, bundle);
            return;
        }
        if (server == null) return;
        try {
            PlanIndex index = PlanIndex.get(server.getRecipeManager());
            long epoch = Math.max(1L, EffectivePolicy.serverEpoch());
            SyncCodec.SyncBundle adHoc = SyncCodec.encode(
                    epoch,
                    EffectivePolicy.server(),
                    defs,
                    index.generation(),
                    index.report(),
                    !CommonEvents.tippedArrowOverrideActive());
            sendSyncBundle(player, adHoc);
        } catch (RuntimeException e) {
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: could not encode sync bundle ({}); clients keep their previous copy", e.getMessage());
        }
    }

    /** Broadcasts the active committed bundle to every connected player on the server. */
    public static void syncAllPlayers(MinecraftServer server, @Nullable SyncCodec.SyncBundle bundle) {
        if (server == null) return;
        SyncCodec.SyncBundle toSend = bundle != null ? bundle : BrewingDataLoader.ensureSyncBundle(server);
        if (toSend == null) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendSyncBundle(player, toSend);
        }
    }

    /** Rate-limited handler for {@link RequestDefinitionsC2S}: at most one resend per player per 200 server ticks. */
    public static void handleDefinitionsRequest(ServerPlayer player, long lastAcceptedEpoch) {
        MinecraftServer server = player.server;
        if (server == null) return;
        long now = server.getTickCount();
        Long last = RETRY_COOLDOWNS.get(player.getUUID());
        if (last != null && now - last < SYNC_RETRY_COOLDOWN_TICKS) {
            return;
        }
        RETRY_COOLDOWNS.put(player.getUUID(), now);
        SyncCodec.SyncBundle bundle = BrewingDataLoader.ensureSyncBundle(server);
        if (bundle != null) {
            sendSyncBundle(player, bundle);
        }
    }

    public static void forgetRetryThrottle(UUID playerId) {
        if (playerId != null) RETRY_COOLDOWNS.remove(playerId);
    }

    public static void clearRetryThrottle() {
        RETRY_COOLDOWNS.clear();
    }

    private ModNetwork() {}
}
