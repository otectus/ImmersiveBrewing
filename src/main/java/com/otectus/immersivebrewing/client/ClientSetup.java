package com.otectus.immersivebrewing.client;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.render.AlembicRenderer;
import com.otectus.immersivebrewing.client.render.ApothecaryRackRenderer;
import com.otectus.immersivebrewing.client.render.ApparatusBits;
import com.otectus.immersivebrewing.client.render.KettleRenderer;
import com.otectus.immersivebrewing.client.render.MortarRenderer;
import com.otectus.immersivebrewing.client.render.WorkshopArmRenderer;
import com.otectus.immersivebrewing.client.screen.AlembicScreen;
import com.otectus.immersivebrewing.client.screen.ApothecaryRackScreen;
import com.otectus.immersivebrewing.client.screen.BatchCarrierScreen;
import com.otectus.immersivebrewing.client.screen.KettleScreen;
import com.otectus.immersivebrewing.client.screen.LabelScreen;
import com.otectus.immersivebrewing.client.screen.MortarScreen;
import com.otectus.immersivebrewing.client.sound.BrewingSounds;
import com.otectus.immersivebrewing.client.sound.StationSoundManager;
import com.otectus.immersivebrewing.client.workshop.ClientWorkshop;
import com.otectus.immersivebrewing.client.workshop.FocusCoordinatorBridge;
import com.otectus.immersivebrewing.client.workshop.PracticeBench;
import com.otectus.immersivebrewing.client.workshop.WorkshopCamera;
import com.otectus.immersivebrewing.client.workshop.WorkshopKeys;
import com.otectus.immersivebrewing.client.workshop.WorkshopScreen;
import com.otectus.immersivebrewing.client.workshop.WorkshopTransfers;
import com.otectus.immersivebrewing.guide.GuideHooks;
import com.otectus.immersivebrewing.menu.KettleMenu;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.RackPreviewS2C;
import com.otectus.immersivebrewing.network.packet.SelectPlanC2S;
import com.otectus.immersivebrewing.network.packet.StationEffectEvent;
import com.otectus.immersivebrewing.network.packet.StationVisualS2C;
import com.otectus.immersivebrewing.network.packet.WorkshopAckS2C;
import com.otectus.immersivebrewing.network.packet.WorkshopFocusS2C;
import com.otectus.immersivebrewing.network.packet.WorkshopSnapshotS2C;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.recipe.PlanKey;
import com.otectus.immersivebrewing.recipe.adapter.RegistryQuery;
import com.otectus.immersivebrewing.registry.ModBlockEntities;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.registry.ModMenus;
import com.otectus.immersivebrewing.registry.ModParticles;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Client wiring, reached from the mod constructor only on the client dist. */
public final class ClientSetup {

