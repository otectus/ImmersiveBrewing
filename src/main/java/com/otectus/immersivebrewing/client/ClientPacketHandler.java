package com.otectus.immersivebrewing.client;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.screen.DistillationScreen;
import com.otectus.immersivebrewing.client.screen.KettleBrewScreen;
import com.otectus.immersivebrewing.client.screen.KettlePlanScreen;
import com.otectus.immersivebrewing.client.screen.PreparationScreen;
import com.otectus.immersivebrewing.client.screen.ResultScreen;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.CatalogSupportS2C;
import com.otectus.immersivebrewing.network.packet.DefinitionsSyncS2C;
import com.otectus.immersivebrewing.network.packet.GuideSyncS2C;
import com.otectus.immersivebrewing.network.packet.OpenPracticeS2C;
import com.otectus.immersivebrewing.network.packet.PlanListS2C;
import com.otectus.immersivebrewing.network.packet.RequestDefinitionsC2S;
import com.otectus.immersivebrewing.network.packet.SessionEndS2C;
import com.otectus.immersivebrewing.network.packet.SessionResultS2C;
import com.otectus.immersivebrewing.network.packet.SessionStartS2C;
import com.otectus.immersivebrewing.network.packet.StateSnapshotS2C;
import com.otectus.immersivebrewing.network.packet.StationNoticeS2C;
import com.otectus.immersivebrewing.potion.EffectPolicies;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.session.SessionKind;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.LongConsumer;

/** Client-side packet handling (reached only through {@code DistExecutor}). */
public final class ClientPacketHandler {
    public static final int ASSEMBLY_TIMEOUT_TICKS = 200;

    /**
     * Pure, testable state machine for atomic pair assembly of {@link DefinitionsSyncS2C} + {@link CatalogSupportS2C}
     * (1.5.0 §4.6 step 5). Keeps at most one in-progress candidate alongside the previous committed pair, validates
     * strict adjacent indices, fixed counts, exact byte totals, no unread trailing bytes, and 200-tick timeout/retry.
     */
    public static final class SyncAssembler {
        public interface CommitSink {
            void commit(long epoch, EffectivePolicy policy, BrewingDefinitions defs,
                        int indexGeneration, boolean arrowConflict, Map<ResourceLocation, PlanIndex.Entry> catalog);
        }

        private static final class Candidate {
            final long epoch;
            boolean defStarted;
            int defGeneration = -1;
            int expectedIndexGen = -1;
            int expectedDefChunks;
            int nextDefChunk;
            int expectedDefBytes;
            final ByteArrayOutputStream defBytes = new ByteArrayOutputStream();
            boolean defsDone;
            @Nullable EffectivePolicy policy;
            @Nullable BrewingDefinitions defs;

            boolean catalogStarted;
            int catalogDefGen = -1;
            int catalogIndexGen = -1;
            int expectedCatalogPages;
            int nextCatalogPage;
            boolean arrowConflict;
            final Map<ResourceLocation, PlanIndex.Entry> catalog = new LinkedHashMap<>();
            boolean catalogDone;

            int ageTicks;

            Candidate(long epoch) {
                this.epoch = epoch;
            }
        }

        private long committedEpoch;
        @Nullable
        private Candidate pending;
        private boolean retryRequested;
        private int retryWaitTicks;
        private boolean syncFailed;

        public long committedEpoch() {
            return committedEpoch;
        }

        public boolean hasPending() {
            return pending != null;
        }

        public boolean syncBlocked() {
            return syncFailed;
        }

        public boolean retryRequested() {
            return retryRequested;
        }

        public void reset() {
            committedEpoch = 0L;
            pending = null;
            retryRequested = false;
            retryWaitTicks = 0;
            syncFailed = false;
        }

