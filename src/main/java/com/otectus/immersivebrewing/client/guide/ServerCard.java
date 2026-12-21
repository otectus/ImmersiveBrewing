package com.otectus.immersivebrewing.client.guide;

import com.otectus.immersivebrewing.config.ServerConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;
import vazkii.patchouli.api.IComponentRenderContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

/**
 * This server's settings for one topic, read from the server config Forge synced to this client: {@code alembic}
 * (purification and reclamation), {@code attendance} (participant range, station reach), {@code mode} (the brewing stand
 * mode), {@code quality} (durations, drinking time) or {@code mods} (optional potion and sister mods installed here). Reading
 * it never changes a setting.
 */
public class ServerCard extends NotebookCard {
    String topic;
    private transient List<Component> mods = List.of();

    private static final String[][] OPTIONAL = {{"apothecary", "Apothecary"}, {"morepotions", "Potions Potions And More Potions"},
            {"potionsmaster", "PotionsMaster"}, {"rpg_potions", "RPG Potions"}, {"immersive_smithing", "Immersive Smithing"},
            {"immersive_tanning", "Immersive Tanning"}, {"immersive_enchanting", "Immersive Enchanting"},
            {"immersive_enchantment", "Immersive Enchantment"}, {"immersive_jewelry", "Immersive Jewelry"}, {"jei", "JEI"},
            {"jade", "Jade"}};

    @Override
    protected void resolve(UnaryOperator<vazkii.patchouli.api.IVariable> lookup) {
        topic = variable(lookup, topic);
    }

    @Override
    protected void prepare(IComponentRenderContext context) {
        List<Component> found = new ArrayList<>();
        for (String[] mod : OPTIONAL) if (ModList.get().isLoaded(mod[0])) found.add(Component.literal(mod[1]));
        mods = found;
    }

    @Override
    protected void draw(GuiGraphics g, IComponentRenderContext context, float partialTick, int mouseX, int mouseY) {
        boolean polReady = com.otectus.immersivebrewing.config.EffectivePolicy.clientReady();
        var pol = polReady ? com.otectus.immersivebrewing.config.EffectivePolicy.client() : null;
        boolean live = polReady || ServerConfig.SPEC.isLoaded();
        String t = topic == null ? "" : topic;
        int top;
        switch (t) {
            case "alembic" -> {
                top = header(g, context, Component.translatable("book.immersive_brewing.card.alembic"), y);
                top = line(g, context, Component.translatable("book.immersive_brewing.card.alembic.allowed",
                        yesNo(pol != null ? pol.allowPurification() : ServerConfig.get(ServerConfig.ALLOW_PURIFICATION))), top);
                top = line(g, context, Component.translatable("book.immersive_brewing.card.alembic.cap",
                        pol != null ? pol.purificationQualityCap() : ServerConfig.get(ServerConfig.PURIFICATION_QUALITY_CAP)), top);
                top = line(g, context, Component.translatable("book.immersive_brewing.card.alembic.times",
                        pol != null ? pol.maxPurificationsPerLineage() : ServerConfig.get(ServerConfig.MAX_PURIFICATIONS_PER_LINEAGE)), top);
                top = line(g, context, Component.translatable("book.immersive_brewing.card.alembic.reclaim",
                        yesNo(pol != null ? pol.allowReclamation() : ServerConfig.get(ServerConfig.ALLOW_RECLAMATION))), top);
            }
            case "attendance" -> {
                top = header(g, context, Component.translatable("book.immersive_brewing.card.attendance"), y);
                top = line(g, context, Component.translatable("book.immersive_brewing.card.attendance.range",
                        String.format(Locale.ROOT, "%.0f", pol != null ? pol.participantRange() : ServerConfig.get(ServerConfig.PARTICIPANT_RANGE))), top);
                top = line(g, context, Component.translatable("book.immersive_brewing.card.attendance.station",
                        String.format(Locale.ROOT, "%.0f", pol != null ? pol.maxStationDistance() : ServerConfig.get(ServerConfig.MAX_STATION_DISTANCE))), top);
            }
            case "mode" -> {
                top = header(g, context, Component.translatable("book.immersive_brewing.card.mode"), y);
                var mode = pol != null ? pol.brewingMode() : ServerConfig.brewingMode();
                top = line(g, context, Component.translatable("notebook.immersive_brewing.mode." + mode.name().toLowerCase(Locale.ROOT)), top);
                top = line(g, context, Component.translatable("book.immersive_brewing.card.mode.modifiers",
                        yesNo(pol != null ? pol.replaceModifiers() : ServerConfig.get(ServerConfig.REPLACE_MODIFIERS))), top);
            }
            case "quality" -> {
                top = header(g, context, Component.translatable("book.immersive_brewing.card.quality"), y);
                top = line(g, context, Component.translatable("book.immersive_brewing.card.quality.duration",
                        String.format(Locale.ROOT, "%.2f", pol != null ? pol.qualityDurationMin() : ServerConfig.get(ServerConfig.QUALITY_DURATION_MIN)),
                        String.format(Locale.ROOT, "%.2f", pol != null ? pol.qualityDurationMax() : ServerConfig.get(ServerConfig.QUALITY_DURATION_MAX))), top);
                top = line(g, context, Component.translatable("book.immersive_brewing.card.quality.drink",
                        yesNo(pol != null ? pol.qualityAffectsDrinkTime() : ServerConfig.get(ServerConfig.QUALITY_AFFECTS_DRINK_TIME))), top);
            }
            default -> {
                top = header(g, context, Component.translatable("book.immersive_brewing.card.mods"), y);
                if (mods.isEmpty()) top = line(g, context, Component.translatable("book.immersive_brewing.card.mods.none"), top);
                for (Component mod : mods) top = line(g, context, Component.literal("· ").append(mod), top);
                live = true;
            }
        }
        provenance(g, context, live, top + 2);
    }
}
