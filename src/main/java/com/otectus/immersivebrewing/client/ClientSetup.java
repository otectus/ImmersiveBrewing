package com.otectus.immersivebrewing.client;

import com.otectus.immersivebrewing.client.render.AlembicRenderer;
import com.otectus.immersivebrewing.client.render.KettleRenderer;
import com.otectus.immersivebrewing.client.render.MortarRenderer;
import com.otectus.immersivebrewing.client.screen.AlembicScreen;
import com.otectus.immersivebrewing.client.screen.BatchCarrierScreen;
import com.otectus.immersivebrewing.client.screen.KettleScreen;
import com.otectus.immersivebrewing.client.screen.LabelScreen;
import com.otectus.immersivebrewing.client.screen.MortarScreen;
import com.otectus.immersivebrewing.client.screen.NotebookScreen;
import com.otectus.immersivebrewing.client.sound.BrewingSounds;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.guide.GuideHooks;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.registry.ModBlockEntities;
import com.otectus.immersivebrewing.registry.ModMenus;
import com.otectus.immersivebrewing.registry.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Client wiring, reached from the mod constructor only through {@code DistExecutor}. */
public final class ClientSetup {

    public static void init(IEventBus modBus) {
        modBus.addListener(ClientSetup::onClientSetup);
        modBus.addListener((net.minecraftforge.client.event.ModelEvent.RegisterAdditional event) ->
                event.register(new net.minecraft.resources.ResourceLocation("immersive_brewing", "block/presentation_assets")));
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.RenderLevelStageEvent event) -> {
            if(event.getStage()==net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS)
                com.otectus.immersivebrewing.client.render.ApparatusBits.beginFrame();
        });
        MinecraftForge.EVENT_BUS.addListener(com.otectus.immersivebrewing.client.render.WorkshopArmRenderer::renderStage);
        modBus.addListener(Keys::register);
        // GeckoLib rigs and the brewer's body poses (ADR-7).
        com.otectus.immersivebrewing.client.presentation.Presentation.init(modBus);
        modBus.addListener(com.otectus.immersivebrewing.client.workshop.WorkshopKeys::register);
        MinecraftForge.EVENT_BUS.addListener(com.otectus.immersivebrewing.client.workshop.ClientWorkshop::tick);
        MinecraftForge.EVENT_BUS.addListener(com.otectus.immersivebrewing.client.workshop.ClientWorkshop::onFov);
        MinecraftForge.EVENT_BUS.addListener(com.otectus.immersivebrewing.client.workshop.ClientWorkshop::onAngles);
        // While working at a station the hands belong to the apparatus: no first-person hand or held item over it, and no
        // vanilla block outline competing with the part outline.
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.RenderHandEvent event) -> {
            if (com.otectus.immersivebrewing.client.workshop.FocusCoordinatorBridge.hasOtherOwner(
                    com.otectus.immersivebrewing.client.workshop.ClientWorkshop.OWNER_ID)) return;
            if (Minecraft.getInstance().screen instanceof com.otectus.immersivebrewing.client.workshop.WorkshopScreen
                    || com.otectus.immersivebrewing.client.workshop.WorkshopCamera.overriding()) event.setCanceled(true);
        });
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.RenderHighlightEvent.Block event) -> {
            if (com.otectus.immersivebrewing.client.workshop.FocusCoordinatorBridge.hasOtherOwner(
                    com.otectus.immersivebrewing.client.workshop.ClientWorkshop.OWNER_ID)) return;
            if (Minecraft.getInstance().screen instanceof com.otectus.immersivebrewing.client.workshop.WorkshopScreen) event.setCanceled(true);
        });
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.ClientPlayerNetworkEvent.Clone event) ->
                com.otectus.immersivebrewing.client.workshop.ClientWorkshop.clear());
        MinecraftForge.EVENT_BUS.addListener(com.otectus.immersivebrewing.client.workshop.ClientWorkshop::renderOutlines);
        MinecraftForge.EVENT_BUS.addListener(com.otectus.immersivebrewing.client.workshop.WorkshopScreen::onOverlay);
        modBus.addListener((RegisterGuiOverlaysEvent event) -> StationNotices.register(event));
        modBus.addListener((RegisterGuiOverlaysEvent event) -> StationInspection.register(event));
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.level.LevelEvent.Unload event) -> {
            if (event.getLevel().isClientSide()) {
                // A dimension change or disconnect: nothing may stay framed, held or in flight.
                com.otectus.immersivebrewing.client.workshop.ClientWorkshop.clear();
                clearPresentation();
            }
        });
        modBus.addListener(ClientSetup::registerRenderers);
        modBus.addListener(ClientSetup::registerParticles);
        MinecraftForge.EVENT_BUS.addListener(ClientSetup::onLogout);
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.ClientTickEvent event) -> {
            if (event.phase == net.minecraftforge.event.TickEvent.Phase.END) ClientPacketHandler.tickSync();
        });
        MinecraftForge.EVENT_BUS.addListener(Keys::tick);
        MinecraftForge.EVENT_BUS.addListener(com.otectus.immersivebrewing.client.sound.StationSoundManager::tick);
        modBus.addListener((net.minecraftforge.client.event.RegisterClientReloadListenersEvent event) -> {
            event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager -> clearPresentation());
            event.registerReloadListener(com.otectus.immersivebrewing.client.presentation.PresentationProfiles.LISTENER);
        });
        GuideHooks.installJournalHandler(request -> {
            var mc=Minecraft.getInstance();
            var key=com.otectus.immersivebrewing.recipe.PlanKey.parse(request.plan());
            var focused=com.otectus.immersivebrewing.client.workshop.ClientWorkshop.focus();
            long epoch = ClientPacketHandler.committedSyncEpoch();
            int reqId = ClientPacketHandler.nextClientRequestId();
            if(mc.player!=null&&mc.player.containerMenu instanceof com.otectus.immersivebrewing.menu.KettleMenu menu&&key!=null) {
                com.otectus.immersivebrewing.network.ModNetwork.sendToServer(
                        new com.otectus.immersivebrewing.network.packet.SelectPlanC2S(menu.pos(), epoch, menu.containerId, 0, reqId, key, request.servings()));
            } else if(focused!=null&&key!=null&&com.otectus.immersivebrewing.client.workshop.ClientWorkshop.kind()==com.otectus.immersivebrewing.workshop.WorkshopKind.KETTLE) {
                com.otectus.immersivebrewing.network.ModNetwork.sendToServer(
                        new com.otectus.immersivebrewing.network.packet.SelectPlanC2S(focused, epoch, com.otectus.immersivebrewing.menu.StationMenu.FOCUS_MENU_ID,
                                com.otectus.immersivebrewing.client.workshop.ClientWorkshop.epoch(), reqId, key, request.servings()));
            } else StationNotices.show(net.minecraft.network.chat.Component.translatable("staging.immersive_brewing.open_station"),true);
        });
        GuideHooks.install((otherHand, hand) -> {
            Minecraft mc = Minecraft.getInstance();
            // A finished potion in the other hand keeps priority: its label editor (unchanged gesture and validation).
            if (BrewingMetadata.read(otherHand).isPresent()) {
                if (mc.screen instanceof com.otectus.immersivebrewing.client.workshop.WorkshopScreen) {
                    com.otectus.immersivebrewing.client.workshop.ClientWorkshop.returnToCurrent();
                }
                mc.setScreen(new LabelScreen(otherHand, hand));
            }
            else com.otectus.immersivebrewing.client.guide.NotebookBook.openFromItem();
        });
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        // The demonstrations exist only with Ponder (an optional client library): its classes load only behind this check.
        if (com.otectus.immersivebrewing.client.presentation.OptionalLibraries.ponder()) {
            event.enqueueWork(com.otectus.immersivebrewing.client.compat.ponder.BrewingPonder::init);
        }
        event.enqueueWork(() -> {
            MenuScreens.register(ModMenus.KETTLE.get(), KettleScreen::new);
            MenuScreens.register(ModMenus.MORTAR.get(), MortarScreen::new);
            MenuScreens.register(ModMenus.ALEMBIC.get(), AlembicScreen::new);
            MenuScreens.register(ModMenus.BATCH_CARRIER.get(), BatchCarrierScreen::new);
            MenuScreens.register(ModMenus.APOTHECARY_RACK.get(), com.otectus.immersivebrewing.client.screen.ApothecaryRackScreen::new);
            com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity.clientRemoved =
                    com.otectus.immersivebrewing.client.render.ApothecaryRackRenderer::remove;
            com.otectus.immersivebrewing.blockentity.StationBlockEntity.clientEffects = station -> {
                // A demonstration's stations (Ponder's own level) make no world sounds or particles.
                if (com.otectus.immersivebrewing.client.presentation.PresentationClock.isPreview(station.getLevel())) return;
                com.otectus.immersivebrewing.client.sound.StationSoundManager.observe(station);
                com.otectus.immersivebrewing.client.particle.StationParticles.tick(station);
            };
            com.otectus.immersivebrewing.blockentity.StationBlockEntity.clientRemoved = station -> {
                com.otectus.immersivebrewing.client.workshop.PracticeBench.stationRemoved(station);
                com.otectus.immersivebrewing.client.presentation.StationVisualCache.remove(station.getLevel().dimension().location().toString(), station.getBlockPos().asLong());
                com.otectus.immersivebrewing.client.sound.StationSoundManager.remove(station.getBlockPos());
                com.otectus.immersivebrewing.client.particle.StationParticles.remove(station.getBlockPos().asLong());
                com.otectus.immersivebrewing.client.workshop.WorkshopTransfers.remove(station.getBlockPos());
                com.otectus.immersivebrewing.client.presentation.KettleSurface.remove(station.getBlockPos());
                com.otectus.immersivebrewing.client.presentation.ToolMotion.remove(station.getBlockPos());
                com.otectus.immersivebrewing.client.render.MortarRenderer.remove(station.getBlockPos());
            };
            com.otectus.immersivebrewing.network.packet.StationVisualS2C.clientHandler = packet -> {
                var level = Minecraft.getInstance().level;
                if (level != null && level.dimension().location().equals(packet.dimension())
                        && level.hasChunkAt(packet.pos()) && level.getBlockEntity(packet.pos())
                        instanceof com.otectus.immersivebrewing.blockentity.StationBlockEntity station) {
                    station.acceptVisual(packet.dimension(), packet.visual(), packet.stateRevision());
                }
            };
            com.otectus.immersivebrewing.network.packet.StationEffectEvent.clientHandler = effectEvent -> {
                com.otectus.immersivebrewing.client.sound.StationSoundManager.accepted(effectEvent);
                com.otectus.immersivebrewing.client.workshop.ClientWorkshop.onEffect(effectEvent);
                com.otectus.immersivebrewing.client.presentation.Presentation.effect(effectEvent);
            };
            com.otectus.immersivebrewing.network.packet.WorkshopFocusS2C.clientHandler = com.otectus.immersivebrewing.client.workshop.ClientWorkshop::onFocus;
            com.otectus.immersivebrewing.network.packet.WorkshopSnapshotS2C.clientHandler = com.otectus.immersivebrewing.client.workshop.ClientWorkshop::onSnapshot;
            com.otectus.immersivebrewing.network.packet.WorkshopAckS2C.clientHandler = com.otectus.immersivebrewing.client.workshop.ClientWorkshop::onAck;
            net.minecraft.client.renderer.item.ItemProperties.register(com.otectus.immersivebrewing.registry.ModItems.BATCH_CARRIER.get(),
                    com.otectus.immersivebrewing.ImmersiveBrewing.id("strapped"),
                    (stack, level, entity, seed) -> com.otectus.immersivebrewing.item.BatchCarrierItem.strapped(stack) ? 1F : 0F);
        });
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.BREWERS_KETTLE.get(), KettleRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.APOTHECARY_MORTAR.get(), MortarRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.ALEMBIC.get(), AlembicRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.APOTHECARY_RACK.get(), com.otectus.immersivebrewing.client.render.ApothecaryRackRenderer::new);
    }

    private static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.STEAM.get(), s -> com.otectus.immersivebrewing.client.particle.BrewingParticle.provider(s, com.otectus.immersivebrewing.client.particle.BrewingParticle.Kind.STEAM));
        event.registerSpriteSet(ModParticles.BUBBLE.get(), s -> com.otectus.immersivebrewing.client.particle.BrewingParticle.provider(s, com.otectus.immersivebrewing.client.particle.BrewingParticle.Kind.BUBBLE));
        event.registerSpriteSet(ModParticles.DROPLET.get(), s -> com.otectus.immersivebrewing.client.particle.BrewingParticle.provider(s, com.otectus.immersivebrewing.client.particle.BrewingParticle.Kind.DROPLET));
        event.registerSpriteSet(ModParticles.DUST.get(), s -> com.otectus.immersivebrewing.client.particle.BrewingParticle.provider(s, com.otectus.immersivebrewing.client.particle.BrewingParticle.Kind.DUST));
        event.registerSpriteSet(ModParticles.CHIP.get(), s -> com.otectus.immersivebrewing.client.particle.BrewingParticle.provider(s, com.otectus.immersivebrewing.client.particle.BrewingParticle.Kind.CHIP));
        event.registerSpriteSet(ModParticles.EMBER.get(), s -> com.otectus.immersivebrewing.client.particle.BrewingParticle.provider(s, com.otectus.immersivebrewing.client.particle.BrewingParticle.Kind.EMBER));
        event.registerSpriteSet(ModParticles.GLINT.get(), s -> com.otectus.immersivebrewing.client.particle.BrewingParticle.provider(s, com.otectus.immersivebrewing.client.particle.BrewingParticle.Kind.GLINT));
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientPacketHandler.resetDefinitions();
        ClientSession.clear();
        com.otectus.immersivebrewing.client.workshop.PracticeBench.clear();
        com.otectus.immersivebrewing.client.workshop.ClientWorkshop.clear();
        ClientGuide.clear();
        BrewingSounds.stop();
        clearPresentation();
    }

    private static void clearPresentation() {
        BrewingSounds.stop();
        com.otectus.immersivebrewing.client.sound.StationSoundManager.clear();
        KettleRenderer.clearPresentationCache();
        com.otectus.immersivebrewing.client.render.MortarRenderer.clearPresentationCache();
        com.otectus.immersivebrewing.client.render.ApparatusBits.clearHands();
        // A reload while holding a tool: the presentation rebuilds; the hand lets go so no lease or press is left stuck.
        if (com.otectus.immersivebrewing.client.workshop.ClientWorkshop.focus() != null) {
            com.otectus.immersivebrewing.client.workshop.ClientWorkshop.putDown();
            com.otectus.immersivebrewing.client.workshop.ClientWorkshop.dropCarry();
        }
        com.otectus.immersivebrewing.client.render.ApothecaryRackRenderer.clear();
        com.otectus.immersivebrewing.client.particle.StationParticles.clear();
    }

    private ClientSetup() {}
}
