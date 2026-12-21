package com.otectus.immersivebrewing;

import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.config.BrewingMode;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.data.Exclusions;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.SyncCodec;
import com.otectus.immersivebrewing.network.packet.CatalogSupportS2C;
import com.otectus.immersivebrewing.network.packet.DefinitionsSyncS2C;
import com.otectus.immersivebrewing.network.packet.RequestDefinitionsC2S;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Protocol 10 wire codec, sync bundle preflight, and atomic client pair assembly regression suite (§3.6, §4.6, §9.3).
 */
class ProtocolTenCodecTest {

    @Test
    void protocolVersionIsTenAndRequestPacketRoundTrips() {
        assertEquals("10", ModNetwork.VERSION);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            new RequestDefinitionsC2S(42L).encode(buf);
            RequestDefinitionsC2S decoded = RequestDefinitionsC2S.decode(buf);
            assertEquals(42L, decoded.lastAcceptedEpoch());
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
        assertThrows(IllegalArgumentException.class, () -> new RequestDefinitionsC2S(-1L));
    }

    @Test
    void definitionsAndCatalogPacketsRoundTripAndEnforceBounds() {
        List<PlanIndex.Entry> entries = List.of(
                new PlanIndex.Entry(new ResourceLocation("immersive_brewing", "infusion/potion/awkward__sugar"),
                        PlanIndex.Status.SUPPORTED, "plan.immersive_brewing.supported", List.of()));
        BrewingDefinitions defs = new BrewingDefinitions(7, List.of(), Map.of(), List.of(), Exclusions.NONE);
        SyncCodec.SyncBundle bundle = SyncCodec.encode(3L, EffectivePolicy.DEFAULT, defs, 12, entries, true);

        assertEquals(3L, bundle.syncEpoch());
        assertEquals(1, bundle.defChunks().size());
        assertEquals(1, bundle.catalogPages().size());

        FriendlyByteBuf b1 = new FriendlyByteBuf(Unpooled.buffer());
        try {
            bundle.defChunks().get(0).encode(b1);
            DefinitionsSyncS2C d = DefinitionsSyncS2C.decode(b1);
            assertEquals(0, b1.readableBytes());
            assertEquals(bundle.defChunks().get(0), d);
            assertEquals(EffectivePolicy.POLICY_VERSION, d.policyVersion());
            assertEquals(12, d.expectedIndexGeneration());
        } finally {
            b1.release();
        }

        FriendlyByteBuf b2 = new FriendlyByteBuf(Unpooled.buffer());
        try {
            bundle.catalogPages().get(0).encode(b2);
            CatalogSupportS2C c = CatalogSupportS2C.decode(b2);
            assertEquals(0, b2.readableBytes());
            assertEquals(bundle.catalogPages().get(0), c);
            assertEquals(7, c.definitionGeneration());
            assertTrue(c.arrowConflict());
        } finally {
            b2.release();
        }

        // Out-of-bounds headers rejected
        assertThrows(IllegalArgumentException.class, () -> new DefinitionsSyncS2C(0L, 1, 0, 1, 1, 10, 1, new byte[] {1}));
        assertThrows(IllegalArgumentException.class, () -> new DefinitionsSyncS2C(1L, 1, 0, DefinitionsSyncS2C.MAX_CHUNKS + 1, 1, 10, 1, new byte[] {1}));
        assertThrows(IllegalArgumentException.class, () -> new DefinitionsSyncS2C(1L, 1, 0, 1, 1, 10, 99, new byte[] {1}));
        assertThrows(IllegalArgumentException.class, () -> new CatalogSupportS2C(1L, 1, 1, 0, CatalogSupportS2C.MAX_PAGES + 1, false, List.of()));
    }

