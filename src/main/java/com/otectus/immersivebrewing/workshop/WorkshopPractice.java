package com.otectus.immersivebrewing.workshop;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.batch.LedgerCodec;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.data.ProfileSelector;
import com.otectus.immersivebrewing.data.ReagentProfile;
import com.otectus.immersivebrewing.integration.PotionMods;
import com.otectus.immersivebrewing.network.packet.OpenPracticeS2C;
import com.otectus.immersivebrewing.recipe.BrewPlan;
import com.otectus.immersivebrewing.recipe.DistillationRecipe;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.registry.ModRecipeTypes;
import com.otectus.immersivebrewing.session.SessionKind;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.Map;


/**
 * Builds practice setups on the server (handoff 10): the exact physical parameters a real batch of the route or reagent
 * would get from the active data, plus display-only stacks reduced to their item and potion. The client runs them
 * locally; nothing comes back.
 */
public final class WorkshopPractice {
    public static final ResourceLocation DEFAULT_REAGENT = ImmersiveBrewing.id("sugar");

    /** Practice for a resolved route with default unassisted tuning. */
    public static OpenPracticeS2C forPlan(BrewPlan plan, int servings) {
        return forPlan(plan, servings, WorkshopTuning.Assist.NONE);
    }

    /** Practice for a resolved route: its reaction family, tuned bands, doses and the look of each stage. */
    public static OpenPracticeS2C forPlan(BrewPlan plan, int servings, WorkshopTuning.Assist assist) {
        BrewingDefinitions defs = BrewingDefinitions.server();
        var brewing = WorkshopProfiles.brewing(plan.brewProfile(), defs);
        KettleProcess.Setup setup = BrewersKettleBlockEntity.kettleSetup(plan, brewing.value(), defs, assist);
        CompoundTag t = new CompoundTag();
        t.put("setup", setup.save());
        t.putInt("servings", Math.max(1, Math.min(KettleProcess.MAX_SERVINGS, servings)));
        ListTag doses = new ListTag();
        for (BrewPlan.Step s : plan.steps()) doses.add(StringTag.valueOf(String.valueOf(ForgeRegistries.ITEMS.getKey(s.reagent()))));
        t.put("doseItems", doses);
        int[] colors = new int[plan.steps().size() + 1];
        colors[0] = PotionUtils.getColor(plan.input());
        for (int i = 0; i < plan.steps().size(); i++) colors[i + 1] = PotionUtils.getColor(plan.steps().get(i).after());
        t.putIntArray("stageColors", colors);
        t.put("input", displayOnly(plan.input()));
        t.put("output", displayOnly(plan.output()));
        t.putString("source", brewing.source());
        return new OpenPracticeS2C(SessionKind.BREWING, t);
    }

    /** Practice from the operator command or the Notebook: default unassisted tuning. */
    @Nullable
    public static OpenPracticeS2C defaultFor(MinecraftServer server, SessionKind kind, @Nullable ResourceLocation profile) {
        return defaultFor(server, kind, profile, WorkshopTuning.Assist.NONE);
    }

