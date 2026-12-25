package com.otectus.immersivebrewing.event;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.data.BrewingDataLoader;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.guide.PlayerGuide;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.recipe.BrewingTippedArrowRecipe;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.session.SessionManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Optional;

/**
 * Server lifecycle wiring on the NeoForge bus (spec 20.4).
 */
@EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class CommonEvents {
    public static final ResourceLocation TIPPED_ARROW = ResourceLocation.fromNamespaceAndPath("minecraft", "tipped_arrow");
    private static volatile boolean tippedArrowOverrideActive = true;

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new BrewingDataLoader(event.getConditionContext()));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        SessionManager.tick(event.getServer());
        com.otectus.immersivebrewing.recipe.CatalogSearch.tick(event.getServer());
        com.otectus.immersivebrewing.interaction.WorkshopPresence.tick(event.getServer());
        com.otectus.immersivebrewing.interaction.WorkshopIntents.tick(event.getServer());
        com.otectus.immersivebrewing.workshop.WorkshopMetrics.endTick();
    }

    @SubscribeEvent
    public static void onServerStarting(net.neoforged.neoforge.event.server.ServerStartingEvent event) {
        BrewingDataLoader.applyServerConfig(event.getServer(), false, false);
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        checkTippedArrowOverride(event.getServer());
        BrewingDataLoader.applyServerConfig(event.getServer(), false, true);
        if (BrewingStandBlockEntity.FUEL_USES != ServerConfig.fuelChargesPerBlazePowder()) {
            ImmersiveBrewing.LOGGER.info("Immersive Brewing: the brewing stand gives {} brews per blaze powder; the burner is configured for {} charges",
                    BrewingStandBlockEntity.FUEL_USES, ServerConfig.fuelChargesPerBlazePowder());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        SessionManager.sealAll(event.getServer(), "session.immersive_brewing.end.server_stopping");
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SessionManager.clear();
        com.otectus.immersivebrewing.interaction.WorkshopPresence.clear();
        com.otectus.immersivebrewing.interaction.WorkshopIntents.clear();
        com.otectus.immersivebrewing.recipe.CatalogSearch.clear();
        com.otectus.immersivebrewing.blockentity.BatchStaging.clear();
        com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity.clearRackPreviews();
        BrewingStandGuard.clear();
        PlanIndex.invalidate();
        BrewingDataLoader.reset();
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        MinecraftServer server = event.getPlayerList().getServer();
        if (event.getPlayer() == null) {
            SessionManager.sealAll(server, "session.immersive_brewing.end.reload");
            checkTippedArrowOverride(server);
            com.otectus.immersivebrewing.network.SyncCodec.SyncBundle bundle = BrewingDataLoader.revalidateAfterDatapackSync(server);
            ModNetwork.syncAllPlayers(server, bundle);
        } else {
            ModNetwork.syncDefinitions(event.getPlayer(), BrewingDefinitions.server());
            PlayerGuide.sync(event.getPlayer());
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            com.otectus.immersivebrewing.recipe.CatalogSearch.leave(player);
            com.otectus.immersivebrewing.blockentity.BatchStaging.forget(player.getUUID());
            com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity.forgetRackPreview(player.getUUID());
            BrewingStandGuard.forget(player.getUUID());
            SessionManager.sealPlayer(player, "session.immersive_brewing.end.disconnected");
            com.otectus.immersivebrewing.interaction.WorkshopPresence.drop(player);
            com.otectus.immersivebrewing.interaction.WorkshopIntents.forget(player.getUUID());
            ModNetwork.forgetRetryThrottle(player.getUUID());
        }
    }

    /** Damage immediately releases focus and every held tool (handoff 4); the batch is protected by the normal policy. */
    @SubscribeEvent
    public static void onHurt(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getNewDamage() > 0
                && com.otectus.immersivebrewing.interaction.WorkshopPresence.of(player.getUUID()) != null) {
            com.otectus.immersivebrewing.interaction.WorkshopPresence.leave(player, "workshop.immersive_brewing.focus.end.hurt");
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SessionManager.sealPlayer(player, "session.immersive_brewing.end.died");
            com.otectus.immersivebrewing.interaction.WorkshopPresence.leave(player, "workshop.immersive_brewing.focus.end.died");
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SessionManager.sealPlayer(player, "session.immersive_brewing.end.dimension");
            com.otectus.immersivebrewing.interaction.WorkshopPresence.leave(player, "workshop.immersive_brewing.focus.end.dimension");
        }
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) SessionManager.sealChunk(level, event.getChunk().getPos());
    }

    @SubscribeEvent
    public static void onPickup(ItemEntityPickupEvent.Post event) {
        grantIfStation(event.getPlayer(), event.getOriginalStack());
    }

    @SubscribeEvent
    public static void onCrafted(PlayerEvent.ItemCraftedEvent event) {
        grantIfStation(event.getEntity(), event.getCrafting());
    }

    private static void grantIfStation(net.minecraft.world.entity.player.Player player, ItemStack stack) {
        if (!(player instanceof ServerPlayer sp)) return;
        if (stack.is(ModItems.APOTHECARY_MORTAR.get()) || stack.is(ModItems.BREWERS_KETTLE.get())) PlayerGuide.grantNotebookOnce(sp);
    }

    public static void checkTippedArrowOverride(MinecraftServer server) {
        Optional<RecipeHolder<?>> recipe = server.getRecipeManager().byKey(TIPPED_ARROW);
        tippedArrowOverrideActive = recipe.isPresent() && recipe.get().value() instanceof BrewingTippedArrowRecipe;
        if (!tippedArrowOverrideActive) {
            ImmersiveBrewing.LOGGER.warn("Immersive Brewing: {} is not this mod's recipe ({}); tipped arrows crafted from graded potions will not keep their quality",
                    TIPPED_ARROW, recipe.map(r -> r.value().getClass().getName()).orElse("missing"));
        }
    }

    public static boolean tippedArrowOverrideActive() {
        return tippedArrowOverrideActive;
    }

    private CommonEvents() {}
}
