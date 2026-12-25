package com.otectus.immersivebrewing.client;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.workshop.WorkshopScreen;
import com.otectus.immersivebrewing.config.ClientConfig;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

/**
 * Station messages that stay readable (§6.1: never action-bar only). Up to three recent notices sit above the
 * hotbar, newest lowest, each for the configured time; identical position/reason events coalesce for 20 ticks
 * (1,000 ms), failures are marked, and every distinct notice is narrated. With {@code stationNotices} off, messages go
 * to the action bar.
 */
@EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class StationNotices {
    private static final int MAX_NOTICES = 3;
    private static final int MAX_LINES = 2;
    private static final int FADE_MS = 600;
    private static final long COALESCE_MS = 1000L; // 20 ticks

    private record Notice(Component text, boolean failure, long shownMs, @Nullable BlockPos pos) {}

    private static final Deque<Notice> NOTICES = new ArrayDeque<>();
    /** Bounded accessible history survives visual expiry for the current connection. */
    private static final Deque<Component> HISTORY = new ArrayDeque<>();
    private static int lastTopY = Integer.MAX_VALUE;
    private static int lastLeftX;
    private static int lastRightX;
    private static long lastFrameMs;

    public static void show(Component text, boolean failure) {
        show(null, text, failure);
    }

    public static void show(@Nullable BlockPos pos, Component text, boolean failure) {
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        String plain = text.getString();
        BlockPos keyPos = pos == null ? null : pos.immutable();
        for (Notice existing : NOTICES) {
            if (existing.failure() == failure
                    && Objects.equals(existing.pos(), keyPos)
                    && existing.text().getString().equals(plain)
                    && now - existing.shownMs() < COALESCE_MS) {
                // Coalesce identical (pos, reason) within 20 ticks: refresh visibility without re-stacking or re-narrating.
                NOTICES.remove(existing);
                NOTICES.addLast(new Notice(text, failure, now, keyPos));
                return;
            }
        }
        HISTORY.addLast(text);
        while (HISTORY.size() > 20) HISTORY.removeFirst();
        if (!ClientConfig.get(ClientConfig.STATION_NOTICES)) {
            if (mc != null && mc.gui != null) mc.gui.setOverlayMessage(text, false);
        } else {
            NOTICES.removeIf(n -> n.text().getString().equals(plain));
            NOTICES.addLast(new Notice(text, failure, now, keyPos));
            while (NOTICES.size() > MAX_NOTICES) NOTICES.removeFirst();
        }
        if (mc != null) mc.getNarrator().sayNow(text);
    }

    public static void clear() {
        NOTICES.clear();
        HISTORY.clear();
        lastTopY = Integer.MAX_VALUE;
    }

    public static int count() {
        return NOTICES.size();
    }

    /** Full untruncated messages for related screens/narration; newest last. */
    public static List<Component> history() {
        List<Component> out = new ArrayList<>();
        for (Component notice : HISTORY) out.add(notice);
        return List.copyOf(out);
    }

    /** Keyboard path used by station screens: the narrator receives full text, never the two-line overlay truncation. */
    public static void narrateHistory() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        List<Component> all = history();
        if (all.isEmpty()) {
            mc.getNarrator().sayNow(Component.translatable("notice.immersive_brewing.history_empty"));
            return;
        }
        Component line = Component.empty();
        for (Component message : all) line = line.getString().isEmpty() ? message.copy() : line.copy().append(" ").append(message);
        mc.getNarrator().sayNow(line);
    }

    static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, ImmersiveBrewing.id("station_notices"), StationNotices::render);
    }

    public static boolean visible() {
        long now = Util.getMillis(), life = ClientConfig.get(ClientConfig.NOTICE_SECONDS) * 1000L;
        return NOTICES.stream().anyMatch(notice -> now - notice.shownMs() < life);
    }

    public static boolean overlaps(int x, int y, int w, int h) {
        if (Util.getMillis() - lastFrameMs >= 200 || lastTopY == Integer.MAX_VALUE) return false;
        return x < lastRightX && lastLeftX < x + w && y + h > lastTopY;
    }

    public static int reservedTopY(int screenHeight) {
        if (Util.getMillis() - lastFrameMs >= 200 || lastTopY == Integer.MAX_VALUE) return screenHeight - 48;
        return Math.min(screenHeight - 48, lastTopY - 4);
    }

    private static void render(GuiGraphics g, DeltaTracker deltaTracker) {
        int width = g.guiWidth();
        int height = g.guiHeight();
        lastTopY = Integer.MAX_VALUE;
        lastLeftX = width;
        lastRightX = 0;
        long now = Util.getMillis();
        if (NOTICES.isEmpty()) return;
        long life = ClientConfig.get(ClientConfig.NOTICE_SECONDS) * 1000L;
        NOTICES.removeIf(n -> now - n.shownMs() > life);
        Font font = Minecraft.getInstance().font;
        boolean working = Minecraft.getInstance().screen instanceof WorkshopScreen;
        int y = height - (working ? 62 : 72);
        List<Notice> list = new ArrayList<>(NOTICES);
        for (int i = list.size() - 1; i >= 0; i--) {
            Notice n = list.get(i);
            long age = now - n.shownMs();
            float alpha = Mth.clamp((life - age) / (float) FADE_MS, 0, 1);
            if (alpha <= 0.05F) continue;
            List<FormattedCharSequence> lines = font.split(n.failure() ? Component.literal("⚠ ").append(n.text()) : n.text(), Math.min(320, width - 40));
            int shown = Math.min(MAX_LINES, lines.size());
            for (int l = shown - 1; l >= 0; l--) {
                int w = font.width(lines.get(l));
                int x = (width - w) / 2;
                int a = (int) (alpha * 255) << 24;
                g.fill(x - 3, y - 2, x + w + 3, y + 9, (int) (alpha * 160) << 24);
                g.drawString(font, lines.get(l), x, y, a | (n.failure() ? 0xFF8080 : 0xFFFFFF), false);
                lastTopY = Math.min(lastTopY, y - 2);
                lastLeftX = Math.min(lastLeftX, x - 3);
                lastRightX = Math.max(lastRightX, x + w + 3);
                lastFrameMs = now;
                y -= 11;
            }
            y -= 3;
            if (working) break;
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private StationNotices() {}
}
