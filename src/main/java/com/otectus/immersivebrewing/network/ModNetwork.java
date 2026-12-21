package com.otectus.immersivebrewing.network;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.data.BrewingDataLoader;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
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
import com.otectus.immersivebrewing.network.packet.SelectPlanC2S;
import com.otectus.immersivebrewing.network.packet.SelectRecipeC2S;
import com.otectus.immersivebrewing.network.packet.SessionEndS2C;
import com.otectus.immersivebrewing.network.packet.SessionResultS2C;
import com.otectus.immersivebrewing.network.packet.SessionStartS2C;
import com.otectus.immersivebrewing.network.packet.SetLabelC2S;
import com.otectus.immersivebrewing.network.packet.StartBrewC2S;
import com.otectus.immersivebrewing.network.packet.StateSnapshotS2C;
import com.otectus.immersivebrewing.network.packet.StationActionC2S;
import com.otectus.immersivebrewing.network.packet.StationNoticeS2C;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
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

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(ImmersiveBrewing.id("main"), () -> VERSION,
            VERSION::equals, VERSION::equals);

    /** Test hook: receives every server-to-client message sent to a fake player (automated tests only). */
    public static volatile BiConsumer<ServerPlayer, Object> fakePlayerSink;

    private static final Map<UUID, Long> RETRY_COOLDOWNS = new ConcurrentHashMap<>();

    public static void register() {
        int id = 0;
        // 0..32: existing discriminators preserved in exact order.
        CHANNEL.messageBuilder(com.otectus.immersivebrewing.network.packet.WorkshopIntentC2S.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(com.otectus.immersivebrewing.network.packet.WorkshopIntentC2S::encode)
                .decoder(com.otectus.immersivebrewing.network.packet.WorkshopIntentC2S::decode)
                .consumerMainThread(com.otectus.immersivebrewing.network.packet.WorkshopIntentC2S::handle).add();
        CHANNEL.messageBuilder(com.otectus.immersivebrewing.network.packet.WorkshopFocusS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.otectus.immersivebrewing.network.packet.WorkshopFocusS2C::encode)
                .decoder(com.otectus.immersivebrewing.network.packet.WorkshopFocusS2C::decode)
                .consumerMainThread(com.otectus.immersivebrewing.network.packet.WorkshopFocusS2C::handle).add();
        CHANNEL.messageBuilder(com.otectus.immersivebrewing.network.packet.WorkshopSnapshotS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.otectus.immersivebrewing.network.packet.WorkshopSnapshotS2C::encode)
                .decoder(com.otectus.immersivebrewing.network.packet.WorkshopSnapshotS2C::decode)
                .consumerMainThread(com.otectus.immersivebrewing.network.packet.WorkshopSnapshotS2C::handle).add();
        CHANNEL.messageBuilder(com.otectus.immersivebrewing.network.packet.ResumePresentationC2S.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(com.otectus.immersivebrewing.network.packet.ResumePresentationC2S::encode)
                .decoder(com.otectus.immersivebrewing.network.packet.ResumePresentationC2S::decode)
                .consumerMainThread(com.otectus.immersivebrewing.network.packet.ResumePresentationC2S::handle).add();
        CHANNEL.messageBuilder(com.otectus.immersivebrewing.network.packet.StationVisualS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.otectus.immersivebrewing.network.packet.StationVisualS2C::encode)
                .decoder(com.otectus.immersivebrewing.network.packet.StationVisualS2C::decode)
                .consumerMainThread(com.otectus.immersivebrewing.network.packet.StationVisualS2C::handle).add();
        CHANNEL.messageBuilder(com.otectus.immersivebrewing.network.packet.StationEffectEvent.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.otectus.immersivebrewing.network.packet.StationEffectEvent::encode)
                .decoder(com.otectus.immersivebrewing.network.packet.StationEffectEvent::decode)
                .consumerMainThread(com.otectus.immersivebrewing.network.packet.StationEffectEvent::handle).add();
        CHANNEL.messageBuilder(SelectPlanC2S.class, id++, NetworkDirection.PLAY_TO_SERVER).encoder(SelectPlanC2S::encode).decoder(SelectPlanC2S::decode).consumerMainThread(SelectPlanC2S::handle).add();
        CHANNEL.messageBuilder(AlembicGroupC2S.class, id++, NetworkDirection.PLAY_TO_SERVER).encoder(AlembicGroupC2S::encode).decoder(AlembicGroupC2S::decode).consumerMainThread(AlembicGroupC2S::handle).add();
        CHANNEL.messageBuilder(SelectRecipeC2S.class, id++, NetworkDirection.PLAY_TO_SERVER).encoder(SelectRecipeC2S::encode).decoder(SelectRecipeC2S::decode).consumerMainThread(SelectRecipeC2S::handle).add();
        CHANNEL.messageBuilder(CatalogQueryC2S.class, id++, NetworkDirection.PLAY_TO_SERVER).encoder(CatalogQueryC2S::encode).decoder(CatalogQueryC2S::decode).consumerMainThread(CatalogQueryC2S::handle).add();
        CHANNEL.messageBuilder(CatalogSupportS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT).encoder(CatalogSupportS2C::encode).decoder(CatalogSupportS2C::decode).consumerMainThread(CatalogSupportS2C::handle).add();
        CHANNEL.messageBuilder(BatchActionC2S.class, id++, NetworkDirection.PLAY_TO_SERVER).encoder(BatchActionC2S::encode).decoder(BatchActionC2S::decode).consumerMainThread(BatchActionC2S::handle).add();
        CHANNEL.messageBuilder(BatchPreviewS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT).encoder(BatchPreviewS2C::encode).decoder(BatchPreviewS2C::decode).consumerMainThread(BatchPreviewS2C::handle).add();
        CHANNEL.messageBuilder(CarrierSettingsC2S.class, id++, NetworkDirection.PLAY_TO_SERVER).encoder(CarrierSettingsC2S::encode).decoder(CarrierSettingsC2S::decode).consumerMainThread(CarrierSettingsC2S::handle).add();
        CHANNEL.messageBuilder(EquipCarrierSelectedC2S.class, id++, NetworkDirection.PLAY_TO_SERVER).encoder(EquipCarrierSelectedC2S::encode).decoder(EquipCarrierSelectedC2S::decode).consumerMainThread(EquipCarrierSelectedC2S::handle).add();
        CHANNEL.messageBuilder(RackLabelC2S.class, id++, NetworkDirection.PLAY_TO_SERVER).encoder(RackLabelC2S::encode).decoder(RackLabelC2S::decode).consumerMainThread(RackLabelC2S::handle).add();
        CHANNEL.messageBuilder(InputFramesC2S.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(InputFramesC2S::encode).decoder(InputFramesC2S::decode).consumerMainThread(InputFramesC2S::handle).add();
        CHANNEL.messageBuilder(LeaveSessionC2S.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(LeaveSessionC2S::encode).decoder(LeaveSessionC2S::decode).consumerMainThread(LeaveSessionC2S::handle).add();
        CHANNEL.messageBuilder(StationActionC2S.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(StationActionC2S::encode).decoder(StationActionC2S::decode).consumerMainThread(StationActionC2S::handle).add();
        CHANNEL.messageBuilder(StartBrewC2S.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(StartBrewC2S::encode).decoder(StartBrewC2S::decode).consumerMainThread(StartBrewC2S::handle).add();
        CHANNEL.messageBuilder(SetLabelC2S.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SetLabelC2S::encode).decoder(SetLabelC2S::decode).consumerMainThread(SetLabelC2S::handle).add();
        CHANNEL.messageBuilder(NotebookPrefsC2S.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(NotebookPrefsC2S::encode).decoder(NotebookPrefsC2S::decode).consumerMainThread(NotebookPrefsC2S::handle).add();
        CHANNEL.messageBuilder(PauseSessionC2S.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(PauseSessionC2S::encode).decoder(PauseSessionC2S::decode).consumerMainThread(PauseSessionC2S::handle).add();

        CHANNEL.messageBuilder(PlanListS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PlanListS2C::encode).decoder(PlanListS2C::decode).consumerMainThread(PlanListS2C::handle).add();
        CHANNEL.messageBuilder(SessionStartS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SessionStartS2C::encode).decoder(SessionStartS2C::decode).consumerMainThread(SessionStartS2C::handle).add();
        CHANNEL.messageBuilder(StateSnapshotS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StateSnapshotS2C::encode).decoder(StateSnapshotS2C::decode).consumerMainThread(StateSnapshotS2C::handle).add();
        CHANNEL.messageBuilder(SessionEndS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SessionEndS2C::encode).decoder(SessionEndS2C::decode).consumerMainThread(SessionEndS2C::handle).add();
        CHANNEL.messageBuilder(SessionResultS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SessionResultS2C::encode).decoder(SessionResultS2C::decode).consumerMainThread(SessionResultS2C::handle).add();
        CHANNEL.messageBuilder(StationNoticeS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StationNoticeS2C::encode).decoder(StationNoticeS2C::decode).consumerMainThread(StationNoticeS2C::handle).add();
        CHANNEL.messageBuilder(DefinitionsSyncS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(DefinitionsSyncS2C::encode).decoder(DefinitionsSyncS2C::decode).consumerMainThread(DefinitionsSyncS2C::handle).add();
        CHANNEL.messageBuilder(GuideSyncS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(GuideSyncS2C::encode).decoder(GuideSyncS2C::decode).consumerMainThread(GuideSyncS2C::handle).add();
        CHANNEL.messageBuilder(OpenPracticeS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(OpenPracticeS2C::encode).decoder(OpenPracticeS2C::decode).consumerMainThread(OpenPracticeS2C::handle).add();
        CHANNEL.messageBuilder(com.otectus.immersivebrewing.network.packet.WorkshopAckS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.otectus.immersivebrewing.network.packet.WorkshopAckS2C::encode)
                .decoder(com.otectus.immersivebrewing.network.packet.WorkshopAckS2C::decode)
                .consumerMainThread(com.otectus.immersivebrewing.network.packet.WorkshopAckS2C::handle).add();

        // 33..35: 1.5.0 Protocol 10 additions.
        CHANNEL.messageBuilder(RequestDefinitionsC2S.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(RequestDefinitionsC2S::encode).decoder(RequestDefinitionsC2S::decode).consumerMainThread(RequestDefinitionsC2S::handle).add();
        CHANNEL.messageBuilder(RackTransferC2S.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(RackTransferC2S::encode).decoder(RackTransferC2S::decode).consumerMainThread(RackTransferC2S::handle).add();
        CHANNEL.messageBuilder(RackPreviewS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(RackPreviewS2C::encode).decoder(RackPreviewS2C::decode).consumerMainThread(RackPreviewS2C::handle).add();
    }

    public static void sendTo(ServerPlayer player, Object message) {
        if (player instanceof FakePlayer) {
            BiConsumer<ServerPlayer, Object> sink = fakePlayerSink;
            if (sink != null) sink.accept(player, message);
            return;
        }
        if (player.connection == null) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void tracking(com.otectus.immersivebrewing.blockentity.StationBlockEntity station, Object message) {
        if (station.getLevel() instanceof net.minecraft.server.level.ServerLevel level) {
            CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(station.getBlockPos())), message);
        }
    }

    /** Sends to every player tracking the chunk of {@code pos} (stations that are not {@code StationBlockEntity}s: the rack). */
    public static void trackingAt(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, Object message) {
        CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(pos)), message);
    }

    public static void sendToServer(Object message) {
        CHANNEL.sendToServer(message);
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
                    !com.otectus.immersivebrewing.event.CommonEvents.tippedArrowOverrideActive());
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