    /** Practice from the operator command or the Notebook: a default route, reagent or still for that kind with approved assist. */
    @Nullable
    public static OpenPracticeS2C defaultFor(MinecraftServer server, SessionKind kind, @Nullable ResourceLocation profile,
                                             WorkshopTuning.Assist assist) {
        BrewingDefinitions defs = BrewingDefinitions.server();
        WorkshopTuning.Assist approved = assist == null ? WorkshopTuning.Assist.NONE : assist;
        return switch (kind) {
            case BREWING -> {
                // Water, Awkward, Swiftness: the first batch the guide teaches. A named brew profile changes the reaction.
                PlanIndex index = PlanIndex.get(server.getRecipeManager());
                ItemStack water = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER);
                ItemStack swiftness = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.SWIFTNESS);
                BrewPlan plan = index.plansFrom(water).stream().filter(p -> ItemStack.isSameItemSameTags(p.output(), swiftness))
                        .min(Comparator.comparingInt(p -> p.steps().size())).orElse(null);
                if (plan == null) yield null;
                OpenPracticeS2C practice = forPlan(plan, 3, approved);
                if (profile != null) {
                    if (defs.hasBrewProfile(profile)) {
                        var brewing = WorkshopProfiles.brewing(profile, defs);
                        practice.practice().put("setup", BrewersKettleBlockEntity.kettleSetup(plan, brewing.value(), defs, approved).save());
                        practice.practice().putString("source", brewing.source());
                    } else if (defs.hasReactionFamily(profile)) {
                        var spec = WorkshopProfiles.forFamily(defs.reactionFamily(profile));
                        practice.practice().put("setup", BrewersKettleBlockEntity.kettleSetup(plan, spec, defs, approved).save());
                        practice.practice().putString("source", "reaction_family:" + spec.familyId());
                    } else {
                        var wp = WorkshopProfiles.brewingById(profile, defs);
                        if (wp == null) yield null;
                        practice.practice().put("setup", BrewersKettleBlockEntity.kettleSetup(plan, wp.value(), defs, approved).save());
                        practice.practice().putString("source", wp.source());
                    }
                }
                yield practice;
            }
            case PREPARATION -> {
                ReagentProfile reagent = null;
                Item explicitItem = null;
                if (profile != null) {
                    for (ReagentProfile p : defs.reagentProfiles()) {
                        if (p.id().equals(profile)) {
                            reagent = p;
                            break;
                        }
                    }
                    if (reagent == null) {
                        var wp = WorkshopProfiles.preparationById(profile);
                        if (wp != null && wp.sourceProfile() != null) {
                            for (ReagentProfile p : defs.reagentProfiles()) {
                                if (p.id().equals(wp.sourceProfile())) {
                                    reagent = p;
                                    break;
                                }
                            }
                        }
                    }
                    if (reagent == null && ForgeRegistries.ITEMS.containsKey(profile)) {
                        Item candidate = ForgeRegistries.ITEMS.getValue(profile);
                        if (candidate != null && candidate != Items.AIR) {
                            var choice = defs.reagentProfile(candidate, null, null);
                            if (choice != null && choice.value().preparation() != null) {
                                reagent = choice.value();
                                explicitItem = candidate;
                            }
                        }
                    }
                    if (reagent == null || reagent.preparation() == null) yield null;
                } else {
                    for (ReagentProfile p : defs.reagentProfiles()) {
                        if (p.preparation() == null) continue;
                        if (p.id().equals(DEFAULT_REAGENT)) {
                            reagent = p;
                            break;
                        }
                        if (reagent == null && resolveDisplayItem(p, defs) != null) reagent = p;
                    }
                    if (reagent == null) yield null;
                }
                Item item = explicitItem != null ? explicitItem : resolveDisplayItem(reagent, defs);
                if (item == null) yield null;
                yield forReagent(item, reagent, defs, approved);
            }
            case DISTILLATION -> {
                ResourceLocation defaultId = ImmersiveBrewing.id("distillation/vanilla_potions");
                ResourceLocation wanted = profile != null ? profile : defaultId;
                DistillationRecipe recipe = null;
                for (DistillationRecipe r : server.getRecipeManager().getAllRecipesFor(ModRecipeTypes.DISTILLATION.get())) {
                    if (!r.getId().equals(wanted)) continue;
                    if (defs.exclusions().excludesRecipe(r.getId())) continue;
                    if (!com.otectus.immersivebrewing.data.BrewingDataLoader.isServerRecipeAllowed(r.getId())) continue;
                    recipe = r;
                    break;
                }
                WorkshopProfiles.Resolved<WorkshopProfile.Distillation> resolved;
                int groupSize = 3;
                int recipeYield = 2;
                int cap = Math.min(70, ServerConfig.get(ServerConfig.PURIFICATION_QUALITY_CAP));
                ItemStack sample = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.STRENGTH);
                if (recipe != null) {
                    resolved = WorkshopProfiles.distillation(recipe.getId());
                    groupSize = recipe.groupSize();
                    recipeYield = recipe.yield();
                    cap = Math.min(recipe.qualityCap(), ServerConfig.get(ServerConfig.PURIFICATION_QUALITY_CAP));
                    if (!recipe.input().matches(sample)) {
                        sample = findMatchingDistillationSample(recipe, defs);
                        if (sample.isEmpty()) yield null;
                    }
                } else if (profile != null) {
                    WorkshopProfile wp = WorkshopProfiles.distillationById(profile);
                    if (wp == null) yield null;
                    if (wp.target() != null && defs.exclusions().excludesRecipe(wp.target())) yield null;
                    resolved = new WorkshopProfiles.Resolved<>(wp.distillation(), wp.id().toString(), false);
                } else {
                    resolved = WorkshopProfiles.distillation(defaultId);
                }
                AlembicProcess.Setup setup = WorkshopTuning.alembicSetup(1, groupSize, recipeYield, cap, 50, 0, resolved, approved);
                CompoundTag t = new CompoundTag();
                t.put("setup", setup.save());
                t.put("input", displayOnly(sample));
                t.putString("source", resolved.source());
                yield new OpenPracticeS2C(SessionKind.DISTILLATION, t);
            }
        };
    }

    /** Deterministically selects a matching filled sample stack for a distillation recipe, never an empty container (§6.3). */
    private static ItemStack findMatchingDistillationSample(DistillationRecipe recipe, BrewingDefinitions defs) {
        java.util.List<Item> containers = new java.util.ArrayList<>(recipe.input().itemList());
        containers.sort(Comparator.comparing(item -> String.valueOf(ForgeRegistries.ITEMS.getKey(item))));
        java.util.List<net.minecraft.world.item.alchemy.Potion> potions = new java.util.ArrayList<>();
        for (var entry : ForgeRegistries.POTIONS.getEntries()) {
            if (entry.getValue() != null && entry.getValue() != Potions.EMPTY) potions.add(entry.getValue());
        }
        potions.sort(Comparator.comparing(p -> String.valueOf(ForgeRegistries.POTIONS.getKey(p))));
        for (Item container : containers) {
            if (container == null || container == Items.AIR || defs.exclusions().excludesItem(container)) continue;
            for (var potion : potions) {
                ItemStack candidate = PotionUtils.setPotion(new ItemStack(container), potion);
                if (recipe.input().matches(candidate)) return candidate;
            }
            ItemStack bare = new ItemStack(container);
            if (!bare.is(Items.GLASS_BOTTLE) && recipe.input().matches(bare)) return bare;
        }
        return ItemStack.EMPTY;
    }

    @Nullable
    private static Item resolveDisplayItem(ReagentProfile reagent, BrewingDefinitions defs) {
        for (ResourceLocation id : reagent.selector().ids()) {
            if (!ForgeRegistries.ITEMS.containsKey(id)) continue;
            Item found = ForgeRegistries.ITEMS.getValue(id);
            if (found != null && found != Items.AIR && !defs.exclusions().excludesItem(found)) {
                return found;
            }
        }
        ResourceLocation recipe = reagent.selector().recipes().isEmpty() ? null : reagent.selector().recipes().iterator().next();
        Item best = null;
        String bestKey = null;
        for (Map.Entry<net.minecraft.resources.ResourceKey<Item>, Item> entry : ForgeRegistries.ITEMS.getEntries()) {
            Item candidate = entry.getValue();
            if (candidate == null || candidate == Items.AIR || defs.exclusions().excludesItem(candidate)) continue;
            ResourceLocation id = entry.getKey().location();
            if (reagent.selector().matches(id, tag -> candidate.builtInRegistryHolder().is(TagKey.create(Registries.ITEM, tag)), recipe)) {
                String key = id.toString();
                if (bestKey == null || key.compareTo(bestKey) < 0) {
                    best = candidate;
                    bestKey = key;
                }
            }
        }
        return best;
    }

    /** Practice preparing one unit of a reagent with default unassisted tuning. */
    @Nullable
    public static OpenPracticeS2C forReagent(Item item, @Nullable ReagentProfile reagent, BrewingDefinitions defs) {
        return forReagent(item, reagent, defs, WorkshopTuning.Assist.NONE);
    }

    /** Practice preparing one unit of a reagent with its real profile and approved tuning. */
    @Nullable
    public static OpenPracticeS2C forReagent(Item item, @Nullable ReagentProfile reagent, BrewingDefinitions defs,
                                             WorkshopTuning.Assist assist) {
        if (reagent == null) {
            ProfileSelector.Choice<ReagentProfile> choice = defs.reagentProfile(item, null, null);
            reagent = choice == null ? null : choice.value();
        }
        var prep = WorkshopProfiles.preparation(item, reagent);
        if (prep == null) return null;
        CompoundTag t = new CompoundTag();
        t.put("setup", WorkshopTuning.mortarSetup(prep, 1, defs.generation(), assist == null ? WorkshopTuning.Assist.NONE : assist).save());
        t.put("reagent", displayOnly(new ItemStack(item)));
        t.putString("source", prep.source());
        return new OpenPracticeS2C(SessionKind.PREPARATION, t);
    }

    /** A display stack reduced to its item and potion id: practice never carries real stack data. */
    static CompoundTag displayOnly(ItemStack stack) {
        ItemStack shown = new ItemStack(stack.getItem());
        var potion = PotionUtils.getPotion(stack);
        if (potion != Potions.EMPTY) PotionUtils.setPotion(shown, potion);
        CompoundTag tag = LedgerCodec.saveStack(shown);
        tag.remove("FullCount");
        return tag;
    }

    private WorkshopPractice() {}
}
