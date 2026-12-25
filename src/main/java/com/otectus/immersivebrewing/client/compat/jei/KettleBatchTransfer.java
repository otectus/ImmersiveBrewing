package com.otectus.immersivebrewing.client.compat.jei;

import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.client.ClientGuide;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.client.ServerCatalog;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.item.KitData;
import com.otectus.immersivebrewing.menu.KettleMenu;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.SelectRecipeC2S;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.recipe.InfusionRecipe;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.recipe.PlanStep;
import com.otectus.immersivebrewing.registry.ModMenus;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * JEI enters the same server-resolved batch preview and atomic preparation flow as the native browser (§6.4):
 * enforces committed policy & catalog status, clamps preferred/max servings to server limits, previews missing inputs
 * cleanly on hover, and sends {@link SelectRecipeC2S} only when permitted.
 */
final class KettleBatchTransfer implements IRecipeTransferHandler<KettleMenu, InfusionRecipe> {
    private final IRecipeTransferHandlerHelper helper;
    private final Map<InfusionRecipe, ResourceLocation> recipeIds;

    KettleBatchTransfer(IRecipeTransferHandlerHelper helper, Map<InfusionRecipe, ResourceLocation> recipeIds) {
        this.helper = helper;
        this.recipeIds = recipeIds;
    }

    @Override
    public Class<? extends KettleMenu> getContainerClass() {
        return KettleMenu.class;
    }

    @Override
    public Optional<MenuType<KettleMenu>> getMenuType() {
        return Optional.of(ModMenus.KETTLE.get());
    }

    @Override
    public RecipeType<InfusionRecipe> getRecipeType() {
        return BrewingCategory.TYPE;
    }

    @Override
    @Nullable
    public IRecipeTransferError transferRecipe(KettleMenu menu, InfusionRecipe recipe, IRecipeSlotsView slots,
                                               Player player, boolean max, boolean transfer) {
        if (!EffectivePolicy.clientReady() || !ServerCatalog.ready() || ClientPacketHandler.syncBlocked()) {
            return helper.createUserErrorWithTooltip(Component.translatable("screen.immersive_brewing.plan.waiting"));
        }
        EffectivePolicy pol = EffectivePolicy.client();
        if (pol.disabled()) {
            return helper.createUserErrorWithTooltip(Component.translatable("notice.immersive_brewing.disabled"));
        }
        ResourceLocation id = recipeIds.get(recipe);
        if (id == null) {
            return helper.createInternalError();
        }
        if (BrewingDefinitions.client().exclusions().excludesRecipe(id)
                || pol.isRecipeDenied(EffectivePolicy.TYPE_INFUSION, id)) {
            return helper.createUserErrorWithTooltip(Component.translatable("notice.immersive_brewing.plan_refused"));
        }
        PlanIndex.Entry entry = ServerCatalog.entry(id);
        if (entry == null || entry.status() == PlanIndex.Status.UNSUPPORTED || entry.status() == PlanIndex.Status.EXCLUDED) {
            return helper.createUserErrorWithTooltip(Component.translatable("notice.immersive_brewing.plan_refused"));
        }
        if (menu.station() == null || menu.station().view().state() != null) {
            return helper.createUserErrorWithTooltip(Component.translatable("notice.immersive_brewing.busy"));
        }

        int cap = Math.max(1, Math.min(recipe.maxServings(), pol.maxBatchServings()));
        int servings = max ? cap : Math.max(1, Math.min(cap, ClientGuide.preferredServings()));

        if (transfer) {
            ClientPacketHandler.plannerAsked();
            ModNetwork.sendToServer(new SelectRecipeC2S(
                    menu.pos(),
                    ClientPacketHandler.committedSyncEpoch(),
                    menu.containerId,
                    0,
                    ClientPacketHandler.nextClientRequestId(),
                    id,
                    servings));
            return null;
        }

        List<Component> missing = previewMissing(menu, player, recipe, servings, pol.servingsPerVanillaReagent());
        if (missing.isEmpty()) return null;
        // Cosmetic hint previews missing inputs on hover while still allowing '+' to open the server plan/staging screen.
        return new IRecipeTransferError() {
            @Override
            public Type getType() {
                return Type.COSMETIC;
            }

            @Override
            public void getTooltip(ITooltipBuilder tooltip) {
                for (Component line : missing) tooltip.add(line);
            }
        };
    }

    private static List<Component> previewMissing(KettleMenu menu, Player player, InfusionRecipe recipe, int servings, int perReagent) {
        List<Component> out = new ArrayList<>();
        List<ItemStack> pool = new ArrayList<>();
        for (int i = 0; i < BrewersKettleBlockEntity.SLOTS; i++) {
            ItemStack s = menu.slots.get(i).getItem();
            if (!s.isEmpty()) pool.add(s);
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (!s.isEmpty()) pool.add(s);
        }

        ItemStack requiredInput = recipe.input().stack(null);
        int bottles = 0;
        for (ItemStack s : pool) {
            if (recipe.generic() ? s.getItem() == recipe.input().item() : PotionContentsService.sameCanonical(s, requiredInput)) {
                bottles += s.getCount();
            }
        }
        if (bottles < servings) {
            out.add(Component.translatable("staging.immersive_brewing.bottles", servings, requiredInput.getHoverName())
                    .withStyle(ChatFormatting.YELLOW));
        }

        int perStep = Math.max(1, (servings + Math.max(1, perReagent) - 1) / Math.max(1, perReagent));
        for (PlanStep step : recipe.steps()) {
            int have = 0;
            for (ItemStack s : pool) {
                if (step.reagent().test(s)) {
                    have += s.getCount();
                } else {
                    var kit = KitData.read(s);
                    if (kit.isPresent() && step.reagent().test(kit.get().source())) {
                        have += s.getCount();
                    }
                }
            }
            if (have < perStep) {
                ItemStack[] options = step.reagent().getItems();
                Component name = options.length > 0 ? options[0].getHoverName() : Component.literal("?");
                out.add(Component.translatable("screen.immersive_brewing.plan.cost", perStep, name, have)
                        .withStyle(ChatFormatting.YELLOW));
            }
        }
        return out;
    }
}