        public boolean acceptDefinitions(DefinitionsSyncS2C msg, CommitSink sink) {
            if (msg.syncEpoch() <= 0L || msg.syncEpoch() < committedEpoch) {
                return false;
            }
            if (msg.index() == 0) {
                if (msg.policyVersion() != EffectivePolicy.POLICY_VERSION
                        || msg.totalDefinitionBytes() < 1
                        || msg.totalDefinitionBytes() > DefinitionsSyncS2C.MAX_TOTAL_BYTES) {
                    return false;
                }
                if (pending == null || pending.epoch < msg.syncEpoch()) {
                    pending = new Candidate(msg.syncEpoch());
                } else if (pending.epoch > msg.syncEpoch()) {
                    return false;
                } else if (pending.defStarted) {
                    // Duplicate chunk 0 for the same epoch: reject and discard incomplete candidate.
                    pending = null;
                    return false;
                }
                pending.defStarted = true;
                pending.defGeneration = msg.generation();
                pending.expectedIndexGen = msg.expectedIndexGeneration();
                pending.expectedDefChunks = msg.count();
                pending.expectedDefBytes = msg.totalDefinitionBytes();
                pending.nextDefChunk = 0;
                pending.ageTicks = 0;
            } else {
                if (pending == null || !pending.defStarted
                        || pending.epoch != msg.syncEpoch()
                        || pending.defGeneration != msg.generation()
                        || pending.expectedDefChunks != msg.count()
                        || msg.index() != pending.nextDefChunk) {
                    if (pending != null && pending.epoch == msg.syncEpoch()) {
                        pending = null;
                    }
                    return false;
                }
                pending.ageTicks = 0;
            }

            if (pending.defBytes.size() + msg.data().length > pending.expectedDefBytes) {
                pending = null;
                return false;
            }
            pending.defBytes.writeBytes(msg.data());
            pending.nextDefChunk++;

            if (pending.nextDefChunk == pending.expectedDefChunks) {
                if (pending.defBytes.size() != pending.expectedDefBytes) {
                    pending = null;
                    return false;
                }
                FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(pending.defBytes.toByteArray()));
                try {
                    EffectivePolicy pol = EffectivePolicy.read(buf);
                    BrewingDefinitions defs = BrewingDefinitions.read(buf);
                    if (defs.generation() != pending.defGeneration || buf.readableBytes() != 0) {
                        pending = null;
                        return false;
                    }
                    pending.policy = pol;
                    pending.defs = defs;
                    pending.defsDone = true;
                } catch (RuntimeException e) {
                    ImmersiveBrewing.LOGGER.error("Immersive Brewing: could not decode synced policy/definitions", e);
                    pending = null;
                    return false;
                } finally {
                    buf.release();
                }
            }
            return tryCommit(sink);
        }

        public boolean acceptCatalog(CatalogSupportS2C msg, CommitSink sink) {
            if (msg.syncEpoch() <= 0L || msg.syncEpoch() < committedEpoch) {
                return false;
            }
            if (msg.page() == 0) {
                if (pending == null || pending.epoch < msg.syncEpoch()) {
                    pending = new Candidate(msg.syncEpoch());
                } else if (pending.epoch > msg.syncEpoch()) {
                    return false;
                } else if (pending.catalogStarted) {
                    pending = null;
                    return false;
                }
                pending.catalogStarted = true;
                pending.catalogDefGen = msg.definitionGeneration();
                pending.catalogIndexGen = msg.generation();
                pending.expectedCatalogPages = msg.pages();
                pending.arrowConflict = msg.arrowConflict();
                pending.nextCatalogPage = 0;
                pending.ageTicks = 0;
            } else {
                if (pending == null || !pending.catalogStarted
                        || pending.epoch != msg.syncEpoch()
                        || pending.catalogDefGen != msg.definitionGeneration()
                        || pending.catalogIndexGen != msg.generation()
                        || pending.expectedCatalogPages != msg.pages()
                        || msg.page() != pending.nextCatalogPage) {
                    if (pending != null && pending.epoch == msg.syncEpoch()) {
                        pending = null;
                    }
                    return false;
                }
                pending.ageTicks = 0;
            }

            for (PlanIndex.Entry e : msg.entries()) {
                pending.catalog.put(e.recipe(), e);
            }
            pending.nextCatalogPage++;
            if (pending.nextCatalogPage == pending.expectedCatalogPages) {
                pending.catalogDone = true;
            }
            return tryCommit(sink);
        }

