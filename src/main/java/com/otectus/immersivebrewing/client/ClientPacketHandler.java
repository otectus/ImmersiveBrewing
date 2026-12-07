package com.otectus.immersivebrewing.client;

import net.minecraft.world.item.ItemStack;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.screen.DistillationScreen;
import com.otectus.immersivebrewing.client.screen.KettleBrewScreen;
import com.otectus.immersivebrewing.client.screen.KettlePlanScreen;
import com.otectus.immersivebrewing.client.screen.PreparationScreen;
import com.otectus.immersivebrewing.client.screen.ResultScreen;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.network.packet.BatchPreviewS2C;
import com.otectus.immersivebrewing.network.packet.CatalogSupportS2C;
import com.otectus.immersivebrewing.network.packet.DefinitionsSyncS2C;
import com.otectus.immersivebrewing.network.packet.GuideSyncS2C;
import com.otectus.immersivebrewing.network.packet.OpenPracticeS2C;
import com.otectus.immersivebrewing.network.packet.PlanListS2C;
import com.otectus.immersivebrewing.network.packet.SessionEndS2C;
import com.otectus.immersivebrewing.network.packet.SessionResultS2C;
import com.otectus.immersivebrewing.network.packet.SessionStartS2C;
import com.otectus.immersivebrewing.network.packet.StateSnapshotS2C;
import com.otectus.immersivebrewing.network.packet.StationNoticeS2C;
import com.otectus.immersivebrewing.session.SessionKind;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.FriendlyByteBuf;

import java.io.ByteArrayOutputStream;
import java.lang.ref.WeakReference;

/** Client-side packet handling (reached only through {@code DistExecutor}). */
public final class ClientPacketHandler {
    private static int syncGeneration = -1;
    private static int syncNext;
    private static ByteArrayOutputStream syncBuffer = new ByteArrayOutputStream();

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
        if (msg.index() == 0 || msg.generation() != syncGeneration) {
            syncGeneration = msg.generation();
            syncNext = 0;
            syncBuffer = new ByteArrayOutputStream();
        }
        if (msg.index() != syncNext || msg.count() > DefinitionsSyncS2C.MAX_CHUNKS) {
            ImmersiveBrewing.LOGGER.warn("Immersive Brewing: out-of-order definitions chunk {}/{}; waiting for a fresh sync", msg.index(), msg.count());
            syncNext = -1;
            return;
        }
        syncBuffer.writeBytes(msg.data());
        syncNext++;
        if (syncNext == msg.count()) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(syncBuffer.toByteArray()));
            try {
                BrewingDefinitions.activateClient(BrewingDefinitions.read(buf));
            } catch (RuntimeException e) {
                ImmersiveBrewing.LOGGER.error("Immersive Brewing: could not read the synced brewing data", e);
            } finally {
                buf.release();
            }
            syncBuffer = new ByteArrayOutputStream();
        }
    }

    static void resetDefinitions() {
        ServerCatalog.reset();
        syncGeneration = -1;
        syncNext = 0;
        syncBuffer = new ByteArrayOutputStream();
    }

    /** The screen the planner was asked for from, until it opens (a screen that is gone can not be where the player still is). */
    private static WeakReference<Screen> plannerAskedFrom = new WeakReference<>(null);

    /** The player asked for the planner on this screen (the drawer's button, the book of a working view). */
    public static void batchPreview(BatchPreviewS2C msg) {
        if (Minecraft.getInstance().screen instanceof KettlePlanScreen screen) screen.preview(msg);
    }

    public static void catalogSupport(CatalogSupportS2C msg) {
        ServerCatalog.accept(msg);
    }

    public static void plannerAsked() {
        plannerAskedFrom = new WeakReference<>(Minecraft.getInstance().screen);
    }

    /**
     * A search's results: the server sends them in parts while it searches. They open the planner only for a player who asked for it
     * and is still where they asked; parts that come later go to the planner that is open, or that another screen stands over, and
     * never open one that was closed meanwhile. A route chosen elsewhere (a favourite, a recipe page) always opens it.
     */
    public static void planList(PlanListS2C msg) {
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

    /** A practice setup from the server: run it locally at an idle station of its kind (handoff 10). */
    public static void practice(OpenPracticeS2C msg) {
        com.otectus.immersivebrewing.client.workshop.PracticeBench.request(msg.kind(), msg.practice());
    }

    /** Asks the server for the default practice setup of a station kind (Notebook buttons). */
    public static void practice(SessionKind kind) {
        com.otectus.immersivebrewing.network.ModNetwork.sendToServer(new com.otectus.immersivebrewing.network.packet.NotebookPrefsC2S(
                com.otectus.immersivebrewing.network.packet.NotebookPrefsC2S.Action.PRACTICE_KIND, "", ItemStack.EMPTY, kind.ordinal()));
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
