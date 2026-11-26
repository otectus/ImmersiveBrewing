package com.otectus.immersivebrewing.smoketest;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.serialization.JsonOps;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.client.StationNotices;
import com.otectus.immersivebrewing.client.guide.NotebookBook;
import com.otectus.immersivebrewing.client.screen.KettlePlanScreen;
import com.otectus.immersivebrewing.client.workshop.ClientWorkshop;
import com.otectus.immersivebrewing.client.workshop.WorkshopCamera;
import com.otectus.immersivebrewing.client.workshop.WorkshopKeys;
import com.otectus.immersivebrewing.client.workshop.WorkshopScreen;
import com.otectus.immersivebrewing.client.workshop.host.DiegesisClientHost;
import com.otectus.immersivebrewing.client.workshop.host.SeeThroughItems;
import com.otectus.immersivebrewing.client.workshop.host.StationScenes;
import com.otectus.immersivebrewing.client.workshop.host.WorkshopHosts;
import com.otectus.immersivebrewing.config.BrewingMode;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.integration.diegesis.BrewingStations;
import com.otectus.immersivebrewing.integration.diegesis.HostPreference;
import com.otectus.immersivebrewing.interaction.WorkshopPresence;
import com.otectus.immersivebrewing.registry.ModBlocks;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.workshop.StationSceneOptions;
import com.otectus.immersivebrewing.workshop.WorkshopAction;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.scene.SceneDefinition;
import com.pockyl.diegesis.api.station.MenuBinding;
import com.pockyl.diegesis.api.station.StationContext;
import com.pockyl.diegesis.impl.client.ClientStation;
import com.pockyl.diegesis.impl.server.StationManager;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.add;
import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.checks;
import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.server;
import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.shot;
import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.ticks;
import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.use;
import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.waited;
import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.workshop;

/**
 * The edges of the presentation host boundary (ADR-6) an ordinary walkthrough does not reach: what opens over a view at each
 * station (the drawer, the planner, JEI's pages, the Notebook) and the view returning when it closes; a view opened again while
 * its camera flies back; a station another player already works at; another mod taking the event the library opens from; no
 * clear way to the shot; Brewing's notices at another mod's Diegesis station; see-through hints of every kind of item; and
 * (variant {@code hostfailure}) the library failing in the middle of a view.
 *
 * <p>The second player is a server-side one. Test-only: it reads library internals ({@code com.pockyl.diegesis.impl}) and reaches
 * two of Brewing's own private methods by reflection. Never shipped.</p>
 */
@Mod.EventBusSubscriber(modid = SmokeTestAgent.MOD_ID, value = Dist.CLIENT)
final class HostEdgeChecks {
    private static final ResourceLocation STAND = new ResourceLocation(SmokeTestAgent.MOD_ID, "brewing_stand");
    /** Whether the agent's brewing stand station opens (only while its own check runs). */
    private static boolean standOpens;
    /** The station whose library start another mod takes, and what was seen of it. */
    @Nullable
    private static volatile BlockPos taken;
    private static final AtomicInteger CLIENT_TAKEN = new AtomicInteger(), SERVER_USES = new AtomicInteger();
    private static volatile FakePlayer neighbour;
    private static int epoch;
    private static double cameraSeconds;

    /**
     * Another mod's station: the vanilla brewing stand worked through its own menu, as mods for such stations register it. With
     * Hands-On Vanilla installed the stand is that mod's own, and the checks run at the real thing.
     */
    static void registerStand() {
        if (ModList.get().isLoaded("handson_vanilla")) return;
        Diegesis.station(STAND).block(() -> Blocks.BREWING_STAND).menu(MenuBinding.of(MenuType.BREWING_STAND).build())
                .openWhen((player, pos, state) -> standOpens).register();
    }

    /** Another mod's listener that takes the event Brewing starts a library session with, on the client, before the library. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void takeTheUse(PlayerInteractEvent.RightClickBlock event) {
        BlockPos pos = taken;
        if (pos == null || !pos.equals(event.getPos())) return;
        if (!event.getLevel().isClientSide()) {
            SERVER_USES.incrementAndGet();
        } else if (event.getHitVec().getLocation().equals(Vec3.atCenterOf(pos))) {
            // A player's own use names a point of the block's surface; only the session start names its centre.
            CLIENT_TAKEN.incrementAndGet();
            event.setCanceled(true);
        }
    }

    // ---- the plans ----

    /** For runs the Diegesis host presents. */
    static void cinematic(Minecraft mc, BlockPos pos) {
        stand(mc, pos);
        reopened(mc, pos);
        shared(mc, pos, "shared", new double[] {6, 0, 0}, new double[] {6, 0, 0}, true);
        shared(mc, pos, "shared_turned", new double[] {0, 0, 0}, new double[] {6, 0, 0}, false);
        takenUse(mc, pos);
        cut(mc, pos);
        // The regular check of the host preference falls into the tick of the hand-over, whichever of the two listeners is first.
        neverConfirmed(mc, pos, "late", 18);
        neverConfirmed(mc, pos, "late_again", 19);
    }

