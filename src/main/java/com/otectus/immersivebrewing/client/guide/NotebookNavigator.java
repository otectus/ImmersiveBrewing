package com.otectus.immersivebrewing.client.guide;

import com.otectus.immersivebrewing.client.StationNotices;
import com.otectus.immersivebrewing.client.workshop.ClientWorkshop;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Reading the Notebook from a working view, and watching a demonstration (handoff 9.5, 10.1).
 *
 * <p>{@link #readAt}: the player's own input is neutralized first (tools put down, a carried bottle or dose returned: their own
 * part claims are released through the normal release path), then the entry for the station opens over the view. With the
 * cinematic host the camera stays on the station (the book is a registered child screen); with the native host the view's
 * framing is kept the same way. Nobody else's work pauses or seals; the batch follows its own attendance rules, and a reader
 * standing by is still near. With {@code seal}, the existing seal action is sent first, through the same validated intent the
 * Seal key sends.</p>
 *
 * <p>Closing the book returns to the station only after the server re-validates the view (a FOCUS intent: station, job and
 * view epoch), and nothing resumes by itself: tools stay down. If the station was removed, the player walked off or changed
 * dimension meanwhile, the view has already ended and the book simply closes.</p>
 *
 * <p>{@link #watch}: a demonstration is not a child screen of a working view. Watching one from a book opened at a station
 * leaves the working view first (as Escape would), then opens the lesson; the batch is unaffected.</p>
 */
public final class NotebookNavigator {
    @Nullable
    private static BlockPos readingAt;

    /** Opens the Notebook's entry for the station being worked at; {@code seal} seals the batch first. */
    public static void readAt(BlockPos pos, WorkshopKind kind, boolean running, boolean sealed, boolean seal, int sealPart) {
        Minecraft mc = Minecraft.getInstance();
        ClientWorkshop.putDown();
        ClientWorkshop.dropCarry();
        ClientWorkshop.setWorking(false);
        if (seal) ClientWorkshop.send(sealPart, com.otectus.immersivebrewing.workshop.WorkshopAction.SEAL, 0, false);
        else if (running) StationNotices.show(Component.translatable("notebook.immersive_brewing.read.working",
                mc.level == null ? Component.empty() : mc.level.getBlockState(pos).getBlock().getName()), false);
        readingAt = pos.immutable();
        ClientWorkshop.readOver(pos, kind);
        com.otectus.immersivebrewing.client.workshop.host.WorkshopHosts.readingOver();
        NotebookBook.openEntry(NotebookTopics.station(kind, running && !seal, sealed || seal), 0);
    }

    /** Back at the station after reading (the view was validated again). */
    public static void returned(BlockPos pos) {
        if (readingAt != null && readingAt.equals(pos)) {
            readingAt = null;
            StationNotices.show(Component.translatable("notebook.immersive_brewing.read.returned"), false);
        }
    }

    /** Opens a demonstration, leaving a working view the book was opened over first. */
    public static void watch(Lessons lesson) {
        if (ClientWorkshop.returning()) ClientWorkshop.abandonReturn();
        readingAt = null;
        LessonLauncher.open(lesson);
    }

    public static void reset() {
        readingAt = null;
    }

    private NotebookNavigator() {}
}
