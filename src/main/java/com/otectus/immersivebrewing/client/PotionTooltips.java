package com.otectus.immersivebrewing.client;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.potion.EffectPolicies;
import com.otectus.immersivebrewing.potion.Grade;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.potion.QualityMath;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Graded potion tooltips (spec 10, 12.2: the tooltip describes what consumption actually does). The vanilla effect lines
 * are regenerated from the effective effects with the item's own duration factor and replaced in place; the grade
 * prefixes the name; scores, purification, brewer, label and note follow. Unlabelled base names stay visible.
 */
@EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class PotionTooltips {
    /** One truthful result-screen line; detailed effect policy remains in the tooltip. */
    public static Component boundedBenefitSummary(ItemStack stack, BrewingMetadata meta) {
        if (!PotionContentsService.effectsSupported(stack)) return Component.translatable("tooltip.immersive_brewing.metadata_only");
        if (meta.quality() == QualityMath.BASELINE) return Component.translatable("tooltip.immersive_brewing.quality.exact_baseline");
        return Component.translatable(meta.quality() > QualityMath.BASELINE
                ? "tooltip.immersive_brewing.quality.policy_unchanged" : "tooltip.immersive_brewing.quality.standard_band", meta.quality());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (BrewingMetadata.hasUnreadableCompound(stack)) {
            event.getToolTip().add(Component.translatable("tooltip.immersive_brewing.newer").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        Optional<BrewingMetadata> found = BrewingMetadata.read(stack);
        if (found.isEmpty()) return;
        BrewingMetadata meta = found.get();
        List<Component> tooltip = event.getToolTip();
        if (PotionContentsService.effectsSupported(stack)) replaceEffectLines(stack, tooltip, event.getContext().tickRate());
        Grade grade = meta.grade();
        if (!tooltip.isEmpty() && !stack.has(DataComponents.CUSTOM_NAME)) {
            MutableComponent name = Component.translatable("tooltip.immersive_brewing.graded_name", Component.translatable(grade.key()), tooltip.get(0));
            tooltip.set(0, name.withStyle(tooltip.get(0).getStyle()));
        }
        tooltip.add(Component.literal(grade.symbol() + " ").append(Component.translatable("tooltip.immersive_brewing.quality", meta.quality(),
                Component.translatable(grade.key()))).withStyle(s -> s.withColor(grade.color())));
        addBenefitExplanation(stack, meta, tooltip);
        if (!Screen.hasShiftDown()) {
            tooltip.add(Component.translatable("tooltip.immersive_brewing.details_hint").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        tooltip.add(Component.translatable("tooltip.immersive_brewing.scores", meta.extraction(), meta.control()).withStyle(ChatFormatting.GRAY));
        if (!PotionContentsService.effectsSupported(stack)) {
            tooltip.add(Component.translatable("tooltip.immersive_brewing.metadata_only").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (meta.purified()) {
            tooltip.add((meta.refinerName() != null ? Component.translatable("tooltip.immersive_brewing.refined_by", meta.refinerName())
                    : Component.translatable("tooltip.immersive_brewing.purified")).withStyle(ChatFormatting.AQUA));
        }
        if (PotionContentsService.effectsSupported(stack)) {
            boolean polReady = EffectivePolicy.clientReady();
            var pol = polReady ? EffectivePolicy.client() : null;
            boolean allowPurify = pol != null ? pol.allowPurification()
                    : ServerConfig.get(ServerConfig.ALLOW_PURIFICATION);
            int cap = pol != null ? pol.purificationQualityCap()
                    : ServerConfig.get(ServerConfig.PURIFICATION_QUALITY_CAP);
            int maxAttempts = pol != null ? pol.maxPurificationsPerLineage()
                    : ServerConfig.get(ServerConfig.MAX_PURIFICATIONS_PER_LINEAGE);
            if (allowPurify && maxAttempts > 0) {
                int remaining = Math.max(0, maxAttempts - meta.purifications());
                tooltip.add(Component.translatable("screen.immersive_brewing.alembic.attempt", remaining)
                        .append(Component.literal(" (Q≤" + cap + ")"))
                        .withStyle(ChatFormatting.DARK_AQUA));
            }
        }
        if (meta.brewerName() != null) tooltip.add(Component.translatable("tooltip.immersive_brewing.brewed_by", meta.brewerName()).withStyle(ChatFormatting.GRAY));
        if (meta.label() != null) tooltip.add(Component.literal("“" + meta.label() + "”").withStyle(ChatFormatting.ITALIC, ChatFormatting.GOLD));
        if (meta.note() != null) tooltip.add(Component.literal(meta.note()).withStyle(ChatFormatting.DARK_GRAY));
    }

    /** Uses the same resolved effect instances shown above, so comparisons include policy bounds and integer rounding. */
    private static void addBenefitExplanation(ItemStack stack, BrewingMetadata meta, List<Component> tooltip) {
        BrewingDefinitions defs = BrewingDefinitions.client();
        if (!PotionContentsService.effectsSupported(stack)) {
            tooltip.add(Component.translatable("tooltip.immersive_brewing.quality.unsupported_item").withStyle(ChatFormatting.DARK_GRAY));
            addGradeContext(meta, tooltip);
            return;
        }
        ItemStack ordinary = stack.copy();
        BrewingMetadata.write(ordinary, meta.withScores(meta.extraction(), meta.control(), QualityMath.BASELINE));
        List<MobEffectInstance> actual = PotionContentsService.effectiveEffects(stack, defs);
        List<MobEffectInstance> baseline = PotionContentsService.effectiveEffects(ordinary, defs);
        float delivery = stack.is(Items.TIPPED_ARROW) ? 0.125F : stack.is(Items.LINGERING_POTION) ? 0.25F : 1.0F;
        int changed = 0;
        for (int i = 0; i < Math.min(actual.size(), baseline.size()) && changed < 3; i++) {
            MobEffectInstance resolved = actual.get(i);
            MobEffectInstance normal = baseline.get(i);
            if (resolved.getEffect() != normal.getEffect() || resolved.isInfiniteDuration() || normal.isInfiniteDuration()) continue;
            int delta = (int) Math.floor(resolved.getDuration() * delivery) - (int) Math.floor(normal.getDuration() * delivery);
            if (delta == 0) continue;
            String seconds = String.format(Locale.ROOT, "%+.1f", delta / 20.0);
            tooltip.add(Component.translatable("tooltip.immersive_brewing.quality.duration_delta", seconds,
                    Component.translatable(resolved.getDescriptionId())).withStyle(delta > 0 ? ChatFormatting.GREEN : ChatFormatting.RED));
            changed++;
        }

        var potion = PotionContentsService.potion(stack);
        boolean bundle = potion != null && EffectPolicies.isBundle(potion);
        boolean instant = potion != null && potion.getEffects().stream().anyMatch(e -> e.getEffect().value().isInstantenous());
        boolean custom = !PotionContentsService.customEffects(stack).isEmpty();
        if (bundle) tooltip.add(Component.translatable("tooltip.immersive_brewing.quality.mixed_unchanged").withStyle(ChatFormatting.DARK_GRAY));
        if (instant) tooltip.add(Component.translatable("tooltip.immersive_brewing.quality.instant_unchanged").withStyle(ChatFormatting.DARK_GRAY));
        if (custom) tooltip.add(Component.translatable("tooltip.immersive_brewing.quality.custom_unchanged").withStyle(ChatFormatting.DARK_GRAY));
        if (changed == 0 && !bundle && !instant && potion != null && !potion.getEffects().isEmpty()) {
            tooltip.add(Component.translatable("tooltip.immersive_brewing.quality.policy_unchanged").withStyle(ChatFormatting.DARK_GRAY));
        }

        if (stack.is(Items.POTION) && Minecraft.getInstance().player != null) {
            int ordinaryTicks = ordinary.getUseDuration(Minecraft.getInstance().player);
            int actualTicks = PotionContentsService.effectiveUseTicks(stack, ordinaryTicks);
            if (actualTicks != ordinaryTicks) tooltip.add(Component.translatable("tooltip.immersive_brewing.quality.drink_time",
                    actualTicks, ordinaryTicks).withStyle(actualTicks < ordinaryTicks ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
        addGradeContext(meta, tooltip);
    }

    private static void addGradeContext(BrewingMetadata meta, List<Component> tooltip) {
        if (meta.quality() == QualityMath.BASELINE) {
            tooltip.add(Component.translatable("tooltip.immersive_brewing.quality.exact_baseline").withStyle(ChatFormatting.DARK_GRAY));
        } else if (meta.grade() == Grade.STANDARD) {
            tooltip.add(Component.translatable("tooltip.immersive_brewing.quality.standard_band", meta.quality()).withStyle(ChatFormatting.DARK_GRAY));
        }
        if (meta.extraction() == QualityMath.RAW_EXTRACTION) {
            int rawCeiling = QualityMath.quality(QualityMath.RAW_EXTRACTION, QualityMath.MAX);
            tooltip.add(Component.translatable("tooltip.immersive_brewing.quality.raw_ceiling", rawCeiling).withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static void replaceEffectLines(ItemStack stack, List<Component> tooltip, float tickRate) {
        float factor = stack.is(Items.TIPPED_ARROW) ? 0.125F : stack.is(Items.LINGERING_POTION) ? 0.25F : 1.0F;
        List<Component> vanilla = new ArrayList<>();
        PotionContentsService.contents(stack).addPotionTooltip(vanilla::add, factor, tickRate);
        List<MobEffectInstance> effective = PotionContentsService.effectiveEffects(stack, BrewingDefinitions.client());
        List<Component> resolved = new ArrayList<>();
        PotionContents.addPotionTooltip(effective, resolved::add, factor, tickRate);
        if (vanilla.isEmpty() || vanilla.equals(resolved)) return;
        for (int i = 1; i + vanilla.size() <= tooltip.size(); i++) {
            if (tooltip.subList(i, i + vanilla.size()).equals(vanilla)) {
                for (int j = 0; j < vanilla.size(); j++) tooltip.remove(i);
                tooltip.addAll(i, resolved);
                return;
            }
        }
    }

    private PotionTooltips() {}
}