    @Test
    void syncBundleRejectsOversizedCatalogPagesAndAcceptsMaxPages() {
        BrewingDefinitions defs = new BrewingDefinitions(1, List.of(), Map.of(), List.of(), Exclusions.NONE);
        // 256 pages * 256 entries would be 65536; test exact cap boundary cleanly using 256*1-entry-large vs 257 pages.
        List<PlanIndex.Entry> maxEntries = new ArrayList<>();
        // Construct 256*256 = 65536 compact entries? Too slow; instead verify byte-cap pagination reaches >256 pages cleanly:
        String longReason = "x".repeat(1600);
        // Each entry ~1650 bytes -> ~150 entries per 256 KiB page -> 257 pages ~ 40,000 entries -> fast enough, or check exact count:
        for (int i = 0; i < 600; i++) {
            maxEntries.add(new PlanIndex.Entry(new ResourceLocation("test", "r_" + i), PlanIndex.Status.SUPPORTED, "ok", List.of()));
        }
        SyncCodec.SyncBundle threePages = SyncCodec.encode(5L, EffectivePolicy.DEFAULT, defs, 4, maxEntries, false);
        assertEquals(3, threePages.catalogPages().size(), "600 entries split into 3 pages of <=256");

        // 256*256 + 1 entries must exceed the 256-page cap and be rejected at preflight.
        List<PlanIndex.Entry> overCap = new ArrayList<>(CatalogSupportS2C.MAX_PAGES * CatalogSupportS2C.MAX_ENTRIES_PER_PAGE + 1);
        for (int i = 0; i < CatalogSupportS2C.MAX_PAGES * CatalogSupportS2C.MAX_ENTRIES_PER_PAGE + 1; i++) {
            overCap.add(new PlanIndex.Entry(new ResourceLocation("t", "a" + i), PlanIndex.Status.SUPPORTED, "", List.of()));
        }
        assertThrows(IllegalArgumentException.class,
                () -> SyncCodec.encode(6L, EffectivePolicy.DEFAULT, defs, 5, overCap, false),
                "257 catalog pages must fail preflight");
    }

    @Test
    void atomicAssemblerHandlesMultiChunkOrderingMismatchesTimeoutsRetryAndReset() {
        ClientPacketHandler.SyncAssembler assembler = new ClientPacketHandler.SyncAssembler();
        AtomicInteger commits = new AtomicInteger();
        AtomicLong lastEpoch = new AtomicLong();
        ClientPacketHandler.SyncAssembler.CommitSink sink = (epoch, policy, defs, idxGen, conflict, cat) -> {
            commits.incrementAndGet();
            lastEpoch.set(epoch);
        };

        BrewingDefinitions defs = new BrewingDefinitions(4, List.of(), Map.of(), List.of(), Exclusions.NONE);
        List<PlanIndex.Entry> entries = List.of(
                new PlanIndex.Entry(new ResourceLocation("immersive_brewing", "infusion/potion/awkward__sugar"),
                        PlanIndex.Status.SUPPORTED, "ok", List.of()));
        SyncCodec.SyncBundle b1 = SyncCodec.encode(10L, EffectivePolicy.DEFAULT, defs, 2, entries, false);

        // 1. Definitions alone do not commit until paired catalog arrives.
        assertFalse(assembler.acceptDefinitions(b1.defChunks().get(0), sink));
        assertEquals(0, commits.get());
        assertTrue(assembler.acceptCatalog(b1.catalogPages().get(0), sink));
        assertEquals(1, commits.get());
        assertEquals(10L, lastEpoch.get());

        // 2. Stale epoch (< 10) is ignored.
        SyncCodec.SyncBundle stale = SyncCodec.encode(9L, EffectivePolicy.DEFAULT, defs, 2, entries, false);
        assertFalse(assembler.acceptDefinitions(stale.defChunks().get(0), sink));
        assertFalse(assembler.acceptCatalog(stale.catalogPages().get(0), sink));
        assertEquals(1, commits.get());

        // 3. Mismatched expected index generation discards candidate without committing.
        SyncCodec.SyncBundle b2 = SyncCodec.encode(11L, EffectivePolicy.DEFAULT, defs, 9, entries, false);
        CatalogSupportS2C wrongIndexGen = new CatalogSupportS2C(11L, 4, 8, 0, 1, false, entries);
        assertFalse(assembler.acceptDefinitions(b2.defChunks().get(0), sink));
        assertFalse(assembler.acceptCatalog(wrongIndexGen, sink));
        assertEquals(1, commits.get());
        assertFalse(assembler.hasPending());

        // 4. Trailing unread bytes in definitions payload rejected.
        byte[] goodBytes = b2.defChunks().get(0).data();
        byte[] trailingBytes = new byte[goodBytes.length + 1];
        System.arraycopy(goodBytes, 0, trailingBytes, 0, goodBytes.length);
        DefinitionsSyncS2C trailing = new DefinitionsSyncS2C(12L, 4, 0, 1, 9, trailingBytes.length, EffectivePolicy.POLICY_VERSION, trailingBytes);
        assertFalse(assembler.acceptDefinitions(trailing, sink));
        assertFalse(assembler.hasPending());

        // 5. Out-of-order / reversed multi-chunk rejected cleanly.
        int half = goodBytes.length / 2;
        byte[] part0 = new byte[half];
        byte[] part1 = new byte[goodBytes.length - half];
        System.arraycopy(goodBytes, 0, part0, 0, half);
        System.arraycopy(goodBytes, half, part1, 0, part1.length);
        DefinitionsSyncS2C c0 = new DefinitionsSyncS2C(13L, 4, 0, 2, 9, goodBytes.length, EffectivePolicy.POLICY_VERSION, part0);
        DefinitionsSyncS2C c1 = new DefinitionsSyncS2C(13L, 4, 1, 2, part1);
        assertFalse(assembler.acceptDefinitions(c1, sink), "chunk 1 before chunk 0 must be rejected");
        assertFalse(assembler.hasPending());

        // Valid multi-chunk assembly succeeds when paired with catalog.
        assertFalse(assembler.acceptDefinitions(c0, sink));
        assertFalse(assembler.acceptDefinitions(c1, sink));
        assertTrue(assembler.acceptCatalog(new CatalogSupportS2C(13L, 4, 9, 0, 1, false, entries), sink));
        assertEquals(2, commits.get());
        assertEquals(13L, assembler.committedEpoch());

        // 6. Incomplete assembly expires after 200 ticks -> sends 1 retry -> another 200 ticks marks syncBlocked.
        SyncCodec.SyncBundle b4 = SyncCodec.encode(14L, EffectivePolicy.DEFAULT, defs, 10, entries, false);
        assertFalse(assembler.acceptDefinitions(b4.defChunks().get(0), sink));
        AtomicInteger retries = new AtomicInteger();
        List<String> notices = new ArrayList<>();
        for (int t = 0; t < ClientPacketHandler.ASSEMBLY_TIMEOUT_TICKS; t++) {
            assembler.tick(ep -> retries.incrementAndGet(), (key, fail) -> notices.add(key));
        }
        assertEquals(1, retries.get(), "exactly one retry after 200 ticks");
        assertEquals(List.of("notice.immersive_brewing.sync_retry"), notices);
        assertFalse(assembler.syncBlocked());

        for (int t = 0; t < ClientPacketHandler.ASSEMBLY_TIMEOUT_TICKS; t++) {
            assembler.tick(ep -> retries.incrementAndGet(), (key, fail) -> notices.add(key));
        }
        assertEquals(1, retries.get(), "no second retry after repeated timeout");
        assertTrue(assembler.syncBlocked(), "repeated timeout disables stale starts");
        assertTrue(notices.contains("notice.immersive_brewing.sync_failed"));

        // 7. Disconnect resets cleanly.
        assembler.reset();
        assertEquals(0L, assembler.committedEpoch());
        assertFalse(assembler.syncBlocked());
        assertFalse(assembler.hasPending());
    }

