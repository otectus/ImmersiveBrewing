package com.otectus.immersivebrewing.blockentity;

import net.minecraft.network.chat.Component;
import java.util.List;

/** Common two-line wording for Jade and the optional vanilla inspection hint (§6.1): state+progress, then one action. */
public final class StationSummary {
    public static List<Component> lines(StationView view) {
        Component stateLine = view.status();
        StationVisual vis = view.visual();
        if (vis.active() && vis.progress() > 0F) {
            int pct = Math.min(100, Math.max(0, Math.round(vis.progress() * 100F)));
            if (!stateLine.getString().contains("%")) {
                stateLine = stateLine.copy().append(" (" + pct + "%)");
            }
        }
        Component action = switch (vis.activity()) {
            case HELP_PAUSED -> Component.translatable("screen.immersive_brewing.help_paused");
            case COUNT_IN, RESUME_COUNT_IN -> Component.translatable("screen.immersive_brewing.count_in", "…");
            case SEALED -> Component.translatable("screen.immersive_brewing.resume");
            case RECOVERY -> Component.translatable(view.recovery() == null ? "recovery.immersive_brewing.unknown" : view.recovery());
            case OUTPUT_READY -> Component.translatable("staging.immersive_brewing.collect");
            default -> view.operation() == null ? Component.translatable("item.immersive_brewing.brewers_notebook")
                    : Component.translatable(view.operation().key());
        };
        return List.of(stateLine, action);
    }
    private StationSummary() {}
}
