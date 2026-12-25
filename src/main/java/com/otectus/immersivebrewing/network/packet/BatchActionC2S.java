package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.BatchStaging;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationVisual;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.recipe.BrewPlan;
import com.otectus.immersivebrewing.recipe.CatalogSearch;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.recipe.PlanKey;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * Correlated Kettle staging preview / prepare / finish / collect / return request (Protocol 10 §3.6).
 */
public record BatchActionC2S(
        BlockPos pos,
        Action action,
        String plan,
        int count,
        BatchStaging.Kits kits,
        int carrier,
        long revision,
        int menuId,
        int focusEpoch,
        int request,
        long syncEpoch,
        UUID incarnation) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<BatchActionC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("batch_action_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, BatchActionC2S> STREAM_CODEC =
            StreamCodec.ofMember(BatchActionC2S::encode, BatchActionC2S::decode);

    public enum Action { PREVIEW, PREPARE, FINISH, COLLECT, RETURN }

    public BatchActionC2S {
        if (plan == null || plan.length() > BatchPreviewS2C.MAX_PLAN_LEN) throw new IllegalArgumentException("batch action plan length");
        if (count < 1 || count > 6) throw new IllegalArgumentException("batch action count bounds");
        if (!BatchStaging.validCarrierSlot(carrier)) throw new IllegalArgumentException("batch action carrier bounds");
        if (menuId < StationMenu.FOCUS_MENU_ID || focusEpoch < 0 || request < 0 || syncEpoch < 0) {
            throw new IllegalArgumentException("batch action correlation bounds");
        }
        if (incarnation == null) incarnation = StationVisual.NONE;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf b) {
        b.writeBlockPos(pos);
        b.writeEnum(action);
        b.writeUtf(plan, BatchPreviewS2C.MAX_PLAN_LEN);
        b.writeByte(count);
        b.writeEnum(kits);
        b.writeVarInt(carrier);
        b.writeLong(revision);
        b.writeVarInt(menuId);
        b.writeVarInt(focusEpoch);
        b.writeVarInt(request);
        b.writeVarLong(syncEpoch);
        b.writeUUID(incarnation);
    }

    public static BatchActionC2S decode(FriendlyByteBuf b) {
        return new BatchActionC2S(
                b.readBlockPos(),
                b.readEnum(Action.class),
                b.readUtf(BatchPreviewS2C.MAX_PLAN_LEN),
                b.readUnsignedByte(),
                b.readEnum(BatchStaging.Kits.class),
                b.readVarInt(),
                b.readLong(),
                b.readVarInt(),
                b.readVarInt(),
                b.readVarInt(),
                b.readVarLong(),
                b.readUUID());
    }

    public void handle(IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player) || count < 1 || count > 6 || !BatchStaging.validCarrierSlot(carrier)) return;
        if (!(StationMenu.openStation(player, pos, menuId, focusEpoch) instanceof BrewersKettleBlockEntity kettle)) return;
        if (syncEpoch > 0 && syncEpoch != EffectivePolicy.serverEpoch()) {
            ModNetwork.notice(player, Component.translatable("staging.immersive_brewing.changed"), true);
            return;
        }
        if (!incarnation.equals(StationVisual.NONE) && !kettle.incarnation().equals(incarnation)) {
            ModNetwork.notice(player, Component.translatable("staging.immersive_brewing.changed"), true);
            return;
        }
        long epoch = EffectivePolicy.serverEpoch();
        if (action == Action.COLLECT || action == Action.RETURN) {
            BatchStaging.forget(player.getUUID());
            long before = BatchStaging.revision(kettle, player);
            boolean ok = BatchStaging.collect(kettle, player, action == Action.RETURN);
            if (before != BatchStaging.revision(kettle, player)) kettle.effect(StationEffectEvent.Kind.COLLECT, StationVisual.NONE, 0, 0, 0);
            ModNetwork.notice(player, Component.translatable(ok ? "staging.immersive_brewing.collected" : "staging.immersive_brewing.inventory_full"), !ok);
            return;
        }
        PlanKey key = PlanKey.parse(plan);
        if (key == null) return;
        BrewPlan resolved = PlanIndex.get(player.server.getRecipeManager()).resolve(key, CatalogSearch.selectedInput(player, kettle, key, count), kettle.trayItems());
        if (resolved == null) {
            ModNetwork.notice(player, Component.translatable("notice.immersive_brewing.plan_invalid"), true);
            return;
        }
        if (action == Action.FINISH) {
            boolean tokenOk = BatchStaging.consumeBoundToken(kettle, player, menuId, focusEpoch, request, epoch, plan, count, kits, carrier, revision);
            if (!tokenOk) {
                var refreshed = BatchStaging.previewAndBind(kettle, player, resolved, count, kits, carrier, menuId, focusEpoch, request, epoch, plan);
                ModNetwork.sendTo(player, BatchPreviewS2C.of(pos, menuId, focusEpoch, request, epoch, kettle.incarnation(),
                        plan, count, kits, carrier, refreshed.revision(), refreshed.problem(), refreshed.extraction(),
                        refreshed.paddleUses(), refreshed.remainders()));
                ModNetwork.notice(player, Component.translatable("staging.immersive_brewing.changed"), true);
                return;
            }
            kettle.startFinishing(player, key);
            return;
        }
        BatchStaging.Preview preview;
        if (action == Action.PREPARE) {
            preview = BatchStaging.prepareBound(kettle, player, resolved, count, kits, carrier, revision, menuId, focusEpoch, request, epoch, plan);
        } else {
            preview = BatchStaging.previewAndBind(kettle, player, resolved, count, kits, carrier, menuId, focusEpoch, request, epoch, plan);
        }
        ModNetwork.sendTo(player, BatchPreviewS2C.of(pos, menuId, focusEpoch, request, epoch, kettle.incarnation(),
                plan, count, kits, carrier, preview.revision(), preview.problem(), preview.extraction(),
                preview.paddleUses(), preview.remainders()));
        if (action == Action.PREPARE) {
            ModNetwork.notice(player, preview.problem() == null ? Component.translatable("staging.immersive_brewing.prepared") : preview.problem(), !preview.ready());
            if (preview.ready()) {
                CatalogSearch.select(player, kettle, key, resolved.input(), count, menuId, focusEpoch, request);
                kettle.effect(StationEffectEvent.Kind.LOAD, StationVisual.NONE, 0, 0, 0);
            } else {
                // On stale refusal, send a fresh bound preview so the client can inspect the updated state immediately.
                var refreshed = BatchStaging.previewAndBind(kettle, player, resolved, count, kits, carrier, menuId, focusEpoch, request, epoch, plan);
                ModNetwork.sendTo(player, BatchPreviewS2C.of(pos, menuId, focusEpoch, request, epoch, kettle.incarnation(),
                        plan, count, kits, carrier, refreshed.revision(), refreshed.problem(), refreshed.extraction(),
                        refreshed.paddleUses(), refreshed.remainders()));
            }
        }
    }
}
