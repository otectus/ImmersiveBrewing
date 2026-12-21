package com.otectus.immersivebrewing.recipe;

import com.otectus.immersivebrewing.api.BrewingAdapter;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.recipe.adapter.RegistryQuery;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.brewing.BrewingRecipeRegistry;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

/**
 * The transformations the Kettle covers, for replacement mode (spec 14, 1.5.0 §3.5): (canonical bottle fingerprint,
 * ingredient item) entries paired with expected canonical outputs and adapters, plus validated generic rules.
 *
 * <p>{@link #coversStand} always queries {@link RegistryQuery#query} on copies of the live stacks before granting
 * coverage: slots with no output are ignored, loose matches and uncertain/NBT-variant winners fail open to the stand,
 * and mixed covered/uncovered cycles remain usable. Rebuilt atomically with {@link PlanIndex}; never consulted in
 * {@code COEXIST} mode.
 */
public final class CoverageIndex {
    /** One covered step key: a bottle's canonical fingerprint and the ingredient item. */
    public record Pair(long input, Item ingredient) {}

    /** Expected canonical outcome and adapter for a validated concrete step (allows live NBT-sensitive verification). */
    public record StepTarget(ItemStack expectedAfter, @Nullable BrewingAdapter adapter) {
        public StepTarget {
            expectedAfter = expectedAfter == null ? ItemStack.EMPTY : expectedAfter.copyWithCount(1);
        }
    }

    /** Live-stack validator for generic (container/modifier) rules. */
    @FunctionalInterface
    public interface GenericMatcher {
        boolean test(ItemStack canonicalBottle, ItemStack liveIngredient, @Nullable ItemStack expectedLiveOutput);
    }

    /** Validated generic recipe rule (e.g., {@code match: "item"} container conversions and modifiers). */
    public record GenericRule(boolean modifier, Set<Item> firstReagents, GenericMatcher matcher) {
        public GenericRule(boolean modifier, Set<Item> firstReagents, BiPredicate<ItemStack, Item> legacyMatches) {
            this(modifier, firstReagents, (bottle, ing, liveOut) -> legacyMatches.test(bottle, ing.getItem()));
        }
    }

    private record GenericCacheKey(long bottleFp, Item ingredient, long outputFp) {}

    private static final int GENERIC_CACHE_LIMIT = 4096;
    private static volatile CoverageIndex server = new CoverageIndex(Map.of(), Map.of(), List.of());

    private final Map<Pair, List<StepTarget>> covered;
    private final Map<Pair, List<StepTarget>> modifiers;
    private final List<GenericRule> genericRules;
    private final Map<GenericCacheKey, Boolean> genericCoveredCache = new ConcurrentHashMap<>();
    private final Map<GenericCacheKey, Boolean> genericModifierCache = new ConcurrentHashMap<>();

    public CoverageIndex(Set<Pair> covered, Set<Pair> modifiers) {
        this(toWildcardMap(covered), toWildcardMap(modifiers), List.of());
    }

    public CoverageIndex(Set<Pair> covered, Set<Pair> modifiers, List<GenericRule> genericRules) {
        this(toWildcardMap(covered), toWildcardMap(modifiers), genericRules);
    }

    public CoverageIndex(Map<Pair, List<StepTarget>> covered, Map<Pair, List<StepTarget>> modifiers, List<GenericRule> genericRules) {
        this.covered = copyMap(covered);
        this.modifiers = copyMap(modifiers);
        this.genericRules = List.copyOf(genericRules);
    }

    private static Map<Pair, List<StepTarget>> toWildcardMap(Set<Pair> pairs) {
        Map<Pair, List<StepTarget>> out = new HashMap<>();
        for (Pair p : pairs) out.put(p, List.of(new StepTarget(ItemStack.EMPTY, null)));
        return out;
    }

    private static Map<Pair, List<StepTarget>> copyMap(Map<Pair, List<StepTarget>> src) {
        Map<Pair, List<StepTarget>> out = new HashMap<>();
        for (var e : src.entrySet()) out.put(e.getKey(), List.copyOf(e.getValue()));
        return Map.copyOf(out);
    }

    public static CoverageIndex server() {
        return server;
    }

    static void activate(CoverageIndex index) {
        server = index;
    }

    public int size() {
        return covered.size();
    }

    /** Convenience overload for legacy/unit callers without a live ingredient stack. */
    public boolean covers(ItemStack bottle, Item ingredient, boolean includeModifiers) {
        return coversLive(bottle.copyWithCount(1), new ItemStack(ingredient), null, includeModifiers);
    }