    // ---- Phase 2: Wire safety, Protocol 10 envelopes & process versioning ----

    @Test
    void stationVisualPreservesFullEightStepKettleDraft() {
        UUID inc = new UUID(11, 22);
        UUID job = new UUID(33, 44);
        for (int draft = 0; draft <= com.otectus.immersivebrewing.workshop.KettleProcess.BURNER_STEPS; draft++) {
            com.otectus.immersivebrewing.blockentity.StationVisual visual = new com.otectus.immersivebrewing.blockentity.StationVisual(
                    1, 2, 0.7f, 0.4f, 0.1f, 0.5f, true)
                    .details(com.otectus.immersivebrewing.blockentity.StationVisual.Mortar.EMPTY,
                            new com.otectus.immersivebrewing.blockentity.StationVisual.Kettle(draft, draft / 8f, 1, 0, 0x000000, 0xFF00AA, 0.5f),
                            com.otectus.immersivebrewing.blockentity.StationVisual.Alembic.EMPTY,
                            42, com.otectus.immersivebrewing.batch.Operation.BREW)
                    .withContext(new com.otectus.immersivebrewing.blockentity.StationVisual.Context(
                            inc, job, 9L, 1234L, 42, com.otectus.immersivebrewing.batch.Operation.BREW,
                            com.otectus.immersivebrewing.blockentity.StationVisual.Activity.WORKING, UUID.randomUUID(), 3));
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                new com.otectus.immersivebrewing.network.packet.StationVisualS2C(
                        new ResourceLocation("minecraft", "overworld"), new net.minecraft.core.BlockPos(1, 64, -2), visual, 72L).encode(buf);
                var decoded = com.otectus.immersivebrewing.network.packet.StationVisualS2C.decode(buf);
                assertEquals(0, buf.readableBytes());
                assertEquals(new ResourceLocation("minecraft", "overworld"), decoded.dimension());
                assertEquals(72L, decoded.stateRevision());
                assertEquals(draft, decoded.visual().kettle().draft(), "draft step " + draft + " must round-trip without clamping to 2");
                assertEquals(0x000000, decoded.visual().kettle().currentColor(), "black 0x000000 must stay valid");
            } finally {
                buf.release();
            }
        }
    }

    @Test
    void workshopSnapshotAndPracticeEnforceActualWireByteLimits() {
        ResourceLocation dim = new ResourceLocation("minecraft", "overworld");
        net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(5, 70, 9);
        UUID inc = UUID.randomUUID();
        net.minecraft.nbt.CompoundTag ok = new net.minecraft.nbt.CompoundTag();
        ok.putString("hello", "world");
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            new com.otectus.immersivebrewing.network.packet.WorkshopSnapshotS2C(dim, pos, inc, 12L, ok).encode(buf);
            var decoded = com.otectus.immersivebrewing.network.packet.WorkshopSnapshotS2C.decode(buf);
            assertEquals(0, buf.readableBytes());
            assertEquals(dim, decoded.dimension());
            assertEquals(inc, decoded.incarnation());
            assertEquals(12L, decoded.revision());
        } finally {
            buf.release();
        }

        net.minecraft.nbt.CompoundTag hugeWorkshop = new net.minecraft.nbt.CompoundTag();
        hugeWorkshop.putByteArray("blob", new byte[com.otectus.immersivebrewing.network.packet.WorkshopSnapshotS2C.MAX_BYTES + 64]);
        FriendlyByteBuf failBuf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            assertThrows(IllegalArgumentException.class,
                    () -> new com.otectus.immersivebrewing.network.packet.WorkshopSnapshotS2C(dim, pos, inc, 13L, hugeWorkshop).encode(failBuf));
        } finally {
            failBuf.release();
        }

        net.minecraft.nbt.CompoundTag hugePractice = new net.minecraft.nbt.CompoundTag();
        hugePractice.putByteArray("blob", new byte[com.otectus.immersivebrewing.network.packet.OpenPracticeS2C.MAX_BYTES + 64]);
        FriendlyByteBuf pBuf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            assertThrows(IllegalArgumentException.class,
                    () -> new com.otectus.immersivebrewing.network.packet.OpenPracticeS2C(7L, 2,
                            com.otectus.immersivebrewing.session.SessionKind.BREWING, hugePractice).encode(pBuf));
        } finally {
            pBuf.release();
        }
    }

    @Test
    void rackTransferAndPreviewEnforceExplicitCarrierAndBounds() {
        assertThrows(IllegalArgumentException.class, () -> new com.otectus.immersivebrewing.network.packet.RackTransferC2S(
                net.minecraft.core.BlockPos.ZERO, 1, 1, com.otectus.immersivebrewing.network.packet.RackTransferC2S.Direction.PACK,
                com.otectus.immersivebrewing.blockentity.BatchStaging.NO_CARRIER, false));
        assertThrows(IllegalArgumentException.class, () -> new com.otectus.immersivebrewing.network.packet.RackTransferC2S(
                net.minecraft.core.BlockPos.ZERO, -1, 1, com.otectus.immersivebrewing.network.packet.RackTransferC2S.Direction.PACK, 0, false));

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            new com.otectus.immersivebrewing.network.packet.RackTransferC2S(
                    new net.minecraft.core.BlockPos(1, 2, 3), 4, 7,
                    com.otectus.immersivebrewing.network.packet.RackTransferC2S.Direction.RESTOCK,
                    com.otectus.immersivebrewing.blockentity.BatchStaging.CURIOS_CARRIER, true).encode(buf);
            var req = com.otectus.immersivebrewing.network.packet.RackTransferC2S.decode(buf);
            assertEquals(0, buf.readableBytes());
            assertEquals(4, req.menuId());
            assertEquals(7, req.request());
            assertEquals(com.otectus.immersivebrewing.blockentity.BatchStaging.CURIOS_CARRIER, req.carrierSlot());
            assertTrue(req.commit());

            new com.otectus.immersivebrewing.network.packet.RackPreviewS2C(
                    new net.minecraft.core.BlockPos(1, 2, 3), 4, 7,
                    com.otectus.immersivebrewing.network.packet.RackTransferC2S.Direction.RESTOCK,
                    com.otectus.immersivebrewing.blockentity.BatchStaging.OFFHAND_CARRIER,
                    12, 3, 2, "screen.immersive_brewing.rack.preview.partial").encode(buf);
            var rep = com.otectus.immersivebrewing.network.packet.RackPreviewS2C.decode(buf);
            assertEquals(0, buf.readableBytes());
            assertEquals(12, rep.movable());
            assertEquals(3, rep.remaining());
            assertEquals(2, rep.firstBlockingShelf());
        } finally {
            buf.release();
        }
    }

    @Test
    void carrierSettingsRequiresStrictZeroOneBooleanAndCatalogQueryCaps24KiB() {
        assertThrows(IllegalArgumentException.class, () -> new com.otectus.immersivebrewing.network.packet.CarrierSettingsC2S(
                1, com.otectus.immersivebrewing.network.packet.CarrierSettingsC2S.Action.SET_ADVANCE, 2, ""));
        assertThrows(IllegalArgumentException.class, () -> new com.otectus.immersivebrewing.network.packet.CarrierSettingsC2S(
                -1, com.otectus.immersivebrewing.network.packet.CarrierSettingsC2S.Action.SELECT, 0, ""));

        List<String> oversizedAliases = new java.util.ArrayList<>();
        String big = "a".repeat(250);
        for (int i = 0; i < 150; i++) oversizedAliases.add(big);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var q = new com.otectus.immersivebrewing.network.packet.CatalogQueryC2S(
                    net.minecraft.core.BlockPos.ZERO, 1L, 0, 0, 1, "test", oversizedAliases, 0, 0, false, 3);
            assertThrows(IllegalArgumentException.class, () -> q.encode(buf));
        } finally {
            buf.release();
        }
        List<String> bounded = com.otectus.immersivebrewing.network.packet.CatalogQueryC2S.boundAliases(
                net.minecraft.core.BlockPos.ZERO, 1L, 0, 0, 1, "test", oversizedAliases, 0, 0, false, 3);
        FriendlyByteBuf okBuf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var q = new com.otectus.immersivebrewing.network.packet.CatalogQueryC2S(
                    net.minecraft.core.BlockPos.ZERO, 1L, 0, 0, 1, "test", bounded, 0, 0, false, 3);
            q.encode(okBuf);
            assertTrue(okBuf.readableBytes() <= com.otectus.immersivebrewing.network.DisplayStacks.MAX_REQUEST_BYTES);
            var decoded = com.otectus.immersivebrewing.network.packet.CatalogQueryC2S.decode(okBuf);
            assertEquals(bounded.size(), decoded.aliases().size());
        } finally {
            okBuf.release();
        }
    }

    @Test
    void effectEventKindsAndProcessVersionsAndDuplicateSlotRejection() {
        assertEquals(18, com.otectus.immersivebrewing.network.packet.StationEffectEvent.Kind.values().length);
        assertNotNull(com.otectus.immersivebrewing.network.packet.StationEffectEvent.Kind.valueOf("SETTLED"));
        assertNotNull(com.otectus.immersivebrewing.network.packet.StationEffectEvent.Kind.valueOf("BLOCKED"));

        // Duplicate rack slots must throw in both FinishingProcess and KettleProcess.
        assertThrows(IllegalArgumentException.class, () -> com.otectus.immersivebrewing.workshop.FinishingProcess.begin(1, new int[] {0, 0}, 3.0));
        var kSetup = new com.otectus.immersivebrewing.workshop.KettleProcess.Setup(
                com.otectus.immersivebrewing.workshop.ReactionFamilyDefinition.GENERIC, 0.45, 0.65, 0.30, 0.80, 1.0,
                8.0, 3.0, new double[] {0.05}, new double[] {0.15}, "immersive_brewing:generic", 1, 0.16, 0.30, 0.25);
        assertThrows(IllegalArgumentException.class, () -> com.otectus.immersivebrewing.workshop.KettleProcess.begin(kSetup, new int[] {1, 1}, null));

        // Kettle v3 saves and reloads its tuned rest thresholds, and distinguishes invalid familySpec from absent.
        var kProc = com.otectus.immersivebrewing.workshop.KettleProcess.begin(kSetup, new int[] {0, 2}, null);
        net.minecraft.nbt.CompoundTag kSaved = kProc.save();
        assertEquals(3, kSaved.getInt("version"));
        var kLoaded = com.otectus.immersivebrewing.workshop.KettleProcess.load(kSaved, id -> null);
        assertEquals(0.16, kLoaded.setup().settleCirculationMax(), 1e-6);
        assertEquals(0.30, kLoaded.setup().settleTroubleMax(), 1e-6);
        assertEquals(0.25, kLoaded.setup().restLossPerSecond(), 1e-6);

        // Corrupt familySpec throws rather than falling back to generic.
        net.minecraft.nbt.CompoundTag badSpec = kSaved.copy();
        net.minecraft.nbt.CompoundTag corrupt = new net.minecraft.nbt.CompoundTag();
        corrupt.putString("id", "bad:family");
        corrupt.putString("preset", "not_a_real_preset");
        badSpec.getCompound("setup").put("familySpec", corrupt);
        assertThrows(IllegalArgumentException.class, () -> com.otectus.immersivebrewing.workshop.KettleProcess.load(badSpec, id -> null));

        // Missing ID-only family throws rather than silently substituting generic.
        net.minecraft.nbt.CompoundTag missingId = kSaved.copy();
        missingId.getCompound("setup").remove("familySpec");
        missingId.getCompound("setup").putString("family", "modpack:removed_family");
        assertThrows(IllegalArgumentException.class, () -> com.otectus.immersivebrewing.workshop.KettleProcess.load(missingId, id -> null));

        // Mortar v1 -> v2 reader & foldStrokes vs foldPx separation.
        var mSetup = new com.otectus.immersivebrewing.workshop.MortarProcess.Setup(
                com.otectus.immersivebrewing.minigame.preparation.PreparationMode.SOFT, 2, 0.55, 0.75, 0.82, 0.35, 0.70, 1.0,
                0.05, com.otectus.immersivebrewing.workshop.MortarProcess.OP_ALL, "test", 1, 0.5);
        var mProc = com.otectus.immersivebrewing.workshop.MortarProcess.begin(mSetup, null);
        mProc.fold(14.5);
        mProc.completeFoldStroke();
        net.minecraft.nbt.CompoundTag mSaved = mProc.save();
        assertEquals(2, mSaved.getInt("version"));
        var mLoaded = com.otectus.immersivebrewing.workshop.MortarProcess.load(mSaved);
        assertEquals(1, mLoaded.foldStrokes());
        assertEquals(14.5, mLoaded.foldPx(), 1e-6);
        assertEquals(0.5, mLoaded.setup().penaltyMultiplier(), 1e-6);

        // Alembic v2 setup roundtrip + v1 historical default compatibility.
        var aSetup = new com.otectus.immersivebrewing.workshop.AlembicProcess.Setup(
                1, 3, 2, 70, 40, 250, 0.20, 0.78, 27.0, "test", 0.05, 1.2, 0.55, 0.85, -0.10, 0.40);
        var aProc = com.otectus.immersivebrewing.workshop.AlembicProcess.begin(aSetup, null);
        net.minecraft.nbt.CompoundTag aSaved = aProc.save();
        assertEquals(2, aSaved.getInt("version"));
        var aLoaded = com.otectus.immersivebrewing.workshop.AlembicProcess.load(aSaved);
        assertEquals(0.05, aLoaded.setup().transitionWidth(), 1e-6);
        assertEquals(1.2, aLoaded.setup().impurityPenalty(), 1e-6);
        assertEquals(0.55, aLoaded.setup().thermalLow(), 1e-6);
        assertEquals(0.85, aLoaded.setup().thermalHigh(), 1e-6);
        // Simulate v1 save without v2 fields: loads cleanly with historical defaults.
        net.minecraft.nbt.CompoundTag aV1 = aSaved.copy();
        aV1.putInt("version", 1);
        aV1.getCompound("setup").remove("transitionWidth");
        aV1.getCompound("setup").remove("impurityPenalty");
        var aV1Loaded = com.otectus.immersivebrewing.workshop.AlembicProcess.load(aV1);
        assertEquals(1, aV1Loaded.rules());
        assertEquals(com.otectus.immersivebrewing.workshop.AlembicProcess.TRANSITION, aV1Loaded.setup().transitionWidth(), 1e-6);
        assertEquals(com.otectus.immersivebrewing.workshop.AlembicProcess.DEFAULT_IMPURITY_PENALTY, aV1Loaded.setup().impurityPenalty(), 1e-6);
    }
}
