package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Server recipe support page paired with {@link DefinitionsSyncS2C} by {@code syncEpoch} and
 * {@code definitionGeneration} (1.5.0 Protocol 10, §3.6, §4.6).
 */
public record CatalogSupportS2C(
        long syncEpoch,
        int definitionGeneration,
        int generation,
        int page,
        int pages,
        boolean arrowConflict,
        List<PlanIndex.Entry> entries) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<CatalogSupportS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("catalog_support_s2_c"));
    public static final StreamCodec<FriendlyByteBuf, CatalogSupportS2C> STREAM_CODEC =
            StreamCodec.ofMember(CatalogSupportS2C::encode, CatalogSupportS2C::decode);

    public static final int MAX_PAGES = 256;
    public static final int MAX_ENTRIES_PER_PAGE = 256;
    public static final int MAX_REASON_LENGTH = 2048;
    public static final int MAX_PAGE_BYTES = 256 * 1024;

    public CatalogSupportS2C {
        if (syncEpoch <= 0L) throw new IllegalArgumentException("syncEpoch must be positive: " + syncEpoch);
        if (definitionGeneration < 0) throw new IllegalArgumentException("definitionGeneration negative: " + definitionGeneration);
        if (generation < 0) throw new IllegalArgumentException("generation negative: " + generation);
        if (pages < 1 || pages > MAX_PAGES || page < 0 || page >= pages) {
            throw new IllegalArgumentException("catalog support page bounds: " + page + "/" + pages);
        }
        if (entries == null || entries.size() > MAX_ENTRIES_PER_PAGE) {
            throw new IllegalArgumentException("catalog support entry count out of bounds");
        }
        entries = List.copyOf(entries);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf b) {
        int start = b.writerIndex();
        b.writeVarLong(syncEpoch);
        b.writeVarInt(definitionGeneration);
        b.writeVarInt(generation);
        b.writeVarInt(page);
        b.writeVarInt(pages);
        b.writeBoolean(arrowConflict);
        b.writeVarInt(entries.size());
        for (var e : entries) {
            b.writeResourceLocation(e.recipe());
            b.writeEnum(e.status());
            String reason = e.reason() == null ? "" : e.reason();
            if (reason.length() > MAX_REASON_LENGTH) reason = reason.substring(0, MAX_REASON_LENGTH);
            b.writeUtf(reason, MAX_REASON_LENGTH);
        }
        if (b.writerIndex() - start > MAX_PAGE_BYTES) {
            throw new IllegalArgumentException("CatalogSupportS2C page exceeds " + MAX_PAGE_BYTES + " bytes");
        }
    }

    public static CatalogSupportS2C decode(FriendlyByteBuf b) {
        int start = b.readerIndex();
        long syncEpoch = b.readVarLong();
        int definitionGeneration = b.readVarInt();
        int generation = b.readVarInt();
        int page = b.readVarInt();
        int pages = b.readVarInt();
        boolean conflict = b.readBoolean();
        int n = b.readVarInt();
        if (syncEpoch <= 0L || definitionGeneration < 0 || generation < 0
                || page < 0 || pages < 1 || pages > MAX_PAGES || page >= pages
                || n < 0 || n > MAX_ENTRIES_PER_PAGE) {
            throw new IllegalArgumentException("catalog support bounds");
        }
        List<PlanIndex.Entry> entries = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            entries.add(new PlanIndex.Entry(
                    b.readResourceLocation(),
                    b.readEnum(PlanIndex.Status.class),
                    b.readUtf(MAX_REASON_LENGTH),
                    List.of()));
            if (b.readerIndex() - start > MAX_PAGE_BYTES) {
                throw new IllegalArgumentException("CatalogSupportS2C page exceeds " + MAX_PAGE_BYTES + " bytes");
            }
        }
        return new CatalogSupportS2C(syncEpoch, definitionGeneration, generation, page, pages, conflict, entries);
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.catalogSupport(this);
    }
}
