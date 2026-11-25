package com.otectus.immersivebrewing.client.guide;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.ClientGuide;
import com.otectus.immersivebrewing.client.screen.NotebookScreen;
import com.otectus.immersivebrewing.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import vazkii.patchouli.api.PatchouliAPI;

/**
 * Opens the Brewer's Notebook's Patchouli reference ({@code immersive_brewing:brewers_notebook}) through Patchouli's public
 * API, for the existing Notebook item (no second guidebook is registered, and the one-time grant is unchanged). The
 * operational workspace ({@link NotebookScreen}) stays reachable from the book's Workspace chapter and its buttons; the
 * {@code notebookClassic} option opens it directly. If Patchouli can not open the book (a broken resource pack), the
 * workspace opens instead, so the Notebook is never a dead item.
 */
public final class NotebookBook {
    public static final ResourceLocation BOOK = ImmersiveBrewing.id("brewers_notebook");
    private static boolean failed;

    /** The item's use (no potion in the other hand): the reference where the player last was, or the workspace. */
    public static void openFromItem() {
        if (ClientConfig.get(ClientConfig.NOTEBOOK_CLASSIC)) {
            Minecraft.getInstance().setScreen(new NotebookScreen());
            return;
        }
        // A player whose last 1.2 tab was a workspace page lands on that chapter (its button opens the live page).
        String last = ClientGuide.lastTab();
        if (!last.isEmpty() && !"start".equalsIgnoreCase(last)) openEntry(NotebookTopics.forTab(last), 0);
        else openReference();
    }

    public static void openReference() {
        try {
            if (!failed) {
                PatchouliAPI.get().openBookGUI(BOOK);
                return;
            }
        } catch (RuntimeException | LinkageError e) {
            fail(e);
        }
        Minecraft.getInstance().setScreen(new NotebookScreen());
    }

    /** Opens one entry (an id of {@link NotebookTopics} or the outline) at a page. */
    public static void openEntry(String entry, int page) {
        try {
            if (!failed) {
                PatchouliAPI.get().openBookEntry(BOOK, ImmersiveBrewing.id(entry), page);
                return;
            }
        } catch (RuntimeException | LinkageError e) {
            fail(e);
        }
        Minecraft.getInstance().setScreen(new NotebookScreen());
    }

    /** Whether the Patchouli book is the one open now. */
    public static boolean isOpen() {
        try {
            return BOOK.equals(PatchouliAPI.get().getOpenBookGui());
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    private static void fail(Throwable e) {
        if (failed) return;
        failed = true;
        ImmersiveBrewing.LOGGER.error("Immersive Brewing: the Notebook's Patchouli book could not be opened; the workspace opens instead", e);
    }

    private NotebookBook() {}
}