    /**
     * Validates coverage against the live bottle stack, live ingredient stack (including any reagent NBT), and the
     * actual live registry output. Uncertain or conflicting winners fail open ({@code false}).
     */
    public boolean coversLive(ItemStack bottle, ItemStack ingredient, @Nullable ItemStack liveOutput, boolean includeModifiers) {
        if (bottle.isEmpty() || ingredient.isEmpty()) return false;
        ItemStack canonical = PotionContentsService.canonical(bottle).copyWithCount(1);
        Pair pair = new Pair(PotionContentsService.fingerprint(canonical), ingredient.getItem());
        boolean ingredientHasTag = ingredient.hasTag() && !ingredient.getTag().isEmpty();

        if (matchesConcrete(covered.get(pair), canonical, ingredient, liveOutput, ingredientHasTag)) return true;
        if (includeModifiers && matchesConcrete(modifiers.get(pair), canonical, ingredient, liveOutput, ingredientHasTag)) return true;
        if (genericRules.isEmpty()) return false;

        // NBT-sensitive ingredients bypass the item-only cache and always validate live (§3.5).
        if (ingredientHasTag) {
            return matchesGeneric(canonical, ingredient, liveOutput, includeModifiers);
        }
        long outFp = liveOutput == null || liveOutput.isEmpty() ? 0L : PotionContentsService.fingerprint(liveOutput);
        GenericCacheKey key = new GenericCacheKey(pair.input(), pair.ingredient(), outFp);
        Map<GenericCacheKey, Boolean> cache = includeModifiers ? genericModifierCache : genericCoveredCache;
        Boolean known = cache.get(key);
        if (known != null) return known;
        boolean result = matchesGeneric(canonical, ingredient, liveOutput, includeModifiers);
        if (cache.size() >= GENERIC_CACHE_LIMIT) cache.clear();
        cache.put(key, result);
        return result;
    }

    private static boolean matchesConcrete(@Nullable List<StepTarget> targets, ItemStack canonicalBottle,
                                           ItemStack liveIngredient, @Nullable ItemStack liveOutput,
                                           boolean ingredientHasTag) {
        if (targets == null || targets.isEmpty()) return false;
        for (StepTarget target : targets) {
            if (ingredientHasTag) {
                // NBT-sensitive reagent: validate the winning preview against the live stacks and expected output.
                if (target.adapter() == null) continue;
                BrewingAdapter.Preview preview = target.adapter().preview(canonicalBottle, liveIngredient.copyWithCount(1));
                if (preview == null || !preview.supported() || preview.output().isEmpty()) continue;
                if (!target.expectedAfter().isEmpty() && !PotionContentsService.sameCanonical(preview.output(), target.expectedAfter())) {
                    continue;
                }
                if (liveOutput != null && !liveOutput.isEmpty() && !PotionContentsService.sameCanonical(preview.output(), liveOutput)) {
                    continue;
                }
                return true;
            }
            if (liveOutput == null || liveOutput.isEmpty() || target.expectedAfter().isEmpty()
                    || PotionContentsService.sameCanonical(target.expectedAfter(), liveOutput)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesGeneric(ItemStack canonicalBottle, ItemStack liveIngredient,
                                   @Nullable ItemStack liveOutput, boolean includeModifiers) {
        ItemStack ing = liveIngredient.copyWithCount(1);
        for (GenericRule rule : genericRules) {
            if (rule.modifier() && !includeModifiers) continue;
            if (!rule.firstReagents().contains(ing.getItem())) continue;
            if (rule.matcher().test(canonicalBottle, ing, liveOutput)) return true;
        }
        return false;
    }

    /**
     * True when the stand has at least one brewable bottle and EVERY brewable bottle is a validated, non-loose
     * transformation covered by the Kettle. Slots with no output are ignored; mixed covered/uncovered cycles,
     * loose plain-Forge matches, and uncertain/NBT-divergent winners fail open so the stand stays usable (§3.5).
     */
    public boolean coversStand(ItemStack ingredient, ItemStack... bottles) {
        if (ingredient.isEmpty() || (covered.isEmpty() && modifiers.isEmpty() && genericRules.isEmpty())) return false;
        boolean includeModifiers = com.otectus.immersivebrewing.config.ServerConfig.get(
                com.otectus.immersivebrewing.config.ServerConfig.REPLACE_MODIFIERS);
        ItemStack ingCopy = ingredient.copyWithCount(1);
        boolean any = false;
        for (ItemStack bottle : bottles) {
            if (bottle == null || bottle.isEmpty()) continue;
            ItemStack bottleCopy = bottle.copyWithCount(1);
            RegistryQuery.Result live = RegistryQuery.query(bottleCopy, ingCopy);
            if (!live.found()) {
                // If Forge claims an output that RegistryQuery rejected, treat it as an uncovered brewable slot.
                if (BrewingRecipeRegistry.hasOutput(bottleCopy, ingCopy)) return false;
                continue;
            }
            if (live.loose()) return false;
            if (coversLive(bottleCopy, ingCopy, live.output(), includeModifiers)) {
                any = true;
            } else {
                return false;
            }
        }
        return any;
    }
}
