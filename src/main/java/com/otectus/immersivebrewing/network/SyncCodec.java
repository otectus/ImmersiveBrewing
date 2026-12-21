package com.otectus.immersivebrewing.network;

import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.network.packet.CatalogSupportS2C;
import com.otectus.immersivebrewing.network.packet.DefinitionsSyncS2C;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pure wire encoder & preflight verifier for paired {@link DefinitionsSyncS2C} + {@link CatalogSupportS2C} sync
 * bundles (1.5.0 Protocol 10, §3.6, §4.6). Isolated from {@link ModNetwork}'s Forge {@code SimpleChannel} bootstrap so
 * unit tests can exercise every size bound and round-trip without booting FML.
 */
public final class SyncCodec {

    /** Pre-encoded, preflight-verified paired definitions + policy + catalog support packets for one server epoch. */
    public record SyncBundle(
            long syncEpoch,
            int definitionGeneration,
            int indexGeneration,
            List<DefinitionsSyncS2C> defChunks,
            List<CatalogSupportS2C> catalogPages) {}

    /**
     * Preflights and encodes both the policy + definitions payload and the paired catalog support pages into bounded
     * buffers before any server publication. Throws {@link IllegalArgumentException} on any size or round-trip failure.
     */
    public static SyncBundle encode(
            long syncEpoch,
            EffectivePolicy policy,
            BrewingDefinitions defs,
            int indexGeneration,
            List<PlanIndex.Entry> report,
            boolean arrowConflict) {
        if (syncEpoch <= 0L) throw new IllegalArgumentException("syncEpoch must be positive");
        byte[] payload;
        FriendlyByteBuf encodeBuf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            policy.write(encodeBuf);
            defs.write(encodeBuf);
            int total = encodeBuf.readableBytes();
            if (total <= 0 || total > DefinitionsSyncS2C.MAX_TOTAL_BYTES) {
                throw new IllegalArgumentException("definitions+policy payload size " + total
                        + " exceeds maximum " + DefinitionsSyncS2C.MAX_TOTAL_BYTES);
            }
            payload = new byte[total];
            encodeBuf.readBytes(payload);
        } finally {
            encodeBuf.release();
        }
        // Round-trip preflight check to catch wire corruption before server activation.
        FriendlyByteBuf verifyBuf = new FriendlyByteBuf(Unpooled.wrappedBuffer(payload));
        try {
            EffectivePolicy.read(verifyBuf);
            BrewingDefinitions decodedDefs = BrewingDefinitions.read(verifyBuf);
            if (decodedDefs.generation() != defs.generation() || verifyBuf.readableBytes() != 0) {
                throw new IllegalArgumentException("definitions+policy round-trip verification failed");
            }
        } finally {
            verifyBuf.release();
        }

        int chunks = Math.max(1, (payload.length + DefinitionsSyncS2C.CHUNK - 1) / DefinitionsSyncS2C.CHUNK);
        if (chunks > DefinitionsSyncS2C.MAX_CHUNKS) {
            throw new IllegalArgumentException("definitions chunk count " + chunks + " exceeds " + DefinitionsSyncS2C.MAX_CHUNKS);
        }
        List<DefinitionsSyncS2C> defChunks = new ArrayList<>(chunks);
        for (int i = 0; i < chunks; i++) {
            int from = i * DefinitionsSyncS2C.CHUNK;
            int to = Math.min(payload.length, from + DefinitionsSyncS2C.CHUNK);
            byte[] slice = Arrays.copyOfRange(payload, from, to);
            if (i == 0) {
                defChunks.add(new DefinitionsSyncS2C(syncEpoch, defs.generation(), 0, chunks,
                        indexGeneration, payload.length, EffectivePolicy.POLICY_VERSION, slice));
            } else {
                defChunks.add(new DefinitionsSyncS2C(syncEpoch, defs.generation(), i, chunks, slice));
            }
        }

        // Partition catalog report entries so each page fits both the 256-entry limit and the 256 KiB byte cap.
        List<List<PlanIndex.Entry>> rawPages = new ArrayList<>();
        if (report.isEmpty()) {
            rawPages.add(List.of());
        } else {
            List<PlanIndex.Entry> current = new ArrayList<>();
            int estBytes = 64;
            for (PlanIndex.Entry entry : report) {
                int entryBytes = 16 + entry.recipe().toString().length() * 3
                        + Math.min(CatalogSupportS2C.MAX_REASON_LENGTH, entry.reason() == null ? 0 : entry.reason().length()) * 3;
                if (!current.isEmpty() && (current.size() >= CatalogSupportS2C.MAX_ENTRIES_PER_PAGE
                        || estBytes + entryBytes > CatalogSupportS2C.MAX_PAGE_BYTES - 1024)) {
                    rawPages.add(List.copyOf(current));
                    current = new ArrayList<>();
                    estBytes = 64;
                }
                current.add(entry);
                estBytes += entryBytes;
            }
            if (!current.isEmpty()) rawPages.add(List.copyOf(current));
        }
        if (rawPages.size() > CatalogSupportS2C.MAX_PAGES) {
            throw new IllegalArgumentException("catalog support page count " + rawPages.size() + " exceeds " + CatalogSupportS2C.MAX_PAGES);
        }
        List<CatalogSupportS2C> catalogPages = new ArrayList<>(rawPages.size());
        for (int p = 0; p < rawPages.size(); p++) {
            CatalogSupportS2C pagePkt = new CatalogSupportS2C(
                    syncEpoch, defs.generation(), indexGeneration, p, rawPages.size(), arrowConflict, rawPages.get(p));
            FriendlyByteBuf pageBuf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                pagePkt.encode(pageBuf);
                if (pageBuf.readableBytes() > CatalogSupportS2C.MAX_PAGE_BYTES) {
                    throw new IllegalArgumentException("catalog support page " + p + " exceeds byte budget");
                }
                CatalogSupportS2C.decode(pageBuf);
                if (pageBuf.readableBytes() != 0) {
                    throw new IllegalArgumentException("catalog support page " + p + " had trailing bytes");
                }
            } finally {
                pageBuf.release();
            }
            catalogPages.add(pagePkt);
        }

        return new SyncBundle(syncEpoch, defs.generation(), indexGeneration,
                List.copyOf(defChunks), List.copyOf(catalogPages));
    }

    private SyncCodec() {}
}
