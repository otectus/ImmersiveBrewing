package com.otectus.immersivebrewing;

import com.mojang.logging.LogUtils;
import com.otectus.immersivebrewing.advancement.ModAdvancements;
import com.otectus.immersivebrewing.api.ImmersiveBrewingAPI;
import com.otectus.immersivebrewing.client.ClientSetup;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.config.CommonConfig;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.integration.smithing.SmithingIntegration;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.recipe.ModConditions;
import com.otectus.immersivebrewing.recipe.adapter.AdapterRegistry;
import com.otectus.immersivebrewing.registry.ModBlockEntities;
import com.otectus.immersivebrewing.registry.ModBlocks;
import com.otectus.immersivebrewing.registry.ModCapabilities;
import com.otectus.immersivebrewing.registry.ModCreativeTabs;
import com.otectus.immersivebrewing.registry.ModDataComponents;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.registry.ModMenus;
import com.otectus.immersivebrewing.registry.ModParticles;
import com.otectus.immersivebrewing.registry.ModRecipeSerializers;
import com.otectus.immersivebrewing.registry.ModRecipeTypes;
import com.otectus.immersivebrewing.registry.ModSounds;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;
import net.neoforged.fml.event.lifecycle.InterModProcessEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

@Mod(ImmersiveBrewing.MOD_ID)
public class ImmersiveBrewing {
    public static final String MOD_ID = "immersive_brewing";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ImmersiveBrewing(IEventBus modBus, ModContainer container) {
        ModBlocks.BLOCKS.register(modBus);
        ModItems.ITEMS.register(modBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modBus);
        ModMenus.MENUS.register(modBus);
        ModRecipeTypes.RECIPE_TYPES.register(modBus);
        ModRecipeSerializers.RECIPE_SERIALIZERS.register(modBus);
        ModSounds.SOUNDS.register(modBus);
        ModParticles.PARTICLES.register(modBus);
        ModCreativeTabs.TABS.register(modBus);
        ModDataComponents.DATA_COMPONENTS.register(modBus);
        ModAdvancements.TRIGGERS.register(modBus);
        ModConditions.CONDITIONS.register(modBus);

        container.registerConfig(ModConfig.Type.COMMON, CommonConfig.SPEC);
        container.registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);

        modBus.addListener(ModNetwork::register);
        modBus.addListener(ModCapabilities::register);
        modBus.addListener(this::commonSetup);
        modBus.addListener(this::enqueueIMC);
        modBus.addListener(this::processIMC);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientSetup.init(modBus);
        }
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            com.otectus.immersivebrewing.guide.GuideHooks.installRepeatHandler(com.otectus.immersivebrewing.recipe.CatalogSearch::repeat);
        });
    }

    /** Optional sister-mod hooks, each behind a presence check so its classes load only when the mod is there (spec 17). */
    private void enqueueIMC(final InterModEnqueueEvent event) {
        if (ModList.get().isLoaded(SmithingIntegration.MOD_ID)) {
            SmithingIntegration.enqueueIMC();
        }
    }

    private void processIMC(final InterModProcessEvent event) {
        ImmersiveBrewingAPI.processIMC(event);
        AdapterRegistry.freeze();
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