    /** For every full run; {@code library} says whether the Diegesis host is expected to present a station's views in it. */
    static void everywhere(Minecraft mc, BlockPos kettle, Predicate<WorkshopKind> library) {
        BlockPos rack = kettle.offset(4, 0, 0);
        add("overlay_rack_placed", ticks(5), () -> server(mc, (level, player) -> {
            level.setBlockAndUpdate(rack.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(rack, ModBlocks.APOTHECARY_RACK.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH));
        }));
        overlays(mc, "mortar", kettle.offset(-2, 0, 0), WorkshopKind.MORTAR, library.test(WorkshopKind.MORTAR));
        overlays(mc, "kettle", kettle, WorkshopKind.KETTLE, library.test(WorkshopKind.KETTLE));
        overlays(mc, "alembic", kettle.offset(2, 0, 0), WorkshopKind.ALEMBIC, library.test(WorkshopKind.ALEMBIC));
        overlays(mc, "rack", rack, WorkshopKind.RACK, library.test(WorkshopKind.RACK));
        // Another mod's Diegesis station needs Diegesis; the see-through hints are drawn with or without it (Brewing's own twin).
        if (ClientSmokeTest.libraryHosts()) otherModsStation(mc, kettle);
        add("edge_ghosts", ticks(2), () -> seeThrough(mc));
    }

    /** Variant {@code hostfailure}, last of all (the host stays off for the rest of the run). */
    static void failure(Minecraft mc, BlockPos pos) {
        stand(mc, pos);
        failsInTheMiddle(mc, pos);
    }

    private static void stand(Minecraft mc, BlockPos pos) {
        add("edge_setup", ticks(5), () -> {
            if (mc.screen != null) mc.setScreen(null);
            server(mc, (level, player) -> {
                player.getInventory().clearContent();
                player.removeAllEffects();
                level.setDayTime(6000);
                player.connection.teleport(pos.getX() + .5, pos.getY(), pos.getZ() + 2.5, 180, 30);
            });
        });
        add("edge_ready", ticks(20), () -> {});
    }

    // ---- what opens over a view ----

    /**
     * The drawer, the planner with JEI's recipe pages over it (the Kettle's) and the Notebook, opened from a view with its own keys:
     * the camera stays on the station meanwhile, and the view returns, in the same host, when they close.
     */
    private static void overlays(Minecraft mc, String station, BlockPos pos, WorkshopKind kind, boolean library) {
        String name = "overlay_" + station;
        stand(mc, pos);
        add(name + "_open", ticks(5), () -> use(mc, pos));
        add(name + "_view", settled(pos), () -> {});
        add(name + "_check", ticks(5), () -> {
            checks.put(name + "_host", WorkshopHosts.libraryOwns(pos) == library);
            presented(mc, name, pos);
            framed(mc, name, pos);
            shot(mc, name + "_view");
        });
        over(mc, name + "_drawer", pos, library, () -> press(mc, WorkshopKeys.DRAWER), () -> mc.screen instanceof AbstractContainerScreen<?>);
        if (kind == WorkshopKind.KETTLE) lateResults(mc, name + "_drawer", pos, () -> mc.screen instanceof AbstractContainerScreen<?>);
        back(mc, name + "_drawer", pos, library);
        if (kind == WorkshopKind.KETTLE) {
            String planner = name + "_planner";
            over(mc, planner, pos, library, () -> press(mc, WorkshopKeys.BOOK), () -> mc.screen instanceof KettlePlanScreen);
            if (ModList.get().isLoaded("jei")) {
                over(mc, planner + "_jei", pos, library, () -> VisualJeiPlugin.show("brewing"), () -> recipePages(mc));
                lateResults(mc, planner + "_jei", pos, () -> recipePages(mc));
                add(planner + "_jei_close", ticks(5), () -> close(mc));
                add(planner + "_jei_closed", () -> mc.screen instanceof KettlePlanScreen || waited(60),
                        () -> checks.put(planner + "_jei_back_to_planner", mc.screen instanceof KettlePlanScreen));
            }
            back(mc, planner, pos, library);
            lateResults(mc, planner, pos, () -> mc.screen instanceof WorkshopScreen && WorkshopHosts.libraryOwns(pos) == library);
        }
        over(mc, name + "_notebook", pos, library, () -> press(mc, WorkshopKeys.READ), NotebookBook::isOpen);
        back(mc, name + "_notebook", pos, library);
        leave(mc, name);
    }

    /** The server sends a search's results in parts; one that comes when nobody waits for the planner must not open it. */
    private static void lateResults(Minecraft mc, String name, BlockPos pos, BooleanSupplier undisturbed) {
        add(name + "_late_part", ticks(5), () -> server(mc, (level, player) -> ((BrewersKettleBlockEntity) level.getBlockEntity(pos)).sendPlans(player)));
        add(name + "_late_check", ticks(12), () -> {
            checks.put(name + "_late_results_open_nothing", undisturbed.getAsBoolean());
            server(mc, (level, player) -> checks.put(name + "_late_results_view_stays", WorkshopPresence.at(player, pos)));
        });
    }

