package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.network.DisplayStacks;
import com.otectus.immersivebrewing.recipe.CatalogSearch;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/** Bounded search intent carrying server epoch, open context and request correlation (Protocol 10 §3.6). */
public record CatalogQueryC2S(
        BlockPos pos,
        long syncEpoch,
        int menuId,
        int focusEpoch,
        int request,
        String text,
        List<String> aliases,
        int flags,
        int page,
        boolean alternatives,
        int servings) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<CatalogQueryC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("catalog_query_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, CatalogQueryC2S> STREAM_CODEC =
            StreamCodec.ofMember(CatalogQueryC2S::encode, CatalogQueryC2S::decode);

    public static final int MAX_TEXT = 128;
    public static final int MAX_ALIASES = 256;
    public static final int MAX_ALIAS_LEN = 256;

    public CatalogQueryC2S {
        if (syncEpoch < 0 || menuId < StationMenu.FOCUS_MENU_ID || focusEpoch < 0 || request < 0
                || text == null || text.length() > MAX_TEXT
                || aliases == null || aliases.size() > MAX_ALIASES
                || aliases.stream().anyMatch(s -> s == null || s.length() > MAX_ALIAS_LEN)
                || page < 0 || page > 4096 || servings < 1 || servings > 6) {
            throw new IllegalArgumentException("catalog query bounds");
        }
        aliases = List.copyOf(aliases);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Trims aliases before sending so the encoded packet stays within {@link DisplayStacks#MAX_REQUEST_BYTES}. */
    public static List<String> boundAliases(BlockPos pos, long syncEpoch, int menuId, int focusEpoch, int request,
                                            String text, List<String> rawAliases, int flags, int page, boolean alternatives, int servings) {
        List<String> accepted = new ArrayList<>();
        int baseBytes = DisplayStacks.measuredByteSize(b -> {
            b.writeBlockPos(pos);
            b.writeVarLong(syncEpoch);
            b.writeVarInt(menuId);
            b.writeVarInt(focusEpoch);
            b.writeVarInt(request);
            b.writeUtf(text, MAX_TEXT);
            b.writeVarInt(0);
            b.writeVarInt(flags);
            b.writeVarInt(page);
            b.writeBoolean(alternatives);
            b.writeByte(servings);
        });
        int used = baseBytes + 4; // reserve VarInt growth for alias list size
        for (String alias : rawAliases) {
            if (accepted.size() >= MAX_ALIASES) break;
            if (alias == null || alias.isEmpty() || alias.length() > MAX_ALIAS_LEN) continue;
            int cost = DisplayStacks.measuredByteSize(b -> b.writeUtf(alias, MAX_ALIAS_LEN));
            if (used + cost > DisplayStacks.MAX_REQUEST_BYTES) break;
            accepted.add(alias);
            used += cost;
        }
        return List.copyOf(accepted);
    }

    public void encode(FriendlyByteBuf b) {
        int start = b.writerIndex();
        b.writeBlockPos(pos);
        b.writeVarLong(syncEpoch);
        b.writeVarInt(menuId);
        b.writeVarInt(focusEpoch);
        b.writeVarInt(request);
        b.writeUtf(text, MAX_TEXT);
        b.writeVarInt(aliases.size());
        aliases.forEach(s -> b.writeUtf(s, MAX_ALIAS_LEN));
        b.writeVarInt(flags);
        b.writeVarInt(page);
        b.writeBoolean(alternatives);
        b.writeByte(servings);
        int written = b.writerIndex() - start;
        if (written > DisplayStacks.MAX_REQUEST_BYTES) {
            throw new IllegalArgumentException("catalog query exceeds " + DisplayStacks.MAX_REQUEST_BYTES + " bytes: " + written);
        }
    }

    public static CatalogQueryC2S decode(FriendlyByteBuf b) {
        int start = b.readerIndex();
        BlockPos pos = b.readBlockPos();
        long syncEpoch = b.readVarLong();
        int menuId = b.readVarInt();
        int focusEpoch = b.readVarInt();
        int request = b.readVarInt();
        String text = b.readUtf(MAX_TEXT);
        int n = b.readVarInt();
        if (n < 0 || n > MAX_ALIASES) throw new IllegalArgumentException("catalog aliases");
        ArrayList<String> aliases = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            aliases.add(b.readUtf(MAX_ALIAS_LEN));
            if (b.readerIndex() - start > DisplayStacks.MAX_REQUEST_BYTES) {
                throw new IllegalArgumentException("catalog query exceeds " + DisplayStacks.MAX_REQUEST_BYTES + " bytes");
            }
        }
        CatalogQueryC2S msg = new CatalogQueryC2S(pos, syncEpoch, menuId, focusEpoch, request, text, aliases,
                b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readUnsignedByte());
        if (b.readerIndex() - start > DisplayStacks.MAX_REQUEST_BYTES) {
            throw new IllegalArgumentException("catalog query exceeds " + DisplayStacks.MAX_REQUEST_BYTES + " bytes");
        }
        return msg;
    }

    public void handle(IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) CatalogSearch.submit(player, this);
    }
}
