package com.otectus.immersivebrewing.client.journal;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.ClientGuide;
import com.otectus.immersivebrewing.client.ServerCatalog;
import com.otectus.immersivebrewing.client.StationInspection;
import com.otectus.immersivebrewing.client.StationNotices;
import com.otectus.immersivebrewing.client.screen.Ui;
import com.otectus.immersivebrewing.config.ClientConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Minimal outside-the-Notebook reminder from the server-resolved, generation-bound cost snapshot.
 * Coordinates frame space with {@link StationNotices} and {@link StationInspection} in priority order
 * Notices > Inspection > Pinned, collapsing to one line before clipping and keeping hotbar, crosshair and subtitles clear (§6.1).
 */
@EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PinnedChecklistHud {
    private static final int MAX_LINES = 5;
    private static final int ROW_HEIGHT = 18;

    @SubscribeEvent
    public static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, ImmersiveBrewing.id("pinned_checklist"), PinnedChecklistHud::render);
    }

    private static void render(GuiGraphics g, DeltaTracker deltaTracker) {
        int width = g.guiWidth();
        int height = g.guiHeight();
        Minecraft mc = Minecraft.getInstance();
        ClientGuide.Pinned pin = ClientGuide.pinned();
        if (pin == null || mc.level == null || mc.options.hideGui
                || (ClientConfig.get(ClientConfig.PINNED_HUD_HIDE_SCREEN) && mc.screen != null)) return;
        boolean available = ServerCatalog.ready() && pin.generation() == ServerCatalog.generation() && !pin.costs().isEmpty();
        boolean compact = ClientConfig.get(ClientConfig.PINNED_HUD_COMPACT);
        boolean rightSide = ClientConfig.get(ClientConfig.PINNED_HUD_ANCHOR) != ClientConfig.HudAnchor.LEFT;
        int boxW = compact ? 78 : Math.min(150, Math.max(96, width / 4));
        int x = rightSide ? width - boxW - 6 : 6;
        // Reserve space for hotbar/notices at bottom and subtitles on bottom-right when subtitles are enabled.
        boolean subtitles = rightSide && mc.options.showSubtitles().get();
        int safeBottom = Math.min(height - (subtitles ? 90 : 46), StationNotices.reservedTopY(height));
        int safeTop = 6;
        if (StationInspection.overlaps(x, safeTop, boxW, 24)) {
            safeTop = Math.max(safeTop, StationInspection.lastBottomY() + 4);
        }
        int availH = Math.max(0, safeBottom - safeTop);
        if (availH < 18) return;

        int maxLines = available ? Math.min(MAX_LINES, pin.costs().size()) : 0;
        int lines = maxLines;
        boolean collapsed = false;
        while (lines > 0) {
            boolean overflow = available && pin.costs().size() > lines;
            int needed = 20 + lines * ROW_HEIGHT + (overflow ? 11 : 0);
            if (needed <= availH) break;
            lines--;
        }
        if (available && lines == 0 && availH < 32) {
            collapsed = true;
        }
        boolean overflow = !collapsed && available && pin.costs().size() > lines;
        int boxH = collapsed ? 18 : 20 + lines * ROW_HEIGHT + (overflow || !available ? 11 : 0);
        if (boxH > availH) {
            collapsed = true;
            lines = 0;
            boxH = Math.min(18, availH);
        }
        int desiredY = height / 2 - boxH / 2 + ClientConfig.get(ClientConfig.PINNED_HUD_Y_OFFSET);
        int y = Math.max(safeTop, Math.min(safeBottom - boxH, desiredY));
        // Avoid colliding with the center crosshair when the viewport is very narrow.
        if (x < width / 2 + 12 && x + boxW > width / 2 - 12 && y < height / 2 + 12 && y + boxH > height / 2 - 12) {
            y = Math.max(safeTop, Math.min(safeBottom - boxH, safeTop));
        }
        if (StationNotices.overlaps(x, y, boxW, boxH) || StationInspection.overlaps(x, y, boxW, boxH)) {
            collapsed = true;
            lines = 0;
            boxH = 18;
            y = Math.max(safeTop, Math.min(safeBottom - boxH, safeTop));
        }

        g.fill(x, y, x + boxW, y + boxH, 0xB0101010);
        Ui.fit(g, Component.translatable("hud.immersive_brewing.pinned", pin.servings(), pin.output().getHoverName()),
                x + 5, y + 5, boxW - 10, 0xFFFFFFFF);
        if (collapsed) return;
        int row = y + 17;
        if (!available) {
            Ui.fit(g, Component.translatable("hud.immersive_brewing.pinned_unavailable"), x + 5, row, boxW - 10, 0xFFFFAA66);
        } else {
            for (int i = 0; i < lines; i++) {
                ClientGuide.PinCost cost = pin.costs().get(i);
                ItemStack stack = cost.item();
                g.renderItem(stack, x + 4, row);
                Component text = compact ? Component.literal(cost.count() + "×")
                        : Component.literal(cost.count() + "× ").append(stack.getHoverName());
                Ui.fit(g, text, x + 22, row + 4, boxW - 27, 0xFFE0E0E0);
                row += ROW_HEIGHT;
            }
            if (overflow) Ui.fit(g, Component.translatable("hud.immersive_brewing.pinned_more", pin.costs().size() - lines),
                    x + 5, row, boxW - 10, 0xFFFFD27F);
        }
    }

    private PinnedChecklistHud() {}
}