    private static boolean recipePages(Minecraft mc) {
        return mc.screen != null && mc.screen.getClass().getName().equals("mezz.jei.gui.recipes.RecipesGui");
    }

    private static void press(Minecraft mc, KeyMapping key) {
        checks.put("overlay_key_handled_" + key.getName(), mc.screen instanceof WorkshopScreen && mc.screen.keyPressed(key.getKey().getValue(), 0, 0));
    }

    private static void over(Minecraft mc, String name, BlockPos pos, boolean library, Runnable open, BooleanSupplier shown) {
        add(name + "_ask", ticks(5), open);
        add(name + "_shown", () -> shown.getAsBoolean() || waited(100), () -> checks.put(name + "_opens", shown.getAsBoolean()));
        add(name + "_held", ticks(10), () -> {
            checks.put(name + "_view_held", library ? DiegesisClient.focusedStation().map(v -> v.pos().equals(pos)).orElse(false) : WorkshopCamera.active());
            framed(mc, name + "_over", pos);
            shot(mc, name);
        });
    }

    /** Closed in the tick, as a controller mod does, or (the Notebook) between frames, as a key or the server does. */
    private static void back(Minecraft mc, String name, BlockPos pos, boolean library) {
        add(name + "_close", ticks(5), () -> {
            if (name.endsWith("_notebook")) mc.tell(() -> close(mc));
            else close(mc);
        });
        add(name + "_back", () -> mc.screen instanceof WorkshopScreen && WorkshopHosts.settled(pos) || waited(120), () -> {});
        add(name + "_back_check", ticks(10), () -> {
            checks.put(name + "_returns", !ClientWorkshop.returning() && pos.equals(ClientWorkshop.focus()));
            checks.put(name + "_same_host", WorkshopHosts.libraryOwns(pos) == library);
            presented(mc, name, pos);
            framed(mc, name, pos);
            server(mc, (level, player) -> checks.put(name + "_server_view", WorkshopPresence.at(player, pos)));
        });
    }

    // ---- a view opened again while its camera flies back ----

    private static void reopened(Minecraft mc, BlockPos pos) {
        add("edge_reopen_open", ticks(5), () -> {
            cameraSeconds = ClientConfig.get(ClientConfig.CAMERA_SECONDS);
            ClientConfig.CAMERA_SECONDS.set(0.6);
            use(mc, pos);
        });
        add("edge_reopen_leave", settled(pos), () -> {
            checks.put("edge_reopen_first_session", WorkshopHosts.libraryOwns(pos));
            close(mc);
        });
        add("edge_reopen_again", ticks(2), () -> {
            checks.put("edge_reopen_on_the_way_back", WorkshopHosts.libraryBusy() && ClientWorkshop.focus() == null);
            use(mc, pos);
        });
        add("edge_reopen_settled", settled(pos), () -> {});
        add("edge_reopen_check", ticks(10), () -> {
            ClientSmokeTest.recordHost(checks, "reopened", pos, true);
            presented(mc, "edge_reopen", pos);
            framed(mc, "edge_reopen", pos);
            ClientConfig.CAMERA_SECONDS.set(cameraSeconds);
        });
        leave(mc, "edge_reopen");
    }

    // ---- a station another player already works at ----

