package com.otectus.immersivebrewing.potion;

import com.mojang.serialization.Codec;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.api.IEffectQualityHandler;
import com.otectus.immersivebrewing.api.ImmersiveBrewingAPI;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.LingeringPotionItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * The single place that turns canonical potion contents plus brewing metadata into effective contents (spec 12.1).
 *
 * <ul>
 * <li><b>Canonical contents</b> are the stack exactly as the authoritative brewing operation returned it; this service
 * never changes them, never mutates {@link Potion#getEffects()} and never edits {@code DataComponents.POTION_CONTENTS}.</li>
 * <li><b>Effective contents</b> are fresh {@link MobEffectInstance}s: the potion's registered effects with finite
 * durations scaled by quality where an effect policy allows it, followed by exact copies of any custom effects
 * (foreign data, never scaled). Amplifier, ambient, particle and icon flags, hidden effects and NeoForge cures
 * are preserved.</li>
 * </ul>
 */
public final class PotionContentsService {
    /** Entity persistent-data key carrying the metadata of the potion a cloud or arrow came from. */
    public static final String ENTITY_KEY = BrewingMetadata.ROOT;

    /** A copy of the stack without this mod's metadata: the input every brewing query and fingerprint uses. */
    public static ItemStack canonical(ItemStack stack) {
        ItemStack copy = stack.copy();
        BrewingMetadata.strip(copy);
        return copy;
    }

    public static Optional<BrewingMetadata> metadata(ItemStack stack) {
        return BrewingMetadata.read(stack);
    }

    /** Effective quality: the recorded score, or the baseline 50 for ordinary potions (spec 12.3). */
    public static int quality(ItemStack stack) {
        return metadata(stack).map(BrewingMetadata::quality).orElse(QualityMath.BASELINE);
    }

    /**
     * Vanilla potion items whose effect paths this mod hooks. Other potion-like items keep their own behaviour; their
     * quality is metadata only (spec 11.3: no guessed hooks for unknown custom potion items).
     */
    public static boolean effectsSupported(ItemStack stack) {
        return stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION) || stack.is(Items.TIPPED_ARROW);
    }

    public static PotionContents contents(ItemStack stack) {
        return stack.isEmpty() ? PotionContents.EMPTY : stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
    }

    public static Optional<Holder<Potion>> potionHolder(ItemStack stack) {
        return contents(stack).potion();
    }

    @Nullable
    public static Potion potion(ItemStack stack) {
        return potionHolder(stack).map(Holder::value).orElse(null);
    }

    @Nullable
    public static ResourceLocation potionKey(ItemStack stack) {
        return potionHolder(stack)
                .flatMap(h -> h.unwrapKey().map(k -> k.location())
                        .or(() -> Optional.ofNullable(BuiltInRegistries.POTION.getKey(h.value()))))
                .orElse(null);
    }

    public static List<MobEffectInstance> allEffects(ItemStack stack) {
        List<MobEffectInstance> list = new ArrayList<>();
        for (MobEffectInstance effect : contents(stack).getAllEffects()) {
            list.add(effect);
        }
        return list;
    }

    public static List<MobEffectInstance> customEffects(ItemStack stack) {
        return contents(stack).customEffects();
    }

    public static boolean hasEffects(ItemStack stack) {
        return contents(stack).hasEffects();
    }

    public static int colorRgb(ItemStack stack) {
        return contents(stack).getColor() & 0xFFFFFF;
    }

    public static ItemStack withPotion(ItemStack stack, Holder<Potion> potion) {
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(potion));
        return stack;
    }

    public static ItemStack withPotion(ItemStack stack, Potion potion) {
        return withPotion(stack, BuiltInRegistries.POTION.wrapAsHolder(potion));
    }

    /** Whether the current policy can actually change a registered duration, rather than merely record a grade. */
    public static boolean durationCanScale(ItemStack stack, BrewingDefinitions defs) {
        Potion p = potion(stack);
        if (p == null || !effectsSupported(stack) || EffectPolicies.isBundle(p)) return false;
        for (MobEffectInstance effect : p.getEffects()) {
            if (effect.isInfiniteDuration() || effect.getDuration() <= 0) continue;
            var treatment = EffectPolicies.treatment(effect.getEffect(), defs);
            if (treatment.scales() && (QualityMath.scaleDuration(effect.getDuration(), 0, treatment.minimum(), treatment.maximum()) != effect.getDuration()
                    || QualityMath.scaleDuration(effect.getDuration(), 100, treatment.minimum(), treatment.maximum()) != effect.getDuration())) return true;
        }
        return false;
    }

    /**
     * Effective effects of a supported stack (drinking and splash): scaled registered effects, then exact custom effects.
     * Untagged or unsupported stacks return the stack's own effects.
     */
    public static List<MobEffectInstance> effectiveEffects(ItemStack stack, BrewingDefinitions defs) {
        Optional<BrewingMetadata> meta = metadata(stack);
        if (meta.isEmpty() || meta.get().quality() == QualityMath.BASELINE) return allEffects(stack);
        if (!effectsSupported(stack)) return handled(stack, meta.get().quality());
        Potion p = potion(stack);
        List<MobEffectInstance> out = new ArrayList<>();
        if (p != null) out.addAll(effectivePotionEffects(p, meta.get().quality(), defs));
        for (MobEffectInstance custom : customEffects(stack)) out.add(new MobEffectInstance(custom));
        return out;
    }

    public static List<MobEffectInstance> effectiveEffects(ItemStack stack) {
        return effectiveEffects(stack, BrewingDefinitions.server());
    }

    /** The application path a stack's effects take, as effect-quality handlers declare them. */
    public static IEffectQualityHandler.Path pathOf(ItemStack stack) {
        Item item = stack.getItem();
        if (item instanceof LingeringPotionItem) return IEffectQualityHandler.Path.LINGERING;
        if (item instanceof ThrowablePotionItem) return IEffectQualityHandler.Path.SPLASH;
        if (item instanceof TippedArrowItem) return IEffectQualityHandler.Path.ARROW;
        return IEffectQualityHandler.Path.DRINK;
    }

    private static List<MobEffectInstance> handled(ItemStack stack, int quality) {
        var path = pathOf(stack);
        if (path == IEffectQualityHandler.Path.DRINK || path == IEffectQualityHandler.Path.SPLASH) {
            for (var handler : ImmersiveBrewingAPI.effectHandlers()) {
                try {
                    if (!handler.handles(stack) || !handler.paths().contains(path)) continue;
                    List<MobEffectInstance> out = new ArrayList<>();
                    for (MobEffectInstance e : handler.resolve(stack.copy(), quality)) out.add(new MobEffectInstance(e));
                    return out;
                } catch (RuntimeException e) {
                    ImmersiveBrewing.LOGGER.error("Immersive Brewing: effect handler {} failed for {}; using the item's own effects",
                            handler.getClass().getName(), stack, e);
                    break;
                }
            }
        }
        return allEffects(stack);
    }

    /**
     * The potion's registered effects resolved at {@code quality}: fresh instances, finite durations scaled only for
     * policy-approved effects of a non-bundle potion.
     */
    public static List<MobEffectInstance> effectivePotionEffects(Potion potion, int quality, BrewingDefinitions defs) {
        List<MobEffectInstance> base = potion.getEffects();
        if (quality == QualityMath.BASELINE || base.isEmpty()) return base;
        boolean bundle = EffectPolicies.isBundle(potion);
        List<MobEffectInstance> out = new ArrayList<>(base.size());
        for (MobEffectInstance instance : base) {
            out.add(bundle ? new MobEffectInstance(instance) : resolve(instance, quality, defs));
        }
        return out;
    }

    private static MobEffectInstance resolve(MobEffectInstance instance, int quality, BrewingDefinitions defs) {
        if (instance.isInfiniteDuration() || instance.getDuration() <= 0) return new MobEffectInstance(instance);
        EffectPolicies.Treatment treatment = EffectPolicies.treatment(instance.getEffect(), defs);
        if (!treatment.scales()) return new MobEffectInstance(instance);
        int duration = QualityMath.scaleDuration(instance.getDuration(), quality, treatment.minimum(), treatment.maximum());
        return withDuration(instance, duration);
    }

    /**
     * A fresh copy with another duration and every other property kept (hidden-effect chain, NeoForge cures).
     * Note: in 1.21.1 {@link MobEffectInstance#save()} encodes the key as lowercase {@code "duration"}.
     */
    public static MobEffectInstance withDuration(MobEffectInstance instance, int duration) {
        if (duration == instance.getDuration()) return new MobEffectInstance(instance);
        if (instance.save() instanceof CompoundTag tag) {
            tag.putInt("duration", duration);
            MobEffectInstance copy = MobEffectInstance.load(tag);
            if (copy != null) return copy;
        }
        return new MobEffectInstance(instance.getEffect(), duration, instance.getAmplifier(),
                instance.isAmbient(), instance.isVisible(), instance.showIcon());
    }

    /**
     * Drinking time (spec 11.2) for a supported drinkable potion with metadata; {@code vanillaTicks} for anything else.
     */
    public static int effectiveUseTicks(ItemStack stack, int vanillaTicks) {
        if (!stack.is(Items.POTION) || !ServerConfig.qualityAffectsDrinkTime()) return vanillaTicks;
        Optional<BrewingMetadata> meta = metadata(stack);
        if (meta.isEmpty()) return vanillaTicks;
        return QualityMath.useTicks(meta.get().quality(), vanillaTicks);
    }

    // ---- canonical identity ----

    /** True when both stacks have the same item and components apart from this mod's metadata. */
    public static boolean sameCanonical(ItemStack a, ItemStack b) {
        if (a.isEmpty() && b.isEmpty()) return true;
        if (a.isEmpty() || b.isEmpty() || a.getItem() != b.getItem()) return false;
        return ItemStack.isSameItemSameComponents(canonical(a), canonical(b));
    }

    /** True when canonical component patches match, ignoring container item differences. */
    public static boolean sameCanonicalComponents(ItemStack a, ItemStack b) {
        if (a.isEmpty() || b.isEmpty()) return a.isEmpty() && b.isEmpty();
        return java.util.Objects.equals(canonical(a).getComponentsPatch(), canonical(b).getComponentsPatch());
    }

    /** Name and lore: cosmetic display components (the Forge build's {@code display} tag), never contents. */
    public static boolean isDisplayComponent(DataComponentType<?> type) {
        return type == DataComponents.CUSTOM_NAME || type == DataComponents.ITEM_NAME || type == DataComponents.LORE;
    }

    /**
     * A one-item canonical copy with cosmetic display components reset to the item's defaults (for canonical
     * {@link com.otectus.immersivebrewing.recipe.PotionSpec} checks). Resetting rather than removing matters: lore is a
     * default item component, so removing it would leave a removal in the patch.
     */
    public static ItemStack canonicalWithoutDisplay(ItemStack stack) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack canon = canonical(stack);
        return new ItemStack(canon.getItemHolder(), 1, canon.getComponentsPatch().forget(PotionContentsService::isDisplayComponent));
    }

    /** True when both stacks carry the same canonical component patch apart from display components, whatever their item. */
    public static boolean sameContentsIgnoringDisplay(ItemStack a, ItemStack b) {
        if (a.isEmpty() || b.isEmpty()) return a.isEmpty() && b.isEmpty();
        return java.util.Objects.equals(canonicalWithoutDisplay(a).getComponentsPatch(), canonicalWithoutDisplay(b).getComponentsPatch());
    }

    /** True when the stack carries only its registered {@link Potion} (and optional cosmetic display components / mod metadata). */
    public static boolean isCanonical(ItemStack stack) {
        if (stack.isEmpty()) return false;
        ItemStack actual = canonicalWithoutDisplay(stack);
        Optional<Holder<Potion>> potion = potionHolder(stack);
        ItemStack clean = potion.map(p -> PotionContents.createItemStack(stack.getItem(), p)).orElseGet(() -> new ItemStack(stack.getItem()));
        if (ItemStack.isSameItemSameComponents(actual, clean)) return true;
        // An explicit empty potion contents on an item without that default is still no potion at all.
        return potion.isEmpty() && PotionContents.EMPTY.equals(actual.get(DataComponents.POTION_CONTENTS))
                && actual.getComponentsPatch().size() == 1;
    }

    /**
     * A stable 64-bit fingerprint of item id plus canonical component patch, independent of this mod's metadata and
     * of stack size. Stable across restarts, so ledgers may persist it.
     */
    public static long fingerprint(ItemStack stack) {
        if (stack.isEmpty()) return fnv("minecraft:air|");
        String id = String.valueOf(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        ItemStack canon = canonical(stack);
        StringBuilder sb = new StringBuilder(id).append('|');
        DataComponentPatch patch = canon.getComponentsPatch();
        if (!patch.isEmpty()) {
            List<Map.Entry<DataComponentType<?>, Optional<?>>> entries = new ArrayList<>(patch.entrySet());
            entries.sort(Comparator.comparing(e -> String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(e.getKey()))));
            for (var entry : entries) {
                ResourceLocation key = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(entry.getKey());
                sb.append(key).append('=');
                if (entry.getValue().isEmpty()) {
                    sb.append("!removed;");
                } else {
                    sb.append(describeComponentValue(entry.getKey(), entry.getValue().get())).append(';');
                }
            }
        }
        return fnv(sb.toString());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static String describeComponentValue(DataComponentType<?> type, Object value) {
        if (value instanceof PotionContents pc) {
            StringBuilder sb = new StringBuilder("Potion[");
            pc.potion().ifPresent(h -> sb.append("p=").append(h.unwrapKey().map(k -> k.location().toString())
                    .orElseGet(() -> String.valueOf(BuiltInRegistries.POTION.getKey(h.value())))));
            pc.customColor().ifPresent(c -> sb.append(",c=").append(c));
            if (!pc.customEffects().isEmpty()) {
                sb.append(",fx=[");
                for (MobEffectInstance eff : pc.customEffects()) {
                    sb.append(eff.save().getAsString()).append(',');
                }
                sb.append(']');
            }
            return sb.append(']').toString();
        }
        if (value instanceof net.minecraft.world.item.component.CustomData cd) {
            return cd.copyTag().getAsString();
        }
        Codec codec = type.codec();
        if (codec != null) {
            try {
                Tag tag = (Tag) codec.encodeStart(NbtOps.INSTANCE, value).getOrThrow();
                return tag.getAsString();
            } catch (RuntimeException ignored) {
                // Fall back to string form when a dynamic registry-dependent codec lacks lookups
            }
        }
        return String.valueOf(value);
    }

    /** Human-readable description of a stack's canonical identity for diagnostics. */
    public static String describe(ItemStack stack) {
        ItemStack canon = canonical(stack);
        return BuiltInRegistries.ITEM.getKey(canon.getItem())
                + (canon.getComponentsPatch().isEmpty() ? "" : canon.getComponentsPatch().toString());
    }

    static long fnv(String s) {
        long h = 0xcbf29ce484222325L;
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            h ^= b & 0xFF;
            h *= 0x100000001b3L;
        }
        return h;
    }

    // ---- entities that carry a potion's metadata (lingering clouds, tipped arrows) ----

    /** Copies the source stack's metadata onto the entity, or clears it when the stack has none. */
    public static void tagEntity(Entity entity, ItemStack source) {
        CompoundTag data = entity.getPersistentData();
        Optional<BrewingMetadata> meta = effectsSupported(source) ? BrewingMetadata.read(source) : Optional.empty();
        if (meta.isPresent()) {
            data.put(ENTITY_KEY, meta.get().toTag());
        } else {
            data.remove(ENTITY_KEY);
        }
    }

    public static Optional<BrewingMetadata> entityMetadata(Entity entity) {
        if (entity instanceof AbstractArrow arrow) {
            Optional<BrewingMetadata> fromPickup = BrewingMetadata.read(arrow.getPickupItemStackOrigin());
            if (fromPickup.isPresent()) return fromPickup;
        }
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(ENTITY_KEY, Tag.TAG_COMPOUND)) return Optional.empty();
        return BrewingMetadata.fromTag(data.getCompound(ENTITY_KEY));
    }

    public static OptionalInt entityQuality(Entity entity) {
        return entityMetadata(entity).map(m -> OptionalInt.of(m.quality())).orElse(OptionalInt.empty());
    }

    /** The registered effects a tagged entity applies, or the potion's own list for an untagged one. */
    public static List<MobEffectInstance> entityPotionEffects(Entity entity, Potion potion) {
        OptionalInt quality = entityQuality(entity);
        if (quality.isEmpty()) return potion.getEffects();
        return effectivePotionEffects(potion, quality.getAsInt(), BrewingDefinitions.server());
    }

    /** Restores an arrow's metadata onto the stack a player picks up. */
    public static void copyEntityMetadata(Entity entity, ItemStack target) {
        if (!target.is(Items.TIPPED_ARROW)) return;
        entityMetadata(entity).ifPresent(meta -> BrewingMetadata.write(target, meta));
    }

    private PotionContentsService() {}
}
