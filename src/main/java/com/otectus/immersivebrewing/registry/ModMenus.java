package com.otectus.immersivebrewing.registry;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.menu.AlembicMenu;
import com.otectus.immersivebrewing.menu.ApothecaryRackMenu;
import com.otectus.immersivebrewing.menu.BatchCarrierMenu;
import com.otectus.immersivebrewing.menu.KettleMenu;
import com.otectus.immersivebrewing.menu.MortarMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ImmersiveBrewing.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<MortarMenu>> MORTAR = MENUS.register("apothecary_mortar",
            () -> IMenuTypeExtension.create(MortarMenu::fromNetwork));
    public static final DeferredHolder<MenuType<?>, MenuType<ApothecaryRackMenu>> APOTHECARY_RACK = MENUS.register("apothecary_rack",
            () -> IMenuTypeExtension.create(ApothecaryRackMenu::fromNetwork));
    public static final DeferredHolder<MenuType<?>, MenuType<KettleMenu>> KETTLE = MENUS.register("brewers_kettle",
            () -> IMenuTypeExtension.create(KettleMenu::fromNetwork));
    public static final DeferredHolder<MenuType<?>, MenuType<AlembicMenu>> ALEMBIC = MENUS.register("alembic",
            () -> IMenuTypeExtension.create(AlembicMenu::fromNetwork));
    public static final DeferredHolder<MenuType<?>, MenuType<BatchCarrierMenu>> BATCH_CARRIER = MENUS.register("batch_carrier",
            () -> IMenuTypeExtension.create(BatchCarrierMenu::fromNetwork));

    private ModMenus() {}
}
