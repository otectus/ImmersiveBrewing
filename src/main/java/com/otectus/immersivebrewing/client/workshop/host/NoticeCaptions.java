package com.otectus.immersivebrewing.client.workshop.host;

import com.otectus.immersivebrewing.client.StationNotices;
import com.otectus.immersivebrewing.integration.diegesis.BrewingStations;
import com.pockyl.diegesis.api.client.StationBehavior;
import com.pockyl.diegesis.api.client.StationView;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;

/**
 * Brewing's station messages at other mods' Diegesis stations (ADR-6), added beside every station's own behaviour. Such a
 * station hides the HUD while the player works there, and Brewing's notices with it: a batch that sealed itself across the
 * room, or why a brewing stand that another mod hosts in the world will not brew a potion the Kettle covers. While the notice
 * list is not drawn, the newest notice becomes the station's caption line for as long as it would have stayed; one too wide
 * for that single line is shown in parts, one after the other.
 *
 * <p>At Brewing's own stations the HUD stays, so nothing is done there. This reads and shows text only: it takes no input,
 * sends nothing and changes nothing at the other mod's station.</p>
 */
final class NoticeCaptions implements StationBehavior {
    /** How long each part of a wide notice stays before the next one, in milliseconds. */
    private static final long PART_MS = 2500;
    /** What the library's caption band needs beside its text, and the narrowest line worth splitting to, in GUI pixels. */
    private static final int BAND = 16, NARROWEST = 80;

    private final boolean own;
    /** The words on show here, since when, and which part of them until when. */
    private String words = "";
    private long since;
    private int part;
    private long until;

    NoticeCaptions(StationView view) {
        own = BrewingStations.kindOf(view.type().id()) != null;
    }

    @Override
    public void tick(StationView view) {
        if (own || !view.isFocused()) return;
        StationNotices.Latest notice = StationNotices.unseen();
        if (notice == null) {
            words = "";
            return;
        }
        long now = Util.getMillis();
        Component line = notice.failure() ? Component.literal("⚠ ").append(notice.text()) : notice.text();
        if (!words.equals(line.getString())) {
            words = line.getString();
            since = now;
            part = -1;
        }
        List<Component> parts = parts(line);
        int next = (int) ((now - since) / PART_MS % parts.size());
        if (next == part && until == notice.untilMs()) return;
        part = next;
        until = notice.untilMs();
        view.showCaption(parts.get(part), Math.max(0.5F, (until - now) / 1000F));
    }

    /** The line, or the parts of it that each fit the screen: a caption is never wrapped by the library. */
    private static List<Component> parts(Component line) {
        Minecraft mc = Minecraft.getInstance();
        int room = Math.max(NARROWEST, mc.getWindow().getGuiScaledWidth() - BAND);
        if (mc.font.width(line) <= room) return List.of(line);
        List<Component> out = new ArrayList<>();
        for (FormattedText text : mc.font.getSplitter().splitLines(line, room, Style.EMPTY)) out.add(Component.literal(text.getString()));
        return out;
    }
}