    /**
     * A neighbour's session makes this client show the station with a shot {@code position} and {@code target} pixels away from
     * Brewing's fit. Looking the same way ({@code adopted}), the local player's session moves the library's camera onto the fit;
     * looking another way, the native host frames the view.
     */
    private static void shared(Minecraft mc, BlockPos pos, String name, double[] position, double[] target, boolean adopted) {
        add("edge_" + name + "_bind", ticks(5), () -> {
            checks.put("edge_" + name + "_not_shown_before", DiegesisClient.station(pos).isEmpty());
            checks.put("edge_" + name + "_shot_registered", register(mc, pos, position, target));
            server(mc, (level, player) -> {
                FakePlayer other = new FakePlayer(level, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), "Neighbour"));
                other.setPos(pos.getX() + 1.5, pos.getY(), pos.getZ() + 2);
                ((StationBlockEntity) level.getBlockEntity(pos)).openWorkingView(other);
                BrewingStations.issue(other, pos, WorkshopPresence.epoch(other.getUUID()));
                checks.put("edge_" + name + "_neighbour_works", StationManager.get(level.getServer()).openWithoutChannelCheck(other, pos));
                neighbour = other;
            });
        });
        add("edge_" + name + "_open", () -> DiegesisClient.station(pos).isPresent() || waited(60), () -> {
            checks.put("edge_" + name + "_station_shown", DiegesisClient.station(pos).isPresent());
            use(mc, pos);
        });
        add("edge_" + name + "_settled", settled(pos), () -> {});
        add("edge_" + name + "_check", ticks(20), () -> {
            if (adopted) {
                ClientSmokeTest.recordHost(checks, name, pos, true);
            } else {
                checks.put("edge_" + name + "_native", !WorkshopHosts.libraryOwns(pos) && WorkshopCamera.active());
                checks.put("edge_" + name + "_reason", "the station is already shown here with another shot".equals(WorkshopHosts.fallbackReason(pos)));
            }
            presented(mc, "edge_" + name, pos);
            framed(mc, "edge_" + name, pos);
            server(mc, (level, player) -> {
                checks.put("edge_" + name + "_both_views", WorkshopPresence.at(player, pos) && WorkshopPresence.at(neighbour, pos));
                var users = Diegesis.activeStation(level, pos).map(StationContext::users).orElse(java.util.List.of());
                checks.put("edge_" + name + "_sessions", users.contains(neighbour) && users.contains(player) == adopted);
            });
        });
        leave(mc, "edge_" + name);
        add("edge_" + name + "_neighbour_stays", ticks(2), () -> server(mc, (level, player) -> {
            checks.put("edge_" + name + "_neighbour_undisturbed", WorkshopPresence.at(neighbour, pos)
                    && Diegesis.activeStation(level, pos).map(s -> s.users().contains(neighbour)).orElse(false));
            WorkshopPresence.leave(neighbour, "");
        }));
        add("edge_" + name + "_gone", () -> DiegesisClient.station(pos).isEmpty() || waited(60), () ->
                checks.put("edge_" + name + "_station_gone", DiegesisClient.station(pos).isEmpty()));
    }

    /** Registers the Kettle's scene with the fitted shot moved by these pixels (Brewing's own scene loader, by reflection). */
    private static boolean register(Minecraft mc, BlockPos pos, double[] position, double[] target) {
        try {
            Direction facing = WorkshopCamera.facingAt(mc.level, pos);
            WorkshopCamera.Framing framing = framing(mc, pos, WorkshopKind.KETTLE);
            if (framing == null) return false;
            Method options = StationScenes.class.getDeclaredMethod("options", BlockPos.class, Direction.class, WorkshopCamera.Framing.class, double.class);
            options.setAccessible(true);
            double aspect = (double) mc.getWindow().getWidth() / mc.getWindow().getHeight();
            var fitted = (StationSceneOptions.Options) options.invoke(null, pos, facing, framing, aspect);
            StationSceneOptions.Shot shot = fitted.working();
            var moved = new StationSceneOptions.Options(fitted.transition(), fitted.glance(), new StationSceneOptions.Shot(
                    plus(shot.position(), position), plus(shot.target(), target), shot.fov()), fitted.inspect(), fitted.keepWidth());
            Method register = StationScenes.class.getDeclaredMethod("register", WorkshopKind.class, StationSceneOptions.Options.class);
            register.setAccessible(true);
            return (boolean) register.invoke(StationScenes.INSTANCE, WorkshopKind.KETTLE, moved);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot register a moved shot", e);
        }
    }

    private static double[] plus(double[] a, double[] b) {
        return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    // ---- no clear way to the shot ----

    /** Blocks half way between the eyes and the shot: the view is clear, the way to it is not, so the camera cuts. */
    private static void cut(Minecraft mc, BlockPos pos) {
        BlockPos[] inTheWay = new BlockPos[1];
        add("edge_cut_setup", ticks(5), () -> {
            cameraSeconds = ClientConfig.get(ClientConfig.CAMERA_SECONDS);
            ClientConfig.CAMERA_SECONDS.set(0.6);
            server(mc, (level, player) -> player.connection.teleport(pos.getX() + .5, pos.getY(), pos.getZ() + 3.7, 180, 30));
        });
        add("edge_cut_block", ticks(10), () -> {
            WorkshopCamera.Framing clear = framing(mc, pos, WorkshopKind.KETTLE);
            checks.put("edge_cut_way_clear_before", clear != null && !clear.cut());
            Vec3 shot = clear == null ? Vec3.atCenterOf(pos) : clear.working().position();
            inTheWay[0] = BlockPos.containing(mc.player.getEyePosition().add(shot).scale(0.5));
            server(mc, (level, player) -> wall(level, inTheWay[0], Blocks.GLASS));
        });
        add("edge_cut_open", ticks(10), () -> {
            WorkshopCamera.Framing blocked = framing(mc, pos, WorkshopKind.KETTLE);
            checks.put("edge_cut_way_blocked", blocked != null && blocked.cut());
            use(mc, pos);
        });
        add("edge_cut_begun", () -> DiegesisClient.isFocused() || waited(60), () -> checks.put("edge_cut_session", DiegesisClient.isFocused()));
        // A flight of 0.6 seconds would take twelve ticks.
        add("edge_cut_arrived", () -> DiegesisClient.arrival() >= 1F || waited(60), () -> checks.put("edge_cut_at_once", !waited(3)));
        add("edge_cut_settled", settled(pos), () -> {
            ClientSmokeTest.recordHost(checks, "cut", pos, true);
            presented(mc, "edge_cut", pos);
            framed(mc, "edge_cut", pos);
            ClientConfig.CAMERA_SECONDS.set(cameraSeconds);
        });
        leave(mc, "edge_cut");
        add("edge_cut_cleared", ticks(2), () -> server(mc, (level, player) -> wall(level, inTheWay[0], Blocks.AIR)));
    }

    /** Two blocks high: the flight bows upward on its way. */
    private static void wall(ServerLevel level, BlockPos at, Block block) {
        level.setBlockAndUpdate(at, block.defaultBlockState());
        level.setBlockAndUpdate(at.above(), block.defaultBlockState());
    }

    // ---- another mod takes the event the library opens from ----

    private static void takenUse(Minecraft mc, BlockPos pos) {
        add("edge_taken_open", ticks(5), () -> {
            CLIENT_TAKEN.set(0);
            SERVER_USES.set(0);
            taken = pos;
            use(mc, pos);
        });
        add("edge_taken_settled", settled(pos), () -> epoch = ClientWorkshop.epoch());
        add("edge_taken_check", ticks(40), () -> {
            checks.put("edge_taken_event", CLIENT_TAKEN.get() == 1);
            checks.put("edge_taken_native", !WorkshopHosts.libraryOwns(pos) && !WorkshopHosts.libraryBusy() && WorkshopCamera.active());
            checks.put("edge_taken_reason", "the library did not take the use".equals(WorkshopHosts.fallbackReason(pos)));
            // A second, real use would reach the block with whatever is in hand and enter the view again (a new epoch).
            checks.put("edge_taken_one_use", SERVER_USES.get() == 1);
            checks.put("edge_taken_view_entered_once", ClientWorkshop.epoch() == epoch);
            presented(mc, "edge_taken", pos);
            framed(mc, "edge_taken", pos);
            taken = null;
        });
        leave(mc, "edge_taken");
        add("edge_taken_next_open", ticks(5), () -> use(mc, pos));
        add("edge_taken_next_settled", settled(pos), () -> ClientSmokeTest.recordHost(checks, "after_taken", pos, true));
        leave(mc, "edge_taken_next");
    }

    // ---- the server never confirms the session ----

    /**
     * The wait for the server's answer runs out (its counter is set by reflection): the view goes on in the native host, and the next
     * one, opened at once, is the library's again. {@code check} brings the regular host check into the same tick.
     */
    private static void neverConfirmed(Minecraft mc, BlockPos pos, String run, int check) {
        String name = "edge_" + run;
        stand(mc, pos);
        add(name + "_open", ticks(5), () -> use(mc, pos));
        add(name + "_settled", settled(pos), () -> {
            checks.put(name + "_session", WorkshopHosts.libraryOwns(pos));
            epoch = ClientWorkshop.epoch();
            try {
                set(DiegesisClientHost.class, "pending", pos.immutable());
                set(DiegesisClientHost.class, "pendingTicks", 1000);
                set(WorkshopHosts.class, "recheck", check);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot run out the wait", e);
            }
        });
        add(name + "_native", () -> WorkshopCamera.phase() == WorkshopCamera.Phase.WORKING || waited(100), () -> {});
        add(name + "_check", ticks(10), () -> {
            checks.put(name + "_native_camera", WorkshopCamera.active() && !WorkshopHosts.libraryBusy() && !WorkshopHosts.libraryOwns(pos));
            checks.put(name + "_reason", "the server did not confirm the session in time".equals(WorkshopHosts.fallbackReason(pos)));
            checks.put(name + "_same_view", ClientWorkshop.epoch() == epoch);
            presented(mc, name, pos);
            framed(mc, name, pos);
            server(mc, (level, player) -> {
                checks.put(name + "_view_stays", WorkshopPresence.at(player, pos));
                checks.put(name + "_session_ended", Diegesis.activeStation(level, pos).isEmpty());
                checks.put(name + "_native_for_the_server", HostPreference.of(player.getUUID()) == HostPreference.Host.NATIVE);
            });
        });
        add(name + "_still_there", ticks(30), () -> server(mc, (level, player) -> {
            checks.put(name + "_view_still_there", WorkshopPresence.at(player, pos));
            checks.put(name + "_still_native_for_the_server", HostPreference.of(player.getUUID()) == HostPreference.Host.NATIVE);
        }));
        leave(mc, name);
        add(name + "_next_open", ticks(2), () -> use(mc, pos));
        add(name + "_next_settled", settled(pos), () -> ClientSmokeTest.recordHost(checks, "after_" + run, pos, true));
        leave(mc, name + "_next");
    }

    private static void set(Class<?> owner, String field, Object value) throws ReflectiveOperationException {
        var f = owner.getDeclaredField(field);
        f.setAccessible(true);
        f.set(null, value);
    }

    // ---- Brewing's notices at another mod's station ----

    private static void otherModsStation(Minecraft mc, BlockPos at) {
        BlockPos pos = at.offset(0, 0, -4);
        add("edge_caption_setup", ticks(5), () -> {
            if (mc.screen != null) mc.setScreen(null);
            var scene = SceneDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                    "{\"camera\": {\"position\": [8, 22, -14], \"target\": [8, 6, 8], \"fov\": 50}, \"idle_visible\": false}"));
            checks.put("edge_caption_scene", scene.result().isPresent());
            scene.result().ifPresent(s -> DiegesisClient.registerScene(STAND, s));
            server(mc, (level, player) -> {
                level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(pos, Blocks.BREWING_STAND.defaultBlockState());
                BrewingStandBlockEntity stand = (BrewingStandBlockEntity) level.getBlockEntity(pos);
                for (int i = 0; i < 3; i++) stand.setItem(i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
                stand.setItem(3, new ItemStack(Items.NETHER_WART));
                stand.setItem(4, new ItemStack(Items.BLAZE_POWDER));
                ServerConfig.BREWING_MODE.set(BrewingMode.REPLACE_COVERED);
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.connection.teleport(pos.getX() + .5, pos.getY(), pos.getZ() + 2.5, 180, 30);
            });
        });
        add("edge_caption_open", ticks(20), () -> {
            StationNotices.clear();
            standOpens = true;
            use(mc, pos);
        });
        add("edge_caption_at_the_station", () -> caption(pos) != null || waited(200), () -> {
            StationView view = DiegesisClient.focusedStation().orElse(null);
            checks.put("edge_caption_station", view == null ? "none" : view.type().id().toString());
            checks.put("edge_caption_other_station", view != null && BrewingStations.kindOf(view.type().id()) == null && view.isFocused());
            checks.put("edge_caption_hud_hidden", mc.options.hideGui);
            checks.put("edge_caption_unseen_notice", StationNotices.unseen() != null);
            Component shown = caption(pos);
            String notice = Component.translatable("notice.immersive_brewing.stand_covered").getString();
            checks.put("edge_caption_text", shown == null ? "" : shown.getString());
            // The whole notice, or (too wide for one line at this GUI size) its first part.
            checks.put("edge_caption_shown", shown != null && shown.getString().startsWith("⚠ ")
                    && notice.startsWith(shown.getString().substring(2)));
            checks.put("edge_caption_fits", shown != null && mc.font.width(shown) <= mc.getWindow().getGuiScaledWidth());
        });
        // Taken once the camera has arrived and the line has faded in.
        add("edge_caption_shot", ticks(20), () -> shot(mc, "notice_at_another_mods_station"));
        add("edge_caption_leave", ticks(10), () -> close(mc));
        add("edge_caption_left", () -> !DiegesisClient.isFocused() || waited(100), () -> {
            standOpens = false;
            checks.put("edge_caption_left_station", !DiegesisClient.isFocused());
            checks.put("edge_caption_hud_back", !mc.options.hideGui);
            server(mc, (level, player) -> {
                BrewingStandBlockEntity stand = (BrewingStandBlockEntity) level.getBlockEntity(pos);
                checks.put("edge_caption_stand_untouched", stand != null && stand.getItem(3).getCount() == 1
                        && PotionUtils.getPotion(stand.getItem(0)) == Potions.WATER);
                ServerConfig.BREWING_MODE.set(BrewingMode.COEXIST);
                if (stand != null) stand.clearContent();
                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                player.connection.teleport(at.getX() + .5, at.getY(), at.getZ() + 2.5, 180, 30);
            });
        });
        add("edge_caption_list_back", ticks(10), () -> checks.put("edge_caption_list_drawn_again", StationNotices.unseen() == null));
    }

    /** The caption the station at {@code pos} shows now. */
    @Nullable
    private static Component caption(BlockPos pos) {
        return DiegesisClient.station(pos).filter(ClientStation.class::isInstance).map(v -> ((ClientStation) v).caption()).orElse(null);
    }

    // ---- see-through hints ----

    /** Every kind of item a missing supply can be: an icon, a glinting icon, a block's cutout and solid sheets, an entity model. */
    private static void seeThrough(Minecraft mc) {
        Map<String, Object> seen = new LinkedHashMap<>();
        boolean all = true;
        for (ItemStack stack : new ItemStack[] {new ItemStack(Items.SUGAR), new ItemStack(Items.ENCHANTED_GOLDEN_APPLE),
                new ItemStack(Items.BROWN_MUSHROOM), new ItemStack(Items.GLOWSTONE), new ItemStack(Items.SHIELD), new ItemStack(Items.WITHER_SKELETON_SKULL),
                new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get())}) {
            Recorder plain = new Recorder(), drawn = new Recorder();
            MultiBufferSource faint = SeeThroughItems.faded(drawn, 0.4F);
            draw(mc, stack, plain);
            if (faint != null) draw(mc, stack, faint);
            all &= drawn.faint() && drawn.textures().equals(plain.textures());
            seen.put(stack.getItem().toString(), drawn.describe());
        }
        checks.put("edge_ghost_drawing", seen);
        checks.put("edge_ghosts_fade", all);
    }

    private static void draw(Minecraft mc, ItemStack stack, MultiBufferSource buffers) {
        mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, 0xF000F0, OverlayTexture.NO_OVERLAY, new PoseStack(), buffers, mc.level, 3);
    }

    /** Counts what is drawn per render type, with which texture, and how solid its most solid vertex is. */
    private static final class Recorder implements MultiBufferSource {
        private static final java.util.regex.Pattern TEXTURE = java.util.regex.Pattern.compile("Optional\\[([a-z0-9_.-]+:[a-z0-9_/.-]+)]");
        private final Map<String, int[]> types = new LinkedHashMap<>();
        private final Map<String, String> textures = new LinkedHashMap<>();

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            String printed = type.toString();
            int end = printed.indexOf(':');
            String name = end < 0 ? printed : printed.substring(printed.indexOf('[') + 1, end);
            int[] seen = types.computeIfAbsent(name, key -> new int[2]);
            var texture = TEXTURE.matcher(printed);
            if (texture.find()) textures.put(name, texture.group(1));
            return new VertexConsumer() {
                @Override public VertexConsumer vertex(double x, double y, double z) { return this; }
                @Override public VertexConsumer color(int r, int g, int b, int a) { note(a); return this; }
                @Override public VertexConsumer uv(float u, float v) { return this; }
                @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
                @Override public VertexConsumer uv2(int u, int v) { return this; }
                @Override public VertexConsumer normal(float x, float y, float z) { return this; }
                @Override public void endVertex() {}
                @Override public void defaultColor(int r, int g, int b, int a) {}
                @Override public void unsetDefaultColor() {}

                private void note(int alpha) {
                    if (alpha > 0) seen[0]++;
                    seen[1] = Math.max(seen[1], alpha);
                }
            };
        }

        /** Something is drawn, all of it at the asked alpha, and through types that show it (the glint is additive light). */
        boolean faint() {
            return types.entrySet().stream().anyMatch(e -> e.getValue()[0] > 0 && !e.getKey().contains("glint"))
                    && types.entrySet().stream().allMatch(e -> e.getValue()[0] == 0 || e.getValue()[1] <= Math.round(0.4F * 255) + 1
                    && (e.getKey().contains("translucent") || e.getKey().contains("glint")));
        }

        /** The textures something visible is drawn with (a see-through twin must keep the item's own). */
        TreeSet<String> textures() {
            TreeSet<String> out = new TreeSet<>();
            types.forEach((type, seen) -> {
                if (seen[0] > 0 && !type.contains("glint") && textures.containsKey(type)) out.add(textures.get(type));
            });
            return out;
        }

        String describe() {
            TreeSet<String> out = new TreeSet<>();
            types.forEach((type, seen) -> out.add(type + ": " + seen[0] + " visible, alpha " + seen[1]));
            return out + " " + textures();
        }
    }

    // ---- the library fails in the middle of a view ----

    private static void failsInTheMiddle(Minecraft mc, BlockPos pos) {
        add("edge_fail_setup", ticks(5), () -> server(mc, (level, player) -> {
            BrewersKettleBlockEntity kettle = (BrewersKettleBlockEntity) level.getBlockEntity(pos);
            for (int i = 0; i < kettle.inventory().getSlots(); i++) kettle.inventory().setStackInSlot(i, ItemStack.EMPTY);
            for (int i = 0; i < 3; i++) kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.RACK + i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY, new ItemStack(Items.NETHER_WART));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY + 1, new ItemStack(Items.SUGAR));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.PADDLE, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
            ItemStack swiftness = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.SWIFTNESS);
            var plan = kettle.plans().stream().filter(p -> ItemStack.isSameItemSameTags(p.output(), swiftness))
                    .min(java.util.Comparator.comparingInt(p -> p.steps().size())).orElseThrow();
            player.containerMenu = new com.otectus.immersivebrewing.menu.KettleMenu(0, player.getInventory(), pos);
            kettle.startBrew(player, plan.key(), 1F, 1F);
            checks.put("edge_fail_batch_set_out", kettle.ledger() != null && WorkshopPresence.at(player, pos));
        }));
        add("edge_fail_settled", settled(pos), () -> {
            checks.put("edge_fail_presented_by_diegesis", WorkshopHosts.libraryOwns(pos));
            ClientWorkshop.send(WorkshopParts.K_RACK, WorkshopAction.GRAB, 0, false);
        });
        add("edge_fail_holding", () -> !workshop(mc, pos).getList("held", 10).isEmpty() || waited(60), () -> {
            checks.put("edge_fail_bottle_in_hand", !workshop(mc, pos).getList("held", 10).isEmpty());
            epoch = ClientWorkshop.epoch();
            try {
                Method fail = DiegesisClientHost.class.getDeclaredMethod("fail", Throwable.class);
                fail.setAccessible(true);
                fail.invoke(null, new IllegalStateException("injected by the smoke test"));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot inject a host failure", e);
            }
        });
        add("edge_fail_held", ticks(6), () -> server(mc, (level, player) -> {
            BrewersKettleBlockEntity kettle = (BrewersKettleBlockEntity) level.getBlockEntity(pos);
            checks.put("edge_fail_view_stays", WorkshopPresence.at(player, pos) && kettle.ledger() != null);
            checks.put("edge_fail_lease_stays", !kettle.buildWorkshopSnapshot().getList("held", 10).isEmpty());
        }));
        add("edge_fail_native", () -> WorkshopCamera.phase() == WorkshopCamera.Phase.WORKING || waited(100), () -> {});
        add("edge_fail_check", ticks(10), () -> {
            checks.put("edge_fail_native_camera", WorkshopCamera.active() && !WorkshopHosts.libraryBusy() && !WorkshopHosts.libraryOwns(pos));
            checks.put("edge_fail_reason_stated", String.valueOf(WorkshopHosts.fallbackReason(pos)).startsWith("library failure"));
            checks.put("edge_fail_same_view", ClientWorkshop.epoch() == epoch);
            presented(mc, "edge_fail", pos);
            framed(mc, "edge_fail", pos);
            server(mc, (level, player) -> checks.put("edge_fail_session_ended", Diegesis.activeStation(level, pos).isEmpty()));
            ClientWorkshop.send(WorkshopParts.K_BURNER, WorkshopAction.SET_CONTROL, 3, false);
            shot(mc, "host_failed_in_the_middle");
        });
        add("edge_fail_work_goes_on", ticks(10), () -> server(mc, (level, player) -> {
            BrewersKettleBlockEntity kettle = (BrewersKettleBlockEntity) level.getBlockEntity(pos);
            checks.put("edge_fail_next_action_accepted", kettle.liveProcess() != null && kettle.liveProcess().burner() == 3);
        }));
        leave(mc, "edge_fail");
        add("edge_fail_next_open", ticks(5), () -> use(mc, pos));
        add("edge_fail_next_settled", () -> ClientWorkshop.focus() != null && settled(pos).getAsBoolean() || waited(100), () -> {
            checks.put("edge_fail_next_view_native", pos.equals(ClientWorkshop.focus()) && WorkshopCamera.active() && !WorkshopHosts.libraryBusy());
            server(mc, (level, player) -> checks.put("edge_fail_no_ticket_for_a_native_client", !BrewingStations.hasTicket(player.getUUID())));
        });
        leave(mc, "edge_fail_next");
    }

    // ---- shared checks ----

    private static void close(Minecraft mc) {
        if (mc.screen != null) mc.screen.onClose();
    }

    private static BooleanSupplier settled(BlockPos pos) {
        return () -> WorkshopHosts.settled(pos) && pos.equals(ClientWorkshop.focus()) || waited(120);
    }

    /** The view is on screen: its working screen takes input, the survival HUD is in place and the player's own body is not in the picture. */
    private static void presented(Minecraft mc, String name, BlockPos pos) {
        checks.put(name + "_working_screen", mc.screen instanceof WorkshopScreen screen && screen.pos().equals(pos));
        checks.put(name + "_hud", !mc.options.hideGui);
        checks.put(name + "_own_body_hidden", !mc.gameRenderer.getMainCamera().isDetached());
        checks.put(name + "_one_camera", WorkshopHosts.cinematic(pos) != WorkshopCamera.active());
    }

    /** The world was drawn from where Brewing's own fit puts the camera, whichever host flew it there (from the eyes in an eye view). */
    private static void framed(Minecraft mc, String name, BlockPos pos) {
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        if (WorkshopCamera.eyeView()) {
            checks.put(name + "_at_the_eyes", camera.distanceTo(mc.player.getEyePosition()) < 0.1);
            return;
        }
        WorkshopKind kind = ClientWorkshop.kind();
        WorkshopCamera.Framing framing = kind == null ? null : framing(mc, pos, kind);
        double off = framing == null ? -1 : camera.distanceTo(framing.working().position());
        checks.put(name + "_camera_off_blocks", off);
        checks.put(name + "_at_the_fitted_shot", framing != null && off < 0.03);
    }

    @Nullable
    private static WorkshopCamera.Framing framing(Minecraft mc, BlockPos pos, WorkshopKind kind) {
        return WorkshopCamera.framing(mc, pos, kind, WorkshopCamera.facingAt(mc.level, pos), WorkshopCamera.Flight.LIBRARY);
    }

    private static void leave(Minecraft mc, String name) {
        add(name + "_close", ticks(2), () -> close(mc));
        add(name + "_closed", () -> !WorkshopHosts.libraryBusy() && !WorkshopCamera.active() && ClientWorkshop.focus() == null || waited(120), () -> {
            checks.put(name + "_closed_camera_back", !WorkshopHosts.libraryBusy() && !WorkshopCamera.active()
                    && mc.gameRenderer.getMainCamera().getPosition().distanceTo(mc.player.getEyePosition()) < 0.1);
            checks.put(name + "_closed_hud_back", !mc.options.hideGui && mc.screen == null);
            server(mc, (ServerLevel level, ServerPlayer player) -> checks.put(name + "_closed_view_ended", WorkshopPresence.of(player.getUUID()) == null));
        });
    }

    private HostEdgeChecks() {}
}
