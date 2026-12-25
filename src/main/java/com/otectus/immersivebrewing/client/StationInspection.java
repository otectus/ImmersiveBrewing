package com.otectus.immersivebrewing.client;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.block.ApothecaryRackBlock;
import com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationSummary;
import com.otectus.immersivebrewing.client.screen.Ui;
import com.otectus.immersivebrewing.config.ClientConfig;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.List;

/**
 * Uses the engine's occluded reach-limited target; never performs a longer through-wall search.
 * Honors {@link ClientConfig#INSPECTION_MODE} (AUTO suppresses for jade, theoneprobe or wthit; ALWAYS shows under
 * {@link ClientConfig#INSPECTION_HINTS}; OFF always hides) and exposes its occupied bounds for HUD coordination (§6.1).
 */
public final class StationInspection {
    private static int lastTop;
    private static int lastBottom;
    private static int lastLeft;
    private static int lastRight;
    private static long lastFrameMs;

    public static boolean suppressedByOverlayMod() {
        ModList mods = ModList.get();
        return mods != null && (mods.isLoaded("jade") || mods.isLoaded("theoneprobe") || mods.isLoaded("wthit"));
    }

    public static boolean allowedNow() {
        ClientConfig.InspectionMode mode = ClientConfig.get(ClientConfig.INSPECTION_MODE);
        if (mode == ClientConfig.InspectionMode.OFF) return false;
        if (!ClientConfig.get(ClientConfig.INSPECTION_HINTS)) return false;
        return mode == ClientConfig.InspectionMode.ALWAYS || !suppressedByOverlayMod();
    }

    public static int lastBottomY() {
        return Util.getMillis() - lastFrameMs < 200 ? lastBottom : 0;
    }

    public static boolean overlaps(int x, int y, int w, int h) {
        if (Util.getMillis() - lastFrameMs >= 200 || lastBottom <= lastTop) return false;
        return x < lastRight && lastLeft < x + w && y < lastBottom && lastTop < y + h;
    }

    public static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, ImmersiveBrewing.id("station_inspection"), (graphics, deltaTracker) -> {
            lastTop = lastBottom = lastLeft = lastRight = 0;
            int width = graphics.guiWidth();
            int height = graphics.guiHeight();
            var mc = Minecraft.getInstance();
            if (!allowedNow() || mc.screen != null
                    || mc.level == null || mc.player == null || mc.options.hideGui || !(mc.hitResult instanceof BlockHitResult hit)) return;
            var entity = mc.level.getBlockEntity(hit.getBlockPos());
            List<Component> lines;
            if (entity instanceof StationBlockEntity station) {
                lines = StationSummary.lines(station.view());
            } else if (entity instanceof ApothecaryRackBlockEntity rack) {
                int slot = ApothecaryRackBlock.targetSlot(rack.getBlockState(), hit.getBlockPos(), hit);
                var stack = rack.inventory().getStackInSlot(slot);
                lines = List.of(Component.translatable("screen.immersive_brewing.carrier.slot", slot + 1, rack.label(slot)),
                        stack.isEmpty() ? Component.translatable(rack.filter(slot).isEmpty() ? "screen.immersive_brewing.carrier.empty" : "state.immersive_brewing.reserved")
                                : Component.translatable("screen.immersive_brewing.result.made", stack.getCount(), stack.getHoverName()));
            } else {
                return;
            }
            int panelWidth = Math.min(256, width - 32);
            int panelHeight = lines.size() * 12 + 4;
            int y = Math.min(38, Math.max(6, height / 2 - panelHeight - 16));
            int x0 = (width - panelWidth) / 2 - 4;
            int x1 = (width + panelWidth) / 2 + 4;
            int y0 = y - 4;
            int y1 = y + lines.size() * 12;
            lastLeft = x0;
            lastRight = x1;
            lastTop = y0;
            lastBottom = y1;
            lastFrameMs = Util.getMillis();
            graphics.fill(x0, y0, x1, y1, 0xC0101010);
            for (Component line : lines) {
                Ui.fit(graphics, line, (width - panelWidth) / 2, y, panelWidth, 0xFFFFFFFF);
                y += 12;
            }
        });
    }

    private StationInspection() {}
}
