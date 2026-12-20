package com.otectus.immersivebrewing.recipe;

import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.recipe.adapter.RegistryQuery;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

/**
 * The transformations the Kettle covers, for replacement mode (spec 14): (canonical bottle fingerprint, ingredient item)
 * pairs taken only from validated plans with a working Kettle alternative. Modifier and container conversions are
 * included only when {@code replaceModifiers} is on. Rebuilt with the plan index; never consulted in COEXIST mode.
 */
public final class CoverageIndex {
    /** One covered step: a bottle's canonical identity and the ingredient that transforms it. */
    public record Pair(long input, Item ingredient) {}

    /** Validated generic recipe rule (e.g., {@code match: "item"} container conversions and modifiers). */
    public record GenericRule(boolean modifier, Set<Item> firstReagents, BiPredicate<ItemStack, Item> matches) {}

    private static volatile CoverageIndex server = new CoverageIndex(Set.of(), Set.of(), List.of());

    private final Set<Pair> covered;
    private final Set<Pair> modifiers;
    private final List<GenericRule> genericRules;
    private final Map<Pair, Boolean> genericCoveredCache = new ConcurrentHashMap<>();
    private final Map<Pair, Boolean> genericModifierCache = new ConcurrentHashMap<>();

    public CoverageIndex(Set<Pair> covered, Set<Pair> modifiers) {
        this(covered, modifiers, List.of());
    }

    public CoverageIndex(Set<Pair> covered, Set<Pair> modifiers, List<GenericRule> genericRules) {
        this.covered = Set.copyOf(covered);
        this.modifiers = Set.copyOf(modifiers);
        this.genericRules = List.copyOf(genericRules);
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

    public boolean covers(ItemStack bottle, Item ingredient, boolean includeModifiers) {
        Pair pair = new Pair(PotionContentsService.fingerprint(bottle), ingredient);
        if (covered.contains(pair) || includeModifiers && modifiers.contains(pair)) return true;
        if (genericRules.isEmpty()) return false;
        Map<Pair, Boolean> cache = includeModifiers ? genericModifierCache : genericCoveredCache;
        Boolean known = cache.get(pair);
        if (known != null) return known;
        boolean result = matchesGeneric(bottle, ingredient, includeModifiers);
        // Bounded: every distinct potion NBT that meets a stand would otherwise add an entry until the next reload.
        if (cache.size() >= GENERIC_CACHE_LIMIT) cache.clear();
        cache.put(pair, result);
        return result;
    }

    private static final int GENERIC_CACHE_LIMIT = 4096;

    private boolean matchesGeneric(ItemStack bottle, Item ingredient, boolean includeModifiers) {
        ItemStack canonical = PotionContentsService.canonical(bottle).copyWithCount(1);
        for (GenericRule rule : genericRules) {
            if (rule.modifier() && !includeModifiers) continue;
            if (!rule.firstReagents().contains(ingredient)) continue;
            if (rule.matches().test(canonical, ingredient)) return true;
        }
        return false;
    }

    /**
     * True when the stand would brew only covered transformations. A cycle with any uncovered valid transformation
     * passes through whole (the conservative exception), as does a stand with nothing to brew.
     */
    public boolean coversStand(ItemStack ingredient, ItemStack... bottles) {
        if (ingredient.isEmpty() || covered.isEmpty() && modifiers.isEmpty() && genericRules.isEmpty()) return false;
        boolean includeModifiers = com.otectus.immersivebrewing.config.ServerConfig.get(com.otectus.immersivebrewing.config.ServerConfig.REPLACE_MODIFIERS);
        boolean any = false;
        for (ItemStack bottle : bottles) {
            if (bottle.isEmpty()) continue;
            if (covers(bottle, ingredient.getItem(), includeModifiers)) {
                any = true;
            } else if (RegistryQuery.activeBrewing().hasMix(bottle, ingredient)) {
                return false;
            }
        }
        return any;
    }
}