        private boolean tryCommit(CommitSink sink) {
            if (pending == null || !pending.defsDone || !pending.catalogDone) return false;
            if (pending.catalogDefGen != pending.defGeneration || pending.catalogIndexGen != pending.expectedIndexGen) {
                ImmersiveBrewing.LOGGER.warn("Immersive Brewing: definitions/catalog generation mismatch for epoch {}; discarding candidate",
                        pending.epoch);
                pending = null;
                return false;
            }
            Candidate ready = pending;
            pending = null;
            committedEpoch = ready.epoch;
            retryRequested = false;
            retryWaitTicks = 0;
            syncFailed = false;
            sink.commit(ready.epoch, ready.policy, ready.defs, ready.catalogIndexGen, ready.arrowConflict, ready.catalog);
            return true;
        }

        /**
         * Advances client assembly timeout clocks by one tick. Issues at most one retry request after
         * {@link #ASSEMBLY_TIMEOUT_TICKS}; a second timeout marks sync as failed and disables stale starts.
         */
        public void tick(LongConsumer sendRetry, BiConsumer<String, Boolean> notify) {
            if (pending != null) {
                pending.ageTicks++;
                if (pending.ageTicks >= ASSEMBLY_TIMEOUT_TICKS) {
                    pending = null;
                    if (!retryRequested) {
                        retryRequested = true;
                        retryWaitTicks = 0;
                        sendRetry.accept(committedEpoch);
                        notify.accept("notice.immersive_brewing.sync_retry", false);
                    } else {
                        syncFailed = true;
                        notify.accept("notice.immersive_brewing.sync_failed", true);
                    }
                }
            } else if (retryRequested && !syncFailed) {
                retryWaitTicks++;
                if (retryWaitTicks >= ASSEMBLY_TIMEOUT_TICKS) {
                    syncFailed = true;
                    notify.accept("notice.immersive_brewing.sync_failed", true);
                }
            }
        }
    }

    /**
     * Correlates {@link OpenPracticeS2C} replies against client-issued request IDs and the committed sync pair
     * (§4.3). Rejects replies while policy/definitions/catalog sync is incomplete or blocked, requires exact epoch
     * match, consumes each requested reply at most once, ignores late replies after cancellation or superseding
     * requests, and permits operator commands ({@code request == 0}) only when sync is committed and current.
     */
    public static final class PracticeCorrelator {
        private int nextRequestId;
        private int expectedRequest;

        public int issueRequest() {
            nextRequestId = nextRequestId >= Integer.MAX_VALUE - 1 ? 1 : nextRequestId + 1;
            expectedRequest = nextRequestId;
            return expectedRequest;
        }

        public int expectedRequest() {
            return expectedRequest;
        }

        public void clearExpected() {
            expectedRequest = 0;
        }

        public void reset() {
            expectedRequest = 0;
        }

        public boolean accept(OpenPracticeS2C msg, SyncAssembler assembler) {
            if (msg == null || assembler == null) return false;
            if (assembler.hasPending() || assembler.syncBlocked()) return false;
            long committed = assembler.committedEpoch();
            if (msg.syncEpoch() != committed && (msg.syncEpoch() > 0L || committed > 0L)) {
                return false;
            }
            if (msg.request() > 0) {
                if (expectedRequest <= 0 || msg.request() != expectedRequest) {
                    return false;
                }
                expectedRequest = 0;
                return true;
            }
            expectedRequest = 0;
            return true;
        }
    }

    private static final SyncAssembler ASSEMBLER = new SyncAssembler();
    private static final PracticeCorrelator PRACTICE_CORRELATOR = new PracticeCorrelator();
    private static final PlanListS2C.FragmentAssembler PLAN_ASSEMBLER = new PlanListS2C.FragmentAssembler();
    private static int clientRequestSeq;
    public static volatile Runnable syncCommitted = () -> {};

    public static int nextClientRequestId() {
        clientRequestSeq = clientRequestSeq >= Integer.MAX_VALUE - 1 ? 1 : clientRequestSeq + 1;
        return clientRequestSeq;
    }

    private static void commitClientPair(
            long epoch,
            EffectivePolicy policy,
            BrewingDefinitions defs,
            int indexGeneration,
            boolean arrowConflict,
            Map<ResourceLocation, PlanIndex.Entry> catalog) {
        EffectivePolicy.activateClient(epoch, policy);
        BrewingDefinitions.activateClientQuiet(defs);
        ServerCatalog.commitQuiet(epoch, indexGeneration, arrowConflict, catalog);
        EffectPolicies.invalidate();
        // Clear any stale planner selection / notify viewers once on the client thread.
        notifySyncListeners();
    }

    private static void notifySyncListeners() {
        syncCommitted.run();
        BrewingDefinitions.clientChanged.run();
        ServerCatalog.changed.run();
    }

    public static boolean syncBlocked() {
        return ASSEMBLER.syncBlocked();
    }

    public static long committedSyncEpoch() {
        return ASSEMBLER.committedEpoch();
    }

    public static void sessionStart(SessionStartS2C msg) {
        ClientSession session = ClientSession.start(msg.sessionId(), msg.kind(), msg.pos(), msg.params(), msg.state(), msg.countInTicks(),
                msg.resumed(), msg.display());
        open(session);
    }

    /** Opens the game screen for a session (productive or practice). */
    public static void open(ClientSession session) {
        Screen screen = switch (session.kind) {
            case BREWING -> new KettleBrewScreen(session);
            case PREPARATION -> new PreparationScreen(session);
            case DISTILLATION -> new DistillationScreen(session);
        };
        Minecraft.getInstance().setScreen(screen);
    }

    public static void snapshot(StateSnapshotS2C msg) {
        ClientSession session = ClientSession.active();
        if (session != null && session.id.equals(msg.sessionId())) session.reconcile(msg.step(), msg.state());
    }

    public static void sessionEnd(SessionEndS2C msg) {
        ClientSession session = ClientSession.active();
        if (session != null && session.id.equals(msg.sessionId())) {
            boolean screenOpen = Minecraft.getInstance().screen instanceof com.otectus.immersivebrewing.client.screen.GameScreen;
            session.end(msg.reason(), msg.sealed());
            if (!screenOpen) ClientSession.clear();
        }
    }

    public static void result(SessionResultS2C msg) {
        ClientSession session = ClientSession.active();
        if (session != null && session.id.equals(msg.sessionId())) {
            session.finish(msg.result());
            if (!(Minecraft.getInstance().screen instanceof com.otectus.immersivebrewing.client.screen.GameScreen)) {
                Minecraft.getInstance().setScreen(new ResultScreen(session));
            }
        }
    }

    public static void notice(StationNoticeS2C msg) {
        StationNotices.show(msg.message(), msg.failure());
    }

    public static void definitions(DefinitionsSyncS2C msg) {
        ASSEMBLER.acceptDefinitions(msg, ClientPacketHandler::commitClientPair);
    }

    public static void catalogSupport(CatalogSupportS2C msg) {
        ASSEMBLER.acceptCatalog(msg, ClientPacketHandler::commitClientPair);
    }

    public static void tickSync() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.getConnection() == null) return;
        ASSEMBLER.tick(
                epoch -> ModNetwork.sendToServer(new RequestDefinitionsC2S(epoch)),
                (key, failure) -> StationNotices.show(Component.translatable(key), failure));
    }

    public static void resetDefinitions() {
        ASSEMBLER.reset();
        PRACTICE_CORRELATOR.reset();
        PLAN_ASSEMBLER.reset();
        EffectivePolicy.resetClient();
        BrewingDefinitions.resetClientQuiet();
        ServerCatalog.reset();
        EffectPolicies.invalidate();
        plannerAskedFrom.clear();
        notifySyncListeners();
    }

    public static void rackPreview(com.otectus.immersivebrewing.network.packet.RackPreviewS2C msg) {
        if (Minecraft.getInstance().screen instanceof com.otectus.immersivebrewing.client.screen.ApothecaryRackScreen screen) {
            screen.acceptPreview(msg);
        }
    }

    /** The screen the planner was asked for from, until it opens (a screen that is gone can not be where the player still is). */
    private static WeakReference<Screen> plannerAskedFrom = new WeakReference<>(null);

    /** The player asked for the planner on this screen (the drawer's button, the book of a working view). */
    public static void plannerAsked() {
        plannerAskedFrom = new WeakReference<>(Minecraft.getInstance().screen);
    }

    /**
     * A search's results: the server sends them in parts while it searches (and large pages arrive as ordered
     * fragments assembled by {@link PlanListS2C.FragmentAssembler}).
     */
    public static void planList(PlanListS2C part) {
        PlanListS2C msg = PLAN_ASSEMBLER.accept(part);
        if (msg == null) return;
        Screen current = Minecraft.getInstance().screen;
        if (current instanceof KettlePlanScreen plans) {
            plans.accept(msg);
            return;
        }
        boolean asked = current != null && current == plannerAskedFrom.get();
        boolean overView = current instanceof com.otectus.immersivebrewing.client.workshop.WorkshopScreen;
        if (!asked && msg.request() != PlanListS2C.SELECTED_ROUTE) {
            if (current != null && !overView) KettlePlanScreen.update(msg);
            return;
        }
        plannerAskedFrom.clear();
        // Over a working view there is no screen to go back to: the view itself returns, validated again (ClientWorkshop).
        if (overView) com.otectus.immersivebrewing.client.workshop.ClientWorkshop.returnToCurrent();
        Minecraft.getInstance().setScreen(new KettlePlanScreen(overView ? null : current, msg));
    }

    public static void guide(GuideSyncS2C msg) {
        ClientGuide.set(msg.guide());
    }

    public static boolean isPracticeSyncReady(long expectedEpoch) {
        if (ASSEMBLER.hasPending() || ASSEMBLER.syncBlocked()) return false;
        long committed = ASSEMBLER.committedEpoch();
        return expectedEpoch == committed || (expectedEpoch == 0L && committed == 0L);
    }

    public static void cancelPendingPracticeRequest() {
        PRACTICE_CORRELATOR.clearExpected();
    }

    public static void requestPractice(com.otectus.immersivebrewing.network.packet.NotebookPrefsC2S.Action action,
                                       String key, ItemStack display, int value) {
        if (ASSEMBLER.hasPending() || ASSEMBLER.syncBlocked()) {
            StationNotices.show(Component.translatable("notice.immersive_brewing.practice_unavailable"), true);
            return;
        }
        boolean assist = com.otectus.immersivebrewing.config.ClientConfig.get(com.otectus.immersivebrewing.config.ClientConfig.REQUEST_ASSIST);
        int timeOff = assist ? (int) Math.round(Math.max(0.0, Math.min(0.50,
                com.otectus.immersivebrewing.config.ClientConfig.get(com.otectus.immersivebrewing.config.ClientConfig.ASSIST_TIME) - 1.0)) * 100.0) : 0;
        int bandOff = assist ? (int) Math.round(Math.max(0.0, Math.min(0.25,
                com.otectus.immersivebrewing.config.ClientConfig.get(com.otectus.immersivebrewing.config.ClientConfig.ASSIST_BAND) - 1.0)) * 100.0) : 0;
        int reqId = PRACTICE_CORRELATOR.issueRequest();
        ModNetwork.sendToServer(new com.otectus.immersivebrewing.network.packet.NotebookPrefsC2S(
                action, key, display, value, reqId, timeOff, bandOff));
    }

    /** A practice setup from the server: run it locally at an idle station of its kind (handoff 10). */
    public static void practice(OpenPracticeS2C msg) {
        if (!PRACTICE_CORRELATOR.accept(msg, ASSEMBLER)) return;
        com.otectus.immersivebrewing.client.workshop.PracticeBench.request(msg.kind(), msg.practice(), msg.syncEpoch(), msg.request());
    }

    /** Asks the server for the default practice setup of a station kind (Notebook buttons). */
    public static void practice(SessionKind kind) {
        requestPractice(com.otectus.immersivebrewing.network.packet.NotebookPrefsC2S.Action.PRACTICE_KIND,
                "", ItemStack.EMPTY, kind.ordinal());
    }

    /** The guided lessons now replay the first-use demonstrations in a kettle practice. */
    public static void guidedPractice() {
        var config = com.otectus.immersivebrewing.config.ClientConfig.TUTORIAL_STAGE;
        if (com.otectus.immersivebrewing.config.ClientConfig.SPEC.isLoaded()) {
            config.set(0);
            com.otectus.immersivebrewing.config.ClientConfig.SPEC.save();
        }
        practice(SessionKind.BREWING);
    }

    private ClientPacketHandler() {}
}