    public static void init(IEventBus modBus) {
        RegistryQuery.setClientBrewingSupplier(() -> Minecraft.getInstance().level != null ? Minecraft.getInstance().level.potionBrewing() : null);
        modBus.addListener(ClientSetup::onClientSetup);
        modBus.addListener(ClientSetup::registerScreens);
        modBus.addListener((ModelEvent.RegisterAdditional event) ->
                event.register(ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(ImmersiveBrewing.MOD_ID, "block/presentation_assets"))));
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
                ApparatusBits.beginFrame();
            }
        });
        NeoForge.EVENT_BUS.addListener(WorkshopArmRenderer::renderStage);
        modBus.addListener(Keys::register);
        // GeckoLib rigs and the brewer's body poses (ADR-7).
        com.otectus.immersivebrewing.client.presentation.Presentation.init(modBus);
        modBus.addListener(WorkshopKeys::register);
        NeoForge.EVENT_BUS.addListener(ClientWorkshop::tick);
        NeoForge.EVENT_BUS.addListener(ClientWorkshop::onFov);
        NeoForge.EVENT_BUS.addListener(ClientWorkshop::onAngles);
        // While working at a station the hands belong to the apparatus: no first-person hand or held item over it, and no
        // vanilla block outline competing with the part outline.
        NeoForge.EVENT_BUS.addListener((RenderHandEvent event) -> {
            if (FocusCoordinatorBridge.hasOtherOwner(ClientWorkshop.OWNER_ID)) return;
            if (Minecraft.getInstance().screen instanceof WorkshopScreen || WorkshopCamera.overriding()) {
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderHighlightEvent.Block event) -> {
            if (FocusCoordinatorBridge.hasOtherOwner(ClientWorkshop.OWNER_ID)) return;
            if (Minecraft.getInstance().screen instanceof WorkshopScreen) {
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.Clone event) -> ClientWorkshop.clear());
        NeoForge.EVENT_BUS.addListener(ClientWorkshop::renderOutlines);
        NeoForge.EVENT_BUS.addListener(WorkshopScreen::onOverlay);
        modBus.addListener((RegisterGuiLayersEvent event) -> StationNotices.register(event));
        modBus.addListener((RegisterGuiLayersEvent event) -> StationInspection.register(event));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel().isClientSide()) {
                // A dimension change or disconnect: nothing may stay framed, held or in flight.
                ClientWorkshop.clear();
                clearPresentation();
            }
        });
        modBus.addListener(ClientSetup::registerRenderers);
        modBus.addListener(ClientSetup::registerParticles);
        NeoForge.EVENT_BUS.addListener(ClientSetup::onLogout);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> ClientPacketHandler.tickSync());
        NeoForge.EVENT_BUS.addListener(Keys::tick);
        NeoForge.EVENT_BUS.addListener(StationSoundManager::tick);
        modBus.addListener((RegisterClientReloadListenersEvent event) -> {
            event.registerReloadListener((ResourceManagerReloadListener) manager -> clearPresentation());
            event.registerReloadListener(com.otectus.immersivebrewing.client.presentation.PresentationProfiles.LISTENER);
        });
        GuideHooks.installJournalHandler(request -> {
            var mc = Minecraft.getInstance();
            var key = PlanKey.parse(request.plan());
            var focused = ClientWorkshop.focus();
            long epoch = ClientPacketHandler.committedSyncEpoch();
            int reqId = ClientPacketHandler.nextClientRequestId();
            if (mc.player != null && mc.player.containerMenu instanceof KettleMenu menu && key != null) {
                ModNetwork.sendToServer(new SelectPlanC2S(menu.pos(), epoch, menu.containerId, 0, reqId, key, request.servings()));
            } else if (focused != null && key != null && ClientWorkshop.kind() == WorkshopKind.KETTLE) {
                ModNetwork.sendToServer(new SelectPlanC2S(focused, epoch, StationMenu.FOCUS_MENU_ID,
                        ClientWorkshop.epoch(), reqId, key, request.servings()));
            } else {
                StationNotices.show(Component.translatable("staging.immersive_brewing.open_station"), true);
            }
        });
        GuideHooks.install((otherHand, hand) -> {
            Minecraft mc = Minecraft.getInstance();
            // A finished potion in the other hand keeps priority: its label editor (unchanged gesture and validation).
            if (BrewingMetadata.read(otherHand).isPresent()) {
                if (mc.screen instanceof WorkshopScreen) {
                    ClientWorkshop.returnToCurrent();
                }
                mc.setScreen(new LabelScreen(otherHand, hand));
            } else {
                com.otectus.immersivebrewing.client.guide.NotebookBook.openFromItem();
            }
        });
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        // The demonstrations exist only with Ponder (an optional client library): its classes load only behind this check.
        if (com.otectus.immersivebrewing.client.presentation.OptionalLibraries.ponder()) {
            event.enqueueWork(com.otectus.immersivebrewing.client.compat.ponder.BrewingPonder::init);
        }
        event.enqueueWork(() -> {
            com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity.clientRemoved = ApothecaryRackRenderer::remove;
            com.otectus.immersivebrewing.blockentity.StationBlockEntity.clientEffects = station -> {
                // A demonstration's stations (Ponder's own level) make no world sounds or particles.
                if (com.otectus.immersivebrewing.client.presentation.PresentationClock.isPreview(station.getLevel())) return;
                StationSoundManager.observe(station);
                com.otectus.immersivebrewing.client.particle.StationParticles.tick(station);
            };
            com.otectus.immersivebrewing.blockentity.StationBlockEntity.clientRemoved = station -> {
                PracticeBench.stationRemoved(station);
                com.otectus.immersivebrewing.client.presentation.StationVisualCache.remove(
                        station.getLevel().dimension().location().toString(), station.getBlockPos().asLong());
                StationSoundManager.remove(station.getBlockPos());
                com.otectus.immersivebrewing.client.particle.StationParticles.remove(station.getBlockPos().asLong());
                WorkshopTransfers.remove(station.getBlockPos());
                com.otectus.immersivebrewing.client.presentation.KettleSurface.remove(station.getBlockPos());
                com.otectus.immersivebrewing.client.presentation.ToolMotion.remove(station.getBlockPos());
                MortarRenderer.remove(station.getBlockPos());
            };
            StationVisualS2C.clientHandler = packet -> {
                var level = Minecraft.getInstance().level;
                if (level != null && level.dimension().location().equals(packet.dimension())
                        && level.hasChunkAt(packet.pos())
                        && level.getBlockEntity(packet.pos()) instanceof com.otectus.immersivebrewing.blockentity.StationBlockEntity station) {
                    station.acceptVisual(packet.dimension(), packet.visual(), packet.stateRevision());
                }
            };
            StationEffectEvent.clientHandler = effectEvent -> {
                StationSoundManager.accepted(effectEvent);
                ClientWorkshop.onEffect(effectEvent);
                com.otectus.immersivebrewing.client.presentation.Presentation.effect(effectEvent);
            };
            WorkshopFocusS2C.clientHandler = ClientWorkshop::onFocus;
            WorkshopSnapshotS2C.clientHandler = ClientWorkshop::onSnapshot;
            WorkshopAckS2C.clientHandler = ClientWorkshop::onAck;
            RackPreviewS2C.clientHandler = ClientPacketHandler::rackPreview;
            ItemProperties.register(ModItems.BATCH_CARRIER.get(),
                    ImmersiveBrewing.id("strapped"),
                    (stack, level, entity, seed) -> com.otectus.immersivebrewing.item.BatchCarrierItem.strapped(stack) ? 1F : 0F);
        });
    }

    private static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.KETTLE.get(), KettleScreen::new);
        event.register(ModMenus.MORTAR.get(), MortarScreen::new);
        event.register(ModMenus.ALEMBIC.get(), AlembicScreen::new);
        event.register(ModMenus.BATCH_CARRIER.get(), BatchCarrierScreen::new);
        event.register(ModMenus.APOTHECARY_RACK.get(), ApothecaryRackScreen::new);
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.BREWERS_KETTLE.get(), KettleRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.APOTHECARY_MORTAR.get(), MortarRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.ALEMBIC.get(), AlembicRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.APOTHECARY_RACK.get(), ApothecaryRackRenderer::new);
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
        PracticeBench.clear();
        ClientWorkshop.clear();
        ClientGuide.clear();
        BrewingSounds.stop();
        clearPresentation();
    }

    private static void clearPresentation() {
        BrewingSounds.stop();
        StationSoundManager.clear();
        KettleRenderer.clearPresentationCache();
        MortarRenderer.clearPresentationCache();
        ApparatusBits.clearHands();
        // A reload while holding a tool: the presentation rebuilds; the hand lets go so no lease or press is left stuck.
        if (ClientWorkshop.focus() != null) {
            ClientWorkshop.putDown();
            ClientWorkshop.dropCarry();
        }
        ApothecaryRackRenderer.clear();
        com.otectus.immersivebrewing.client.particle.StationParticles.clear();
    }

    private ClientSetup() {}
}
