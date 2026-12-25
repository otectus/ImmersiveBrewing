package com.otectus.immersivebrewing.smoketest;

import com.google.gson.GsonBuilder;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.block.StationBlock;
import com.otectus.immersivebrewing.blockentity.AlembicBlockEntity;
import com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.client.ClientSession;
import com.otectus.immersivebrewing.client.Keys;
import com.otectus.immersivebrewing.client.screen.GameScreen;
import com.otectus.immersivebrewing.client.screen.KettleBrewScreen;
import com.otectus.immersivebrewing.client.screen.KettlePlanScreen;
import com.otectus.immersivebrewing.client.screen.KettleScreen;
import com.otectus.immersivebrewing.client.screen.NotebookScreen;
import com.otectus.immersivebrewing.client.screen.ResultScreen;
import com.otectus.immersivebrewing.client.workshop.ClientWorkshop;
import com.otectus.immersivebrewing.client.workshop.WorkshopScreen;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.item.KitData;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.PlanListS2C;
import com.otectus.immersivebrewing.network.packet.StartBrewC2S;
import com.otectus.immersivebrewing.network.packet.StationActionC2S;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.registry.ModBlocks;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.session.SessionKind;
import com.otectus.immersivebrewing.session.SimHandles;
import com.otectus.immersivebrewing.testing.KettleBot;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * Drives a dev client from the title screen into a fresh flat world and walks the whole hands-on workshop through the
 * real client and server code (handoff 21): opening each station's working view with an ordinary use, preparing two
 * sugar kits at the Mortar with the pestle and scraper, setting out a three-serving Swiftness batch from the route book
 * and tending it at the Kettle (pouring, burner, doses, paddle, rest), sealing it with the lid halfway and reopening it,
 * bottling from the spout, drinking one potion and comparing its applied duration with the tooltip, filling the
 * Alembic's coolant from a bucket and purifying, a client-only practice that changes nothing real, container finishing
 * at the fitting, and the migration-only path that finishes a batch saved by 1.1 through its original interface. Every
 * apparatus action goes through {@link WorkshopDriver} and the real intent packets. Saves screenshots to
 * {@code run/screenshots/smoketest_*.png}, writes {@code smoketest-result.json}, quits.
 */
@Mod.EventBusSubscriber(modid = SmokeTestAgent.MOD_ID, value = Dist.CLIENT)
public final class ClientSmokeTest {
    private static final String OUTPUT = System.getProperty(SmokeTestAgent.OUTPUT_PROPERTY);
    private static final String GUI_SCALE = System.getProperty("immersive_brewing.smoketest.guiScale");
    /**
     * Trial variant: {@code keyboard} plays every game through the key bindings only; {@code accessible} (high contrast,
     * reduced motion, numbers, large markers, master volume 0) and {@code colorblind} change only the presentation.
     * Without a variant every one of those options is reset to its default.
     */
    private static final String VARIANT = System.getProperty("immersive_brewing.smoketest.variant");
    private static final boolean ARM_CHECK_ONLY = "arms_eye".equals(VARIANT);
    /** {@code keyboard_closeup}: keyboard-only play in the default close-up. */
    private static final boolean KEYBOARD_CLOSE_UP = "keyboard_closeup".equals(VARIANT);
    private static final boolean KEYBOARD = "keyboard".equals(VARIANT) || KEYBOARD_CLOSE_UP || ARM_CHECK_ONLY;
    /** The keyboard variants but the close-up one work from the eye-position camera. */
    private static final boolean EYE = KEYBOARD && !KEYBOARD_CLOSE_UP;
    private static final KeyboardDriver DRIVER = new KeyboardDriver();
    private static final WorkshopDriver WORKSHOP = new WorkshopDriver(KEYBOARD);
    /**
     * {@code journey}: only the real-input journeys (handoff 15.3) with uncut footage in {@code run/footage}: a mortar
     * preparation, a guided first batch, the same batch with help off, a purification, and an observer's view of a second
     * brewer. Every apparatus action there is the window's own mouse and keyboard input ({@link RealJourney}).
     */
    private static final boolean JOURNEY_RUN = "journey".equals(VARIANT);
    /** {@code edges}: only the presentation edges ({@link HostEdgeChecks}), without the walkthrough. */
    private static final boolean EDGES_ONLY = "edges".equals(VARIANT);
    private static final boolean V1_KETTLE_STATES = "v1_kettle_states".equals(VARIANT);
    private static final boolean V3_ALEMBIC_STATES = "v3_alembic_states".equals(VARIANT);
    private static final boolean SHOWCASE = "showcase".equals(VARIANT);
    private static final RealJourney JOURNEY = new RealJourney(name -> shot(Minecraft.getInstance(), name), ClientSmokeTest::log);
    private static final java.util.Set<String> journeyScreens = java.util.Collections.synchronizedSet(new java.util.LinkedHashSet<>());
    private static final int[] journeyAcks = new int[3];
    private static final List<java.util.concurrent.CompletableFuture<Map<String, Object>>> footage = new ArrayList<>();
    private static volatile ObserverBrewer observer;
    private static final java.util.concurrent.atomic.AtomicReference<net.minecraft.nbt.CompoundTag> SEALED_PROCESS = new java.util.concurrent.atomic.AtomicReference<>();
    private static final java.util.concurrent.atomic.AtomicReference<String> PRACTICE_BEFORE = new java.util.concurrent.atomic.AtomicReference<>();

    /**
     * Window size as {@code WxH}, default 1280x960: GUI scales 1 to 4 then give 1280x960 down to exactly 320x240, the
     * smallest GUI Minecraft allows. A tiling window manager may override it (tools/run_smoke_matrix.sh floats the window).
     */
    private static final String WINDOW = System.getProperty("immersive_brewing.smoketest.window");
    // Written from the client and the integrated server thread (server actions record their checks).
    static final Map<String, Object> checks = java.util.Collections.synchronizedMap(new LinkedHashMap<>());
    private static final long START = Util.getMillis();
    private static final int STEP_TIMEOUT = 20 * 120;
    private static final FrameSampler DENSE_FRAMES = new FrameSampler();
    private static volatile long denseUntilMillis;
    private static final FrameSampler DENSE_INTERVALS = new FrameSampler(), DENSE_SERVER = new FrameSampler();
    private static long previousDenseFrame;
    private static long denseBytes, allocationStart;
    private static int denseParticles, denseEmissions, denseVoices, denseCache;
    private static final com.sun.management.ThreadMXBean ALLOCATIONS =
            (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
    private static boolean denseMeasuring() { return denseUntilMillis != 0 && denseUntilMillis != Long.MAX_VALUE; }

    private record Step(String name, BooleanSupplier ready, Runnable action, int timeout) {}

    private static final List<Step> steps = new ArrayList<>();
    private static int stepIndex;
    private static int stepTicks;
    private static int titleTicks;
    private static int worldTicks;
    private static boolean worldRequested;
    private static boolean scaleApplied;
    private static boolean finished;
    private static BlockPos base;
    private static PlanListS2C.Entry chosen;
    private static PlanListS2C reviewPlans;
    private static ClientSession reviewResult;
    private static java.util.concurrent.CompletableFuture<Void> languageReload;
    /** A requested screenshot, taken after the next rendered frames so it shows the screen that was just opened. */
    private static String pendingShot;
    private static int pendingFrames;
    private static int pendingTicks;

    private static BlockPos mortarPos() {
        return base.offset(-2, 0, 0);
    }

    private static BlockPos kettlePos() {
        return base;
    }

    private static BlockPos alembicPos() {
        return base.offset(2, 0, 0);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (OUTPUT == null || MultiplayerSmokeTest.ROLE != null || finished || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (mc.player == null || mc.level == null) {
                if (mc.screen instanceof TitleScreen && ++titleTicks == 40 && !worldRequested) {
                    worldRequested = true;
                    applyVariant(mc);
                    int[] size = windowSize();
                    mc.getWindow().setWindowed(size[0], size[1]);
                    checks.put("window", size[0] + "x" + size[1]);
                    // Matrix runs pick their scale; every other run uses 2 (GUI 640x480 in the default window), never a
                    // scale left in options.txt by an earlier run.
                    mc.options.guiScale().set(GUI_SCALE != null ? Integer.parseInt(GUI_SCALE) : 2);
                    mc.resizeDisplay();
                    checks.put("title_ms", Util.getMillis() - START);
                    createWorld(mc);
                }
                return;
            }
            if (++worldTicks < 60) return;
            if (GUI_SCALE != null) {
                int[] size = windowSize();
                if (mc.getWindow().getWidth() != size[0] || mc.getWindow().getHeight() != size[1]) {
                    mc.getWindow().setWindowed(size[0], size[1]);
                    return; // Let the real framebuffer resize before checking/capturing the minimum GUI.
                }
                if (!scaleApplied) {
                    // At the title the window may still have been smaller, where Minecraft clamps a large scale to what fits it.
                    scaleApplied = true;
                    mc.options.guiScale().set(Integer.parseInt(GUI_SCALE));
                    mc.resizeDisplay();
                    return;
                }
            }
            if (!checks.containsKey("framebuffer")) {
                if (GUI_SCALE != null) checks.put("gui_scale_applied", mc.getWindow().getGuiScale() == Integer.parseInt(GUI_SCALE));
                checks.put("framebuffer", mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight());
                checks.put("gui_scaled", mc.getWindow().getGuiScaledWidth() + "x" + mc.getWindow().getGuiScaledHeight());
            }
            if (pendingShot != null) {
                // Hold every step until the frame is captured, so no screen changes underneath it.
                if (++pendingTicks > 100) finish(mc, false, "screenshot never rendered: " + pendingShot);
                return;
            }
            if (KEYBOARD && mc.screen instanceof GameScreen game && ClientSession.active() != null && !ClientSession.active().ended()) {
                if (!mc.isWindowActive()) {
                    checks.merge("keyboard_unfocused_ticks", 1, (a, b) -> (Integer) a + (Integer) b);
                    DRIVER.paused();
                    org.lwjgl.glfw.GLFW.glfwFocusWindow(mc.getWindow().getWindow());
                }
                if (ClientSession.active().paused()) DRIVER.paused();
                else if (!ClientSession.active().countingIn()) DRIVER.tick(game, ClientSession.active().sim());
            }
            if (KEYBOARD && mc.screen instanceof WorkshopScreen && WORKSHOP.enabled() && !mc.isWindowActive()) {
                // The working view drops held work on focus loss (a swallowed key release must not stick): refocus.
                checks.merge("keyboard_unfocused_ticks", 1, (a, b) -> (Integer) a + (Integer) b);
                org.lwjgl.glfw.GLFW.glfwFocusWindow(mc.getWindow().getWindow());
            }
            WORKSHOP.tick(mc);
            if (JOURNEY.active()) {
                // Real input needs the window's focus (the view drops a held press without it); refocus, never pause.
                if (!mc.isWindowActive()) {
                    checks.merge("journey_unfocused_ticks", 1, (a, b) -> (Integer) a + (Integer) b);
                    org.lwjgl.glfw.GLFW.glfwFocusWindow(mc.getWindow().getWindow());
                }
                JOURNEY.tick(mc);
            }
            if (steps.isEmpty()) plan(mc);
            if (stepIndex >= steps.size()) {
                finish(mc, allPassed(), "complete");
                return;
            }
            Step step = steps.get(stepIndex);
            if (step.ready().getAsBoolean()) {
                log("step " + step.name());
                step.action().run();
                stepIndex++;
                stepTicks = 0;
            } else if (++stepTicks > step.timeout()) {
                checks.put("timeout_" + step.name(), true);
                finish(mc, false, "timed out waiting for " + step.name());
            }
        } catch (Exception e) {
            ImmersiveBrewing.LOGGER.error("SMOKETEST failed", e);
            checks.put("agent_exception", e.toString());
            finish(mc, false, "agent exception");
        }
    }

    @SubscribeEvent
    public static void denseFrame(RenderLevelStageEvent event) {
        if (!"dense".equals(VARIANT) || !denseMeasuring()) return;
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) DENSE_FRAMES.begin(System.nanoTime());
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) DENSE_FRAMES.end(System.nanoTime());
    }

    @SubscribeEvent
    public static void denseFrameInterval(TickEvent.RenderTickEvent event) {
        if (!"dense".equals(VARIANT) || !denseMeasuring() || event.phase != TickEvent.Phase.START) return;
        long now = System.nanoTime();
        if (previousDenseFrame != 0) { DENSE_INTERVALS.begin(previousDenseFrame); DENSE_INTERVALS.end(now); }
        previousDenseFrame = now;
        denseParticles = Math.max(denseParticles, com.otectus.immersivebrewing.client.particle.StationParticles.liveCount());
        denseEmissions = Math.max(denseEmissions, com.otectus.immersivebrewing.client.particle.StationParticles.emittedThisSecond());
        denseVoices = Math.max(denseVoices, com.otectus.immersivebrewing.client.sound.StationSoundManager.loopVoices());
        denseCache = Math.max(denseCache, com.otectus.immersivebrewing.client.presentation.StationVisualCache.size());
    }

    @SubscribeEvent
    public static void denseServerTick(TickEvent.ServerTickEvent event) {
        if (!"dense".equals(VARIANT) || !denseMeasuring()) return;
        if (event.phase == TickEvent.Phase.START) DENSE_SERVER.begin(System.nanoTime());
        else DENSE_SERVER.end(System.nanoTime());
    }

    private static void plan(Minecraft mc) {
        checks.put("world_ms", Util.getMillis() - START);
        checks.put("client_reagent_profiles", BrewingDefinitions.client().reagentProfiles().size());
        checks.put("client_definitions_synced", !BrewingDefinitions.client().reagentProfiles().isEmpty());
        base = mc.player.blockPosition().offset(0, 0, -3);
        server(mc, (level, player) -> {
            // The connection teleport carries the rotation to the client camera; setYRot on the server does not.
            player.connection.teleport(base.getX() + 0.5, base.getY(), base.getZ() + 3.5, 180F, 30F);
            for (BlockPos p : List.of(mortarPos(), kettlePos(), alembicPos())) level.setBlock(p.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(mortarPos(), ModBlocks.APOTHECARY_MORTAR.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
            level.setBlock(kettlePos(), ModBlocks.BREWERS_KETTLE.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
            level.setBlock(alembicPos(), ModBlocks.ALEMBIC.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
            ApothecaryMortarBlockEntity mortar = (ApothecaryMortarBlockEntity) level.getBlockEntity(mortarPos());
            mortar.inventory().setStackInSlot(ApothecaryMortarBlockEntity.INPUT, new ItemStack(Items.SUGAR, 2));
            BrewersKettleBlockEntity kettle = (BrewersKettleBlockEntity) level.getBlockEntity(kettlePos());
            for (int i = 0; i < 3; i++) kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.RACK + i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY, new ItemStack(Items.NETHER_WART));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.PADDLE, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
            AlembicBlockEntity alembic = (AlembicBlockEntity) level.getBlockEntity(alembicPos());
            for (int i = 0; i < 3; i++) alembic.inventory().setStackInSlot(AlembicBlockEntity.INPUT + i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.STRENGTH));
            alembic.inventory().setStackInSlot(AlembicBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER));
        });

        // ---- JEI: every category received recipes from the synced data ----
        add("jei_ready", () -> !com.otectus.immersivebrewing.client.compat.jei.JeiStatus.counts().isEmpty(), () -> {
            var counts = com.otectus.immersivebrewing.client.compat.jei.JeiStatus.counts();
            checks.put("jei_counts", counts);
            checks.put("jei_all_categories_filled", counts.size() == 4 && counts.values().stream().allMatch(n -> n > 0));
        });

        if (JOURNEY_RUN) {
            journeyPlan(mc);
            return;
        }
        if (V1_KETTLE_STATES) {
            v1KettleStatesPlan(mc);
            return;
        }
        if (V3_ALEMBIC_STATES) {
            v3AlembicStatesPlan(mc);
            return;
        }
        if (SHOWCASE) {
            showcasePlan(mc);
            return;
        }
        if (EDGES_ONLY) {
            add("edges_stations_empty", ticks(5), () -> server(mc, (level, player) -> {
                var kettle = (BrewersKettleBlockEntity) level.getBlockEntity(kettlePos());
                for (int i = 0; i < kettle.inventory().getSlots(); i++) kettle.inventory().setStackInSlot(i, ItemStack.EMPTY);
            }));
            hostEdges(mc);
            return;
        }
        probe(mc, "start");
        // ---- Mortar: an ordinary use opens the working view; the pestle and scraper do the work ----
        add("world_view", ticks(20), () -> shot(mc, "world_stations"));
        add("open_mortar", always(), () -> {
            // First use: tutorial progress is a saved client preference, and an interrupted earlier run may have saved some.
            ClientConfig.TUTORIAL_STAGE.set(0);
            use(mc, mortarPos());
        });
        // The view opens at once; the station's first snapshot (what is in the bowl) follows within a tick or two.
        add("mortar_view", () -> mc.screen instanceof WorkshopScreen && workshop(mc, mortarPos()).getBoolean("preparable"), () -> {
            checks.put("mortar_use_opens_working_view", true);
            // EYE never moves the camera; the default (and reduced motion's cut) frames the close-up.
            checks.put("camera_style_respected", EYE == com.otectus.immersivebrewing.client.workshop.WorkshopCamera.eyeView());
            checks.put("mortar_no_minigame", !(mc.screen instanceof GameScreen));
            checks.put("tutorial_points_at_tool", tutorialPrompt(mc) != null);
            checks.put("tutorial_state", "stage " + ClientConfig.get(ClientConfig.TUTORIAL_STAGE) + " show " + ClientConfig.get(ClientConfig.SHOW_TUTORIAL)
                    + " kind " + ClientWorkshop.kind() + " tool " + ClientWorkshop.tool() + " preparable "
                    + workshop(mc, mortarPos()).getBoolean("preparable") + " running " + workshop(mc, mortarPos()).contains("state"));
            shot(mc, "mortar_workshop");
            WORKSHOP.enable();
        });
        addCameraCheck("mortar", mortarPos());
        add("mortar_working", () -> workshop(mc, mortarPos()).contains("mortar"), () -> checks.put("mortar_contact_begins", true));
        add("mortar_worked", ticks(60), () -> {
            checks.put("mortar_material_changes", workshop(mc, mortarPos()).getCompound("mortar").getByte("processed") > 0);
            shot(mc, "mortar_working");
        });
        add("mortar_packaged", () -> kitsOnShelf(mc) > 0, () -> {
            WORKSHOP.disable();
            int extraction = kitExtraction(mc);
            checks.put("preparation_extraction", extraction);
            checks.put("mortar_presses", WORKSHOP.presses());
            if (KEYBOARD) checks.put("keyboard_preparation_fine", extraction >= 70);
            shot(mc, "mortar_packaged");
        });
        add("mortar_leave", ticks(10), () -> {
            if (mc.screen != null) mc.screen.onClose();
        });
        add("kits_made", ticks(10), () -> server(mc, (level, player) -> {
            ApothecaryMortarBlockEntity mortar = (ApothecaryMortarBlockEntity) level.getBlockEntity(mortarPos());
            ItemStack kits = ItemStack.EMPTY;
            for (int i = 0; i < ApothecaryMortarBlockEntity.OUTPUT_SIZE; i++) {
                ItemStack s = mortar.inventory().getStackInSlot(ApothecaryMortarBlockEntity.OUTPUT + i);
                if (!s.isEmpty()) {
                    kits = s.copy();
                    mortar.inventory().setStackInSlot(ApothecaryMortarBlockEntity.OUTPUT + i, ItemStack.EMPTY);
                }
            }
            checks.put("kits_made", kits.getCount() == 2 && KitData.read(kits).isPresent());
            BrewersKettleBlockEntity kettle = (BrewersKettleBlockEntity) level.getBlockEntity(kettlePos());
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY + 1, kits.copyWithCount(1));
            player.getInventory().add(kits.copyWithCount(Math.max(0, kits.getCount() - 1)));
        }));

        // ---- Kettle: plan, brew, seal halfway, resume ----
        add("open_kettle", ticks(10), () -> openMenu(mc, kettlePos()));
        add("kettle_menu", () -> mc.screen instanceof KettleScreen, () -> shot(mc, "kettle_menu"));
        add("request_plans", ticks(10), () -> askPlanner(kettlePos()));
        add("plan_screen", () -> mc.screen instanceof KettlePlanScreen, () -> shot(mc, "kettle_plans"));
        add("plan_long_query", ticks(3), () -> sendSmokeCatalogQuery(kettlePos(), 1, "long_swiftness", 0, 3));
        add("plan_long", () -> mc.screen instanceof KettlePlanScreen p && p.plans().query().equals("long_swiftness")
                && p.plans().entries().stream().anyMatch(e -> e.output().is(Items.LINGERING_POTION)), () -> {
            reviewPlans = ((KettlePlanScreen) mc.screen).plans();
            checks.put("plans_long_steps", VisualChecks.longestPlan((KettlePlanScreen) mc.screen));
            if (mc.screen.width < 480 || mc.screen.height < 300) VisualChecks.click(mc.screen, "screen.immersive_brewing.plan.show_route");
        });
        add("plan_long_shot", ticks(3), () -> shot(mc, "plans_long"));
        add("plan_long_scroll", ticks(3), () -> VisualChecks.scrollEnd(mc.screen, "detail", checks, "plans_long", true));
        add("plan_long_bottom", ticks(3), () -> shot(mc, "plans_long_bottom"));
        add("plan_loaded_query", ticks(3), () -> sendSmokeCatalogQuery(kettlePos(), 2, "minecraft:swiftness", 1, 3));
        add("start_brew", () -> mc.screen instanceof KettlePlanScreen p && p.plans().request() == 2 && PlanAccess.swiftness(p) != null, () -> {
            KettlePlanScreen screen = (KettlePlanScreen) mc.screen;
            chosen = PlanAccess.swiftness(screen);
            checks.put("plan_found", chosen != null);
            checks.put("plan_uses_kit", chosen != null && chosen.costs().stream().anyMatch(c -> c.kitGroups() > 0));
            checks.put("plan_fuel_charges", chosen == null ? -1 : chosen.fuelNeeded());
            if (chosen != null) sendSmokeStartBrew(kettlePos(), screen.plans(), chosen.key());
        });
        add("brew_view", () -> mc.screen instanceof WorkshopScreen && workshop(mc, kettlePos()).contains("kettle"), () -> {
            WorkshopArmChecks.verify(mc, checks);
            checks.put("set_out_opens_working_view", true);
            checks.put("kettle_no_minigame", !(mc.screen instanceof GameScreen));
            shot(mc, "kettle_set_out");
            WORKSHOP.enable();
        });
        addCameraCheck("kettle", kettlePos());
        add("brew_charged", () -> stage(mc, kettlePos()) >= com.otectus.immersivebrewing.workshop.KettleProcess.Stage.HEATING.ordinal(), () -> {
            checks.put("bottles_poured", true);
            shot(mc, "kettle_charged");
        });
        add("brew_reacting", () -> stage(mc, kettlePos()) == com.otectus.immersivebrewing.workshop.KettleProcess.Stage.REACTING.ordinal()
                && ClientWorkshop.tool() == com.otectus.immersivebrewing.workshop.WorkshopParts.K_PADDLE, () -> {
            checks.put("dose_tipped", workshop(mc, kettlePos()).getCompound("kettle").getByte("doses") >= 1);
            checks.put("paddle_in_hand", true);
        });
        add("brew_stirring", ticks(30), () -> {
            var held = workshop(mc, kettlePos()).getList("held", net.minecraft.nbt.Tag.TAG_COMPOUND);
            checks.put("server_paddle_lease_synced", held.stream().anyMatch(t -> ((net.minecraft.nbt.CompoundTag) t).getByte("part")
                    == com.otectus.immersivebrewing.workshop.WorkshopParts.K_PADDLE));
            checks.put("liquid_circulates", workshop(mc, kettlePos()).getCompound("kettle").getByte("circ") > 0);
            // 1.3.0: the brewer's body follows the claimed paddle (playerAnimator, when it runs); the rigs drew without failing.
            if (com.otectus.immersivebrewing.client.presentation.OptionalLibraries.bodyPoses()) {
                var clip = com.otectus.immersivebrewing.client.presentation.anim.BrewerPoses.playing(mc.player);
                checks.put("body_pose_follows_paddle", clip == com.otectus.immersivebrewing.client.presentation.anim.BrewerClip.KETTLE_STIR
                        || clip == com.otectus.immersivebrewing.client.presentation.anim.BrewerClip.KETTLE_STIR_DEEP
                        || clip == com.otectus.immersivebrewing.client.presentation.anim.BrewerClip.KETTLE_READY);
            }
            checks.put("geckolib_rigs_working", com.otectus.immersivebrewing.client.presentation.geo.BrewingRigs.working());
            shot(mc, "kettle_stirring");
        });
        add("visual_left_hand",ticks(2),()->ClientConfig.MIRROR_TOOLS.set(true));
        add("visual_left_hand_shot",ticks(2),()->shot(mc,"kettle_left_hand"));
        add("visual_tools_only",ticks(2),()->{
            ClientConfig.MIRROR_TOOLS.set(false);
            ClientConfig.HANDS.set(ClientConfig.HandStyle.TOOLS_ONLY);
        });
        add("visual_tools_only_shot",ticks(2),()->shot(mc,"kettle_tools_only"));
        boolean[] savedReducedMotion = {false};
        add("visual_reduced_motion",ticks(2),()->{
            savedReducedMotion[0] = ClientConfig.get(ClientConfig.REDUCED_MOTION);
            ClientConfig.REDUCED_MOTION.set(true);
        });
        add("visual_reduced_motion_shot",ticks(2),()->{
            checks.put("reduced_motion_hot_burner", workshop(mc,kettlePos()).getCompound("kettle").getByte("flame") > 0
                    && com.otectus.immersivebrewing.client.presentation.PresentationPolicy.current().decorativeMotion() == 0);
            shot(mc,"kettle_reduced_motion");
        });
        add("visual_motion_restore",ticks(2),()->ClientConfig.REDUCED_MOTION.set(savedReducedMotion[0]));
        add("visual_hands_restore",ticks(2),()->ClientConfig.HANDS.set(ClientConfig.HandStyle.ARMS));
        net.minecraft.client.GraphicsStatus[] savedGraphics = {net.minecraft.client.GraphicsStatus.FANCY};
        add("visual_fabulous_arms", ticks(2), () -> {
            WORKSHOP.pausePresentation(true);
            savedGraphics[0] = mc.options.graphicsMode().get();
            mc.options.graphicsMode().set(net.minecraft.client.GraphicsStatus.FABULOUS);
            mc.levelRenderer.allChanged();
        });
        add("visual_fabulous_arms_shot", ticks(12), () -> {
            checks.put("fabulous_arm_paddle_held", ClientWorkshop.tool() == com.otectus.immersivebrewing.workshop.WorkshopParts.K_PADDLE);
            shot(mc, "kettle_translucent_arm_fabulous");
        });
        add("visual_graphics_restore", ticks(2), () -> {
            mc.options.graphicsMode().set(savedGraphics[0]);
            mc.levelRenderer.allChanged();
            WORKSHOP.pausePresentation(false);
        });
        // A focused repeat for arm/camera/render-layer changes: prepare at the Mortar, then stir at eye level.
        if (ARM_CHECK_ONLY) return;
        if("dense".equals(VARIANT)||"visual".equals(VARIANT)) {
            ClientConfig.Palette[] savedPalette={ClientConfig.Palette.STANDARD};
            ClientConfig.Guidance[] savedGuidance={ClientConfig.Guidance.AUTO};
            boolean[] savedNumeric={false};int[] savedScale={2};
            add("header_compact_setup",ticks(2),()->{
                savedPalette[0]=ClientConfig.get(ClientConfig.PALETTE);savedGuidance[0]=ClientConfig.get(ClientConfig.GUIDANCE);
                savedNumeric[0]=ClientConfig.get(ClientConfig.NUMERIC_DISPLAY);savedScale[0]=mc.options.guiScale().get();
                ClientConfig.PALETTE.set(ClientConfig.Palette.HIGH_CONTRAST);ClientConfig.GUIDANCE.set(ClientConfig.Guidance.DETAILED);
                ClientConfig.NUMERIC_DISPLAY.set(true);mc.options.guiScale().set(4);mc.resizeDisplay();
            });
            add("header_compact_shot",ticks(10),()->shot(mc,"header_detailed_compact"));
            add("header_help_open",ticks(2),()->mc.screen.keyPressed(com.otectus.immersivebrewing.client.workshop.WorkshopKeys.HELP.getKey().getValue(),0,0));
            add("header_help_shot",ticks(3),()->shot(mc,"header_controls_expanded"));
            add("header_help_hide",ticks(2),()->mc.screen.keyPressed(com.otectus.immersivebrewing.client.workshop.WorkshopKeys.HELP.getKey().getValue(),0,0));
            add("header_help_hidden_shot",ticks(3),()->shot(mc,"header_controls_collapsed"));
            add("header_wide_setup",ticks(2),()->{mc.options.guiScale().set(2);mc.resizeDisplay();});
            add("header_wide_shot",ticks(10),()->shot(mc,"header_detailed_wide"));
            add("header_restore",ticks(2),()->{
                ClientConfig.PALETTE.set(savedPalette[0]);ClientConfig.GUIDANCE.set(savedGuidance[0]);
                ClientConfig.NUMERIC_DISPLAY.set(savedNumeric[0]);mc.options.guiScale().set(savedScale[0]);mc.resizeDisplay();ClientConfig.SPEC.save();
                checks.put("header_settings_restored",ClientConfig.get(ClientConfig.PALETTE)==savedPalette[0]
                        &&ClientConfig.get(ClientConfig.NUMERIC_DISPLAY)==savedNumeric[0]&&mc.options.guiScale().get()==savedScale[0]);
            });
        }
        add("seal_halfway", ticks(40), () -> {
            WORKSHOP.disable();
            ClientWorkshop.send(com.otectus.immersivebrewing.workshop.WorkshopParts.K_LID, com.otectus.immersivebrewing.workshop.WorkshopAction.SEAL, 0, false);
        });
        add("sealed_state", () -> view(mc, kettlePos()) != null && view(mc, kettlePos()).view().state() == JobState.SEALED, () -> {
            checks.put("sealed_batch_visible", true);
            server(mc, (level, player) -> SEALED_PROCESS.set(((BrewersKettleBlockEntity) level.getBlockEntity(kettlePos())).liveProcess().save()));
            shot(mc, "kettle_sealed");
        });
        add("sealed_still",ticks(40),()->server(mc,(level,player)->{
            var process=((BrewersKettleBlockEntity)level.getBlockEntity(kettlePos())).liveProcess();
            checks.put("sealed_batch_frozen",process!=null&&SEALED_PROCESS.get()!=null&&SEALED_PROCESS.get().equals(process.save()));
        }));
        add("unseal", ticks(2), () -> {
            ClientWorkshop.send(com.otectus.immersivebrewing.workshop.WorkshopParts.K_LID, com.otectus.immersivebrewing.workshop.WorkshopAction.UNSEAL, 0, false);
            WORKSHOP.enable();
        });
        add("unsealed", () -> view(mc, kettlePos()) != null && view(mc, kettlePos()).view().state() == JobState.RUNNING, () -> checks.put("resumed", true));
        add("brew_ready", () -> stage(mc, kettlePos()) == com.otectus.immersivebrewing.workshop.KettleProcess.Stage.READY.ordinal(),
                () -> shot(mc, "kettle_ready"));
        add("brew_bottled", () -> !workshop(mc, kettlePos()).contains("state") && rackFinished(mc, kettlePos()) == 3, () -> {
            WORKSHOP.disable();
            shot(mc, "kettle_bottled");
            if (KEYBOARD) checks.put("keyboard_key_presses", WORKSHOP.keyPresses());
            server(mc, (level, player) -> {
                var kettle = (BrewersKettleBlockEntity) level.getBlockEntity(kettlePos());
                var result = kettle.lastResult();
                checks.put("brew_quality", result == null ? -1 : result.quality());
                checks.put("brew_extraction", result == null ? -1 : result.extraction());
                checks.put("brew_control", result == null ? -1 : result.control());
                checks.put("brew_tip", result == null ? "" : result.tipKey());
                if (KEYBOARD) checks.put("keyboard_brew_fine", result != null && result.quality() >= 70);
                checks.put("journal_recorded", com.otectus.immersivebrewing.guide.PlayerGuide.data(player).getList("history", 10).size() >= 1);
            });
        });
        add("brew_leave", ticks(5), () -> {
            if (mc.screen != null) mc.screen.onClose();
        });
        add("notice_history", ticks(5), () -> mc.setScreen(new com.otectus.immersivebrewing.client.screen.NoticeHistoryScreen(null)));
        add("notice_history_shot", ticks(5), () -> shot(mc, "notice_history"));
        add("notice_history_close", ticks(3), () -> mc.setScreen(null));
        add("brew_outputs", ticks(10), () -> server(mc, (level, player) -> {
            BrewersKettleBlockEntity kettle = (BrewersKettleBlockEntity) level.getBlockEntity(kettlePos());
            int graded = 0;
            for (int i = 0; i < 3; i++) {
                ItemStack s = kettle.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + i);
                if (PotionUtils.getPotion(s) == Potions.SWIFTNESS && BrewingMetadata.read(s).isPresent()) graded++;
            }
            checks.put("three_graded_swiftness", graded == 3);
            checks.put("fuel_after_brew", kettle.fuelCharges());
            checks.put("fuel_charged_two", kettle.fuelCharges() == 18);
            checks.put("no_extra_bottle", kettle.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + 3).isEmpty());
        }));
        add("world_finished", ticks(10), () -> shot(mc, "world_finished"));

        probe(mc, "after_kettle");
        // ---- Drink one: applied duration equals the tooltip's ----
        add("drink", ticks(10), () -> {
            BrewersKettleBlockEntity kettle = (BrewersKettleBlockEntity) mc.level.getBlockEntity(kettlePos());
            ItemStack potion = kettle.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK).copy();
            MobEffectInstance effective = PotionContentsService.effectiveEffects(potion, BrewingDefinitions.client()).get(0);
            String expected = MobEffectUtil.formatDuration(effective, 1.0F).getString();
            List<Component> tooltip = potion.getTooltipLines(mc.player, TooltipFlag.Default.NORMAL);
            boolean shown = tooltip.stream().anyMatch(c -> c.getString().contains(expected));
            checks.put("tooltip_duration", expected);
            checks.put("tooltip_shows_effective_duration", shown);
            mc.setScreen(new TooltipSheet(potion));
            server(mc, (level, player) -> {
                BrewersKettleBlockEntity serverKettle = (BrewersKettleBlockEntity) level.getBlockEntity(kettlePos());
                ItemStack drink = serverKettle.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK).copy();
                serverKettle.inventory().setStackInSlot(BrewersKettleBlockEntity.RACK, ItemStack.EMPTY);
                player.removeEffect(MobEffects.MOVEMENT_SPEED);
                Items.POTION.finishUsingItem(drink, level, player);
                MobEffectInstance applied = player.getEffect(MobEffects.MOVEMENT_SPEED);
                checks.put("applied_duration_ticks", applied == null ? -1 : applied.getDuration());
                checks.put("applied_equals_resolved", applied != null && applied.getDuration() == effective.getDuration());
            });
        });
        add("tooltip_shot", ticks(10), () -> shot(mc, "tooltip"));
        add("tooltip_close", ticks(5), () -> mc.setScreen(null));

        // ---- Alembic: a bucket fills the coolant jacket; the clamp, valves and diverter do the work ----
        add("coolant_bucket", ticks(10), () -> server(mc, (level, player) -> {
            player.removeAllEffects(); // the Swiftness just drunk would swirl particles in front of the camera
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        }));
        add("coolant_fill", () -> mc.player.getMainHandItem().is(Items.WATER_BUCKET), () -> use(mc, alembicPos()));
        // The smoke world is creative: as in vanilla, the bucket stays full in hand; the jacket's synced level is the proof.
        add("coolant_filled", () -> workshop(mc, alembicPos()).getInt("coolantMb") >= 1000, () -> server(mc, (level, player) -> {
            checks.put("coolant_from_bucket", ((AlembicBlockEntity) level.getBlockEntity(alembicPos())).coolantMb() == 1000);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }));
        add("open_alembic", () -> mc.player.getMainHandItem().isEmpty(), () -> use(mc, alembicPos()));
        add("alembic_view", () -> mc.screen instanceof WorkshopScreen, () -> {
            checks.put("charge_preview_shown", workshop(mc, alembicPos()).contains("previewOut"));
            shot(mc, "alembic_workshop");
            ClientWorkshop.send(com.otectus.immersivebrewing.workshop.WorkshopParts.A_CHARGE, com.otectus.immersivebrewing.workshop.WorkshopAction.FINISH, 0, false);
        });
        addCameraCheck("alembic", alembicPos());
        add("alembic_charged", () -> workshop(mc, alembicPos()).contains("alembic"), () -> WORKSHOP.enable());
        add("alembic_collecting", () -> workshop(mc, alembicPos()).getCompound("alembic").getBoolean("receiver"), () -> {
            checks.put("diverter_to_receiver", true);
            shot(mc, "alembic_collecting");
        });
        add("alembic_done", () -> !workshop(mc, alembicPos()).contains("state") && outputs(mc, alembicPos()) > 0, () -> {
            WORKSHOP.disable();
            shot(mc, "alembic_done");
            server(mc, (level, player) -> {
                var result = ((AlembicBlockEntity) level.getBlockEntity(alembicPos())).lastResult();
                checks.put("distillation_score", result == null ? -1 : result.control());
                checks.put("purified_quality", result == null ? -1 : result.quality());
                if (KEYBOARD) checks.put("keyboard_distillation_good", result != null && result.control() >= 70);
            });
        });
        add("alembic_leave", ticks(5), () -> {
            if (mc.screen != null) mc.screen.onClose();
        });
        add("purified_outputs", ticks(10), () -> server(mc, (level, player) -> {
            AlembicBlockEntity alembic = (AlembicBlockEntity) level.getBlockEntity(alembicPos());
            int potions = 0;
            int bottles = 0;
            for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE; i++) {
                ItemStack s = alembic.inventory().getStackInSlot(AlembicBlockEntity.OUTPUT + i);
                if (s.is(Items.POTION)) potions += s.getCount();
                if (s.is(Items.GLASS_BOTTLE)) bottles += s.getCount();
            }
            checks.put("purify_three_to_two", potions == 2 && bottles == 1);
        }));

        // ---- Notebook ----
        add("notebook", ticks(10), () -> {
            // Getting started draws the Kettle's crafting grid from the recipe the client received.
            checks.put("notebook_kettle_recipe", mc.level.getRecipeManager().byKey(ImmersiveBrewing.id("brewers_kettle")).isPresent());
            mc.setScreen(new NotebookScreen());
        });
        add("notebook_shot", ticks(10), () -> shot(mc, "notebook"));
        add("notebook_close", ticks(5), () -> mc.setScreen(null));

        // ---- 1.3.0: the Patchouli reference, its live cards, and the Ponder demonstrations ----
        add("patchouli_open", ticks(5), com.otectus.immersivebrewing.client.guide.NotebookBook::openReference);
        add("patchouli_landing", ticks(15), () -> {
            checks.put("patchouli_book_opens", com.otectus.immersivebrewing.client.guide.NotebookBook.isOpen());
            shot(mc, "notebook_patchouli");
        });
        for (String entry : List.of("start/first_batch", "brewing/reactions", "quality/score", "workspace/favorites", "controls/keys",
                "alembic/purification")) {
            String name = entry.replace('/', '_');
            add("patchouli_" + name, ticks(3), () -> com.otectus.immersivebrewing.client.guide.NotebookBook.openEntry(entry, 0));
            add("patchouli_" + name + "_shot", ticks(12), () -> {
                checks.put("patchouli_entry_" + name, com.otectus.immersivebrewing.client.guide.NotebookBook.isOpen());
                shot(mc, "notebook_patchouli_" + name);
            });
        }
        add("patchouli_close", ticks(3), () -> mc.setScreen(null));
        add("ponder_compile", ticks(3), () -> {
            if (!com.otectus.immersivebrewing.client.presentation.OptionalLibraries.ponder()) return;
            List<String> problems = com.otectus.immersivebrewing.client.compat.ponder.BrewingPonder.compileAll();
            checks.put("ponder_lessons_compile", problems.isEmpty());
            if (!problems.isEmpty()) ImmersiveBrewing.LOGGER.error("[smoketest] demonstrations failed to compile: {}", problems);
        });
        for (com.otectus.immersivebrewing.client.guide.Lessons lesson : List.of(com.otectus.immersivebrewing.client.guide.Lessons.FIRST_BREW,
                com.otectus.immersivebrewing.client.guide.Lessons.PREPARATION_MATERIALS, com.otectus.immersivebrewing.client.guide.Lessons.PURIFICATION,
                com.otectus.immersivebrewing.client.guide.Lessons.RACK_AND_CARRIER)) {
            add("ponder_open_" + lesson.id(), ticks(3), () -> com.otectus.immersivebrewing.client.guide.LessonLauncher.open(lesson));
            add("ponder_play_" + lesson.id(), ticks(160), () -> {
                if (com.otectus.immersivebrewing.client.presentation.OptionalLibraries.ponder()) {
                    checks.put("ponder_opens_" + lesson.id(), mc.screen != null && mc.screen.getClass().getName().contains("ponder"));
                }
                shot(mc, "ponder_" + lesson.id());
            });
            add("ponder_close_" + lesson.id(), ticks(3), () -> mc.setScreen(null));
        }

        // ---- Practice: client-only at the idle kettle with the same tools; nothing real changes ----
        add("practice_snapshot", ticks(5), () -> server(mc, (level, player) -> PRACTICE_BEFORE.set(ownership(level, player))));
        add("practice_request", () -> PRACTICE_BEFORE.get() != null, () -> com.otectus.immersivebrewing.client.ClientPacketHandler.practice(SessionKind.BREWING));
        add("practice_open", ticks(10), () -> use(mc, kettlePos()));
        add("practice_running", () -> com.otectus.immersivebrewing.client.workshop.PracticeBench.active(kettlePos()), () -> {
            checks.put("practice_starts_at_idle_kettle", true);
            WORKSHOP.enable();
        });
        add("practice_working", ticks(80), () -> shot(mc, "practice_kettle"));
        add("practice_done", () -> !com.otectus.immersivebrewing.client.workshop.PracticeBench.any(), () -> {
            WORKSHOP.disable();
            server(mc, (level, player) -> checks.put("practice_changes_nothing", ownership(level, player).equals(PRACTICE_BEFORE.get())));
            shot(mc, "practice_done");
        });
        add("practice_leave", ticks(5), () -> {
            if (mc.screen != null) mc.screen.onClose();
        });
        // GitHub #1 exact live client regression: SEAL / CANCEL ends active Kettle practice via PracticeBench.act without NPE.
        add("practice_seal_request", ticks(5), () -> com.otectus.immersivebrewing.client.ClientPacketHandler.practice(SessionKind.BREWING));
        add("practice_seal_open", ticks(10), () -> use(mc, kettlePos()));
        add("practice_seal_running", () -> com.otectus.immersivebrewing.client.workshop.PracticeBench.active(kettlePos()), () -> {
            ClientWorkshop.send(WorkshopParts.K_LID, com.otectus.immersivebrewing.workshop.WorkshopAction.SEAL, 0, false);
            checks.put("practice_seal_ends_cleanly", !com.otectus.immersivebrewing.client.workshop.PracticeBench.any());
        });
        add("practice_seal_leave", ticks(5), () -> {
            if (mc.screen != null) mc.screen.onClose();
        });
        // Mortar practice complete lifecycle (FINISH ends active Mortar practice cleanly without touching real Mortar).
        add("practice_mortar_request", ticks(5), () -> com.otectus.immersivebrewing.client.ClientPacketHandler.practice(SessionKind.PREPARATION));
        add("practice_mortar_open", ticks(10), () -> use(mc, mortarPos()));
        add("practice_mortar_running", () -> com.otectus.immersivebrewing.client.workshop.PracticeBench.active(mortarPos()), () -> {
            checks.put("practice_starts_at_idle_mortar", true);
            WORKSHOP.enable();
        });
        add("practice_mortar_done", () -> !com.otectus.immersivebrewing.client.workshop.PracticeBench.any(), () -> {
            WORKSHOP.disable();
            checks.put("practice_mortar_finished", true);
        });
        add("practice_mortar_leave", ticks(5), () -> {
            if (mc.screen != null) mc.screen.onClose();
        });
        // Alembic practice complete lifecycle (purification simulation runs locally without draining coolant or real bottles).
        add("practice_alembic_request", ticks(5), () -> com.otectus.immersivebrewing.client.ClientPacketHandler.practice(SessionKind.DISTILLATION));
        add("practice_alembic_open", ticks(10), () -> use(mc, alembicPos()));
        add("practice_alembic_running", () -> com.otectus.immersivebrewing.client.workshop.PracticeBench.active(alembicPos()), () -> {
            checks.put("practice_starts_at_idle_alembic", true);
            WORKSHOP.enable();
        });
        add("practice_alembic_done", () -> !com.otectus.immersivebrewing.client.workshop.PracticeBench.any(), () -> {
            WORKSHOP.disable();
            server(mc, (level, player) -> {
                checks.put("practice_all_three_stations_change_nothing", ownership(level, player).equals(PRACTICE_BEFORE.get()));
                checks.put("practice_alembic_preserves_coolant",
                        ((AlembicBlockEntity) level.getBlockEntity(alembicPos())).coolantMb() == 750);
            });
        });
        add("practice_alembic_leave", ticks(5), () -> {
            if (mc.screen != null) mc.screen.onClose();
        });

        // ---- Migration only: a batch saved by 1.1 finishes through its original interface ----
        BlockPos legacyPos = base.offset(-4, 0, 0);
        add("legacy_setup", ticks(5), () -> server(mc, (level, player) -> {
            level.setBlock(legacyPos.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(legacyPos, ModBlocks.BREWERS_KETTLE.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
            var kettle = (BrewersKettleBlockEntity) level.getBlockEntity(legacyPos);
            for (int i = 0; i < 3; i++) kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.RACK + i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY, new ItemStack(Items.NETHER_WART));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY + 1, new ItemStack(Items.SUGAR));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.PADDLE, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
            ItemStack swiftness = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.SWIFTNESS);
            var plan = com.otectus.immersivebrewing.recipe.PlanIndex.get(level.getServer().getRecipeManager()).plansFrom(kettle.rack().input()).stream()
                    .filter(candidate -> ItemStack.isSameItemSameTags(candidate.output(), swiftness))
                    .min(java.util.Comparator.comparingInt(candidate -> candidate.steps().size())).orElseThrow();
            var ledger = com.otectus.immersivebrewing.testing.LegacyBatches.brew(kettle, player, plan, 40);
            kettle.load(com.otectus.immersivebrewing.testing.LegacyBatches.withLedger(kettle, ledger));
            kettle.setChanged();
            level.sendBlockUpdated(legacyPos, kettle.getBlockState(), kettle.getBlockState(), 3);
            checks.put("legacy_batch_loaded", kettle.ledger() != null && kettle.ledger().legacy());
        }));
        // A 1.1 batch loaded into a live station refreshes its presentation inside the next chunk broadcast; block
        // changes nearby must keep reaching the client (WorkshopRegressionGameTests.buildingAnUpdatePacketNeverMarksTheChunk).
        probe(mc, "after_legacy_load");
        add("legacy_open", () -> checks.containsKey("legacy_batch_loaded"), () -> use(mc, legacyPos));
        add("legacy_view", () -> mc.screen instanceof WorkshopScreen && workshop(mc, legacyPos).getBoolean("legacy"), () -> {
            shot(mc, "legacy_workshop");
            ClientWorkshop.send(com.otectus.immersivebrewing.workshop.WorkshopParts.K_BOOK, com.otectus.immersivebrewing.workshop.WorkshopAction.LEGACY_RESUME, 0, false);
        });
        add("legacy_screen", () -> mc.screen instanceof KettleBrewScreen && ClientSession.active() != null, () -> {
            checks.put("legacy_resume_opens_original_interface", ClientSession.active().resumed);
            closeHelp(mc);
        });
        add("legacy_running", () -> mc.screen instanceof KettleBrewScreen && ClientSession.active() != null && !ClientSession.active().countingIn(), () -> {
            KettleBot bot = KettleBot.competent();
            scripted(sim -> bot.decide(((SimHandles.Brewing) sim).sim()).pack());
        });
        add("legacy_result", () -> mc.screen instanceof ResultScreen, () -> {
            ClientSession.scriptedInput = null;
            reviewResult = ClientSession.active();
            checks.put("legacy_batch_finished", reviewResult != null && reviewResult.result() != null && reviewResult.result().getInt("Q") > 0);
            shot(mc, "legacy_result");
        });
        add("legacy_close", ticks(10), () -> mc.setScreen(null));
        add("legacy_outputs", ticks(10), () -> server(mc, (level, player) -> {
            var kettle = (BrewersKettleBlockEntity) level.getBlockEntity(legacyPos);
            int graded = 0;
            for (int i = 0; i < 3; i++) {
                ItemStack out = kettle.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + i);
                if (PotionUtils.getPotion(out) == Potions.SWIFTNESS && BrewingMetadata.read(out).isPresent()) graded++;
            }
            checks.put("legacy_three_graded_swiftness", graded == 3);
        }));

        probe(mc, "after_legacy");
        // ---- The operator report, from the real command in this clean world (no test datapack loaded) ----
        add("report", ticks(5), () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                int ok = server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "immersivebrewing report");
                Path report = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("immersive_brewing")
                        .resolve("coverage-report.txt");
                try {
                    Files.createDirectories(Path.of(OUTPUT));
                    Files.copy(report, Path.of(OUTPUT, "coverage-report.txt"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    checks.put("report_written", Files.size(report) > 0);
                } catch (IOException e) {
                    checks.put("report_written", false);
                    checks.put("report_error", e.toString() + " (command result " + ok + ")");
                }
            });
        });
        add("report_done", () -> checks.containsKey("report_written"), () -> {});

        probe(mc, "after_report");
        // ---- Station gallery (spec 26.6): the remaining states, every facing, day and night ----
        add("gallery_build", ticks(5), () -> server(mc, (level, player) -> StationGallery.build(level, base)));
        add("gallery_settle", ticks(90), () -> server(mc, (level, player) -> StationGallery.settle(level)));
        add("gallery_view", ticks(20), () -> server(mc, (level, player) -> {
            player.removeAllEffects(); // the Swiftness drunk earlier would swirl particles in front of the camera
            level.setDayTime(6000);
            BlockPos row = StationGallery.row;
            player.connection.teleport(row.getX() + 0.5, row.getY(), row.getZ() + 5.5, 180F, 20F);
        }));
        add("gallery_day", ticks(30), () -> {
            checks.put("gallery_empty", view(mc, StationGallery.at(-4)) != null && view(mc, StationGallery.at(-4)).view().state() == null);
            checks.put("gallery_active", view(mc, StationGallery.at(-2)) != null && view(mc, StationGallery.at(-2)).view().state() == JobState.RUNNING);
            checks.put("gallery_sealed", view(mc, StationGallery.at(0)) != null && view(mc, StationGallery.at(0)).view().state() == JobState.SEALED);
            checks.put("gallery_held", view(mc, StationGallery.at(2)) != null && view(mc, StationGallery.at(2)).view().state() == JobState.RECOVERY);
            // The reclaiming Alembic runs on its own server clock: a client that renders more slowly (a production client
            // writing screenshots) can find it already finished. Either is right, if a finished one holds exactly its outputs.
            checks.put("gallery_reclaiming", reclaimRunningOrExact(mc, "gallery"));
            checks.put("gallery_four_facings", VisualChecks.fourFacings(mc, new BlockPos[] {StationGallery.at(-4), StationGallery.at(-2), StationGallery.at(0), StationGallery.at(2)}));
            shot(mc, "gallery_day");
        });
        add("gallery_reclaim_view", ticks(2), () -> server(mc, (level, player) -> {
            level.setDayTime(6000);
            BlockPos still = StationGallery.at(4);
            player.connection.teleport(still.getX() + 2.5, still.getY() + .3, still.getZ() - .6, 62F, 31F);
        }));
        add("gallery_reclaim_detail", ticks(10), () -> {
            var still = view(mc, StationGallery.at(4));
            boolean running = still != null && still.view().state() == JobState.RUNNING;
            checks.put("reclaim_effects_active", running ? still.visual().active() && still.view().operation() == com.otectus.immersivebrewing.batch.Operation.RECLAIM
                    : reclaimRunningOrExact(mc, "detail"));
            shot(mc, "alembic_reclaiming_detail");
        });
        add("gallery_night_time", ticks(2), () -> server(mc, (level, player) -> {
            level.setDayTime(18000);
            BlockPos row = StationGallery.row;
            player.connection.teleport(row.getX() + .5, row.getY(), row.getZ() + 5.5, 180F, 20F);
        }));
        add("gallery_night", ticks(30), () -> shot(mc, "gallery_night"));
        add("gallery_recovery_view", ticks(2), () -> server(mc, (level, player) -> {
            level.setDayTime(6000);
            BlockPos held = StationGallery.at(2);
            player.connection.teleport(held.getX() + 0.5, held.getY(), held.getZ() + 2.5, 180F, 30F);
        }));
        add("gallery_recovery", ticks(30), () -> shot(mc, "gallery_recovery"));

        // ---- A refused plan explains itself: the finished bottles' plans list what is missing ----
        add("refused_return", ticks(2), () -> server(mc, (level, player) ->
                player.connection.teleport(base.getX() + 0.5, base.getY(), base.getZ() + 3.5, 180F, 30F)));
        add("refused_open", ticks(10), () -> openMenu(mc, kettlePos()));
        add("refused_request", () -> mc.screen instanceof KettleScreen, () -> askPlanner(kettlePos()));
        add("refused_plans", () -> mc.screen instanceof KettlePlanScreen, () -> shot(mc, "plans_collect_first"));
        add("refused_close", ticks(5), () -> mc.setScreen(null));
        // ... and plans whose reagents are not loaded say exactly what is missing (the gallery's empty Kettle).
        add("missing_load", ticks(5), () -> server(mc, (level, player) -> {
            BlockPos empty = StationGallery.at(-4);
            BrewersKettleBlockEntity kettle = (BrewersKettleBlockEntity) level.getBlockEntity(empty);
            for (int i = 0; i < 3; i++) kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.RACK + i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
            player.connection.teleport(empty.getX() + 0.5, empty.getY(), empty.getZ() + 2.5, 180F, 30F);
        }));
        add("missing_open", ticks(10), () -> openMenu(mc, StationGallery.at(-4)));
        add("missing_request", () -> mc.screen instanceof KettleScreen, () -> askPlanner(StationGallery.at(-4)));
        add("missing_plans", () -> mc.screen instanceof KettlePlanScreen, () -> shot(mc, "plans_missing"));
        add("missing_close", ticks(5), () -> mc.setScreen(null));
        workflow110(mc);
        hostEdges(mc);
        if ("visual".equals(VARIANT)) visualMatrix(mc);
        if ("dense".equals(VARIANT)) denseMatrix(mc);
    }

    /** The presentation edges, after the ordinary walkthrough. */
    private static void hostEdges(Minecraft mc) {
        HostEdgeChecks.everywhere(mc, kettlePos());
    }

    // ---- Real-input journeys (variant journey, handoff 15.3 and 22.7) ----

    private static boolean observerSawCarry, observerSawPaddle, observerSawLiquid;

    private static void v1KettleStatesPlan(Minecraft mc) {
        BlockPos kPos = kettlePos();
        BlockPos k2Pos = kPos.offset(4, 0, 0);
        final FakePlayerHolder driver = new FakePlayerHolder();
        add("v1_setup", ticks(5), () -> server(mc, (level, player) -> {
            level.setDayTime(6000);
            for (int dx = -2; dx <= 6; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    level.setBlock(kPos.offset(dx, -1, dz), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState(), 3);
                }
            }
            level.setBlock(kPos, ModBlocks.BREWERS_KETTLE.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
            var kettle = (BrewersKettleBlockEntity) level.getBlockEntity(kPos);
            for (int i = 0; i < kettle.inventory().getSlots(); i++) kettle.inventory().setStackInSlot(i, ItemStack.EMPTY);
            level.setBlock(k2Pos, ModBlocks.BREWERS_KETTLE.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
            var kettle2 = (BrewersKettleBlockEntity) level.getBlockEntity(k2Pos);
            for (int i = 0; i < kettle2.inventory().getSlots(); i++) kettle2.inventory().setStackInSlot(i, ItemStack.EMPTY);
            player.connection.teleport(kPos.getX() + 0.5, kPos.getY() + 0.15, kPos.getZ() + 2.15, 180F, 33F);
            mc.options.hideGui = true;
        }));
        add("v1_shot_empty_cold", ticks(12), () -> shot(mc, "01_empty_cold"));

        add("v1_stage_supplies", ticks(10), () -> server(mc, (level, player) -> {
            var kettle = (BrewersKettleBlockEntity) level.getBlockEntity(kPos);
            for (int i = 0; i < 3; i++) kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.RACK + i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY, new ItemStack(Items.NETHER_WART));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY + 1, new ItemStack(Items.SUGAR));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER, 4));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.PADDLE, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
            kettle.changed();
        }));
        add("v1_shot_supplies_staged", ticks(15), () -> shot(mc, "02_supplies_staged"));

        add("v1_start_charged", ticks(10), () -> server(mc, (level, player) -> {
            var kettle = (BrewersKettleBlockEntity) level.getBlockEntity(kPos);
            var plans = com.otectus.immersivebrewing.recipe.PlanIndex.get(level.getServer().getRecipeManager()).plansFrom(kettle.rack().input());
            var swift = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.SWIFTNESS);
            var plan = plans.stream().filter(p -> ItemStack.isSameItemSameTags(p.output(), swift))
                    .min(java.util.Comparator.comparingInt(p -> p.steps().size())).orElseThrow();
            var fp = driver.ensure(level, kPos);
            kettle.openWorkingView(fp);
            kettle.startBrew(fp, plan.key(), 1F, 1F);
            var hand = new com.otectus.immersivebrewing.testing.WorkshopHand(fp, kPos);
            for (int i = 0; i < 3; i++) hand.act(WorkshopParts.K_RACK + i, com.otectus.immersivebrewing.workshop.WorkshopAction.POUR, i);
            hand.act(WorkshopParts.K_BURNER, com.otectus.immersivebrewing.workshop.WorkshopAction.SET_CONTROL, 0);
        }));
        add("v1_shot_charged_cold", ticks(35), () -> shot(mc, "03_charged_cold"));

        for (int b = 1; b <= 4; b++) {
            final int step = b;
            add("v1_burner_" + step, ticks(10), () -> server(mc, (level, player) -> {
                var kettle = (BrewersKettleBlockEntity) level.getBlockEntity(kPos);
                var fp = driver.ensure(level, kPos);
                new com.otectus.immersivebrewing.testing.WorkshopHand(fp, kPos)
                        .act(WorkshopParts.K_BURNER, com.otectus.immersivebrewing.workshop.WorkshopAction.SET_CONTROL, step * 2);
                if (kettle.liveProcess() != null) kettle.markWorkshopDirty(true);
            }));
            add("v1_shot_burner_" + step, ticks(12), () -> shot(mc, String.format("%02d_burner_step_%d", 3 + step, step)));
        }

        add("v1_dose_reacting", ticks(5), () -> server(mc, (level, player) -> {
            driver.active = true;
            driver.stopAtReady = true;
            driver.tender = com.otectus.immersivebrewing.testing.KettleTender.competent();
        }));
        add("v1_wait_reacting", () -> {
            server(mc, (level, player) -> driver.tick(level, kPos));
            return stage(mc, kPos) == com.otectus.immersivebrewing.workshop.KettleProcess.Stage.REACTING.ordinal();
        }, () -> {
            driver.active = false;
            shot(mc, "08_reacting_foam");
        });

        add("v1_second_family_setup", ticks(10), () -> server(mc, (level, player) -> {
            var kettle2 = (BrewersKettleBlockEntity) level.getBlockEntity(k2Pos);
            for (int i = 0; i < 3; i++) kettle2.inventory().setStackInSlot(BrewersKettleBlockEntity.RACK + i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
            kettle2.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY, new ItemStack(Items.NETHER_WART));
            kettle2.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY + 1, new ItemStack(Items.MAGMA_CREAM));
            kettle2.inventory().setStackInSlot(BrewersKettleBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER, 4));
            kettle2.inventory().setStackInSlot(BrewersKettleBlockEntity.PADDLE, new ItemStack(ModItems.IRON_BREWING_PADDLE.get()));
            var plans = com.otectus.immersivebrewing.recipe.PlanIndex.get(level.getServer().getRecipeManager()).plansFrom(kettle2.rack().input());
            var fr = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.FIRE_RESISTANCE);
            var plan = plans.stream().filter(p -> ItemStack.isSameItemSameTags(p.output(), fr))
                    .min(java.util.Comparator.comparingInt(p -> p.steps().size())).orElseThrow();
            var fp2 = driver.ensure2(level, k2Pos);
            kettle2.openWorkingView(fp2);
            kettle2.startBrew(fp2, plan.key(), 1F, 1F);
            var hand = new com.otectus.immersivebrewing.testing.WorkshopHand(fp2, k2Pos);
            for (int i = 0; i < 3; i++) hand.act(WorkshopParts.K_RACK + i, com.otectus.immersivebrewing.workshop.WorkshopAction.POUR, i);
            hand.act(WorkshopParts.K_BURNER, com.otectus.immersivebrewing.workshop.WorkshopAction.SET_CONTROL, 6);
            driver.active2 = true;
            player.connection.teleport(k2Pos.getX() + 0.5, k2Pos.getY() + 0.15, k2Pos.getZ() + 2.15, 180F, 33F);
        }));
        add("v1_wait_second_family", () -> {
            server(mc, (level, player) -> driver.tick2(level, k2Pos));
            return stage(mc, k2Pos) == com.otectus.immersivebrewing.workshop.KettleProcess.Stage.REACTING.ordinal();
        }, () -> {
            driver.active2 = false;
            shot(mc, "09_reacting_streaks");
        });

        add("v1_sealed_setup", ticks(10), () -> server(mc, (level, player) -> {
            player.connection.teleport(kPos.getX() + 0.5, kPos.getY() + 0.15, kPos.getZ() + 2.15, 180F, 33F);
            var fp = driver.ensure(level, kPos);
            new com.otectus.immersivebrewing.testing.WorkshopHand(fp, kPos).act(WorkshopParts.K_LID, com.otectus.immersivebrewing.workshop.WorkshopAction.SEAL, 0);
        }));
        add("v1_shot_sealed", ticks(18), () -> shot(mc, "10_sealed"));

        add("v1_unseal_and_finish", ticks(10), () -> server(mc, (level, player) -> {
            var kettle = (BrewersKettleBlockEntity) level.getBlockEntity(kPos);
            var fp = driver.ensure(level, kPos);
            kettle.openWorkingView(fp);
            new com.otectus.immersivebrewing.testing.WorkshopHand(fp, kPos).act(WorkshopParts.K_LID, com.otectus.immersivebrewing.workshop.WorkshopAction.UNSEAL, 0);
            driver.active = true;
            driver.stopAtReady = true;
        }));
        add("v1_wait_settled", () -> {
            server(mc, (level, player) -> driver.tick(level, kPos));
            return stage(mc, kPos) == com.otectus.immersivebrewing.workshop.KettleProcess.Stage.READY.ordinal();
        }, () -> {
            driver.active = false;
            shot(mc, "11_settled_ready");
        });

        add("v1_trigger_fill", ticks(15), () -> server(mc, (level, player) -> {
            var fp = driver.ensure(level, kPos);
            new com.otectus.immersivebrewing.testing.WorkshopHand(fp, kPos).act(WorkshopParts.K_RACK, com.otectus.immersivebrewing.workshop.WorkshopAction.FILL, 0);
        }));
        add("v1_shot_filling", ticks(6), () -> shot(mc, "12_filling"));

        add("v1_fill_rest", ticks(20), () -> server(mc, (level, player) -> {
            var fp = driver.ensure(level, kPos);
            new com.otectus.immersivebrewing.testing.WorkshopHand(fp, kPos).batch(WorkshopParts.K_SPOUT, com.otectus.immersivebrewing.workshop.WorkshopAction.FILL, -1);
        }));
        add("v1_wait_finished_settle", () -> {
            return !workshop(mc, kPos).contains("state") && rackFinished(mc, kPos) == 3;
        }, () -> {
        });
        add("v1_shot_finished", ticks(25), () -> shot(mc, "13_finished_waiting"));
        add("v1_done", () -> pendingShot == null, () -> checks.put("v1_states_captured", true));
    }

    private static void v3AlembicStatesPlan(Minecraft mc) {
        BlockPos aPos = alembicPos();
        BlockPos a2Pos = aPos.offset(-4, 0, 0);
        final FakePlayerHolder driver = new FakePlayerHolder();
        add("v3_setup", ticks(5), () -> server(mc, (level, player) -> {
            level.setDayTime(6000);
            for (int dx = -6; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    level.setBlock(aPos.offset(dx, -1, dz), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState(), 3);
                }
            }
            for (BlockPos p : List.of(aPos, a2Pos)) {
                level.setBlock(p, ModBlocks.ALEMBIC.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
                var al = (AlembicBlockEntity) level.getBlockEntity(p);
                for (int i = 0; i < al.inventory().getSlots(); i++) al.inventory().setStackInSlot(i, ItemStack.EMPTY);
            }
            player.connection.teleport(aPos.getX() - 0.45, aPos.getY() + 0.02, aPos.getZ() + 1.95, -151.0F, 22.0F);
            mc.options.hideGui = true;
        }));
        add("v3_shot_empty", ticks(12), () -> shot(mc, "01_empty_dry"));

        add("v3_fill_jacket", ticks(6), () -> server(mc, (level, player) -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        }));
        add("v3_fill_use", () -> mc.player.getMainHandItem().is(Items.WATER_BUCKET), () -> use(mc, aPos));
        add("v3_jacket_ready", () -> workshop(mc, aPos).getInt("coolantMb") >= 1000, () -> server(mc, (level, player) -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }));
        add("v3_shot_jacket", ticks(10), () -> shot(mc, "02_jacket_filled"));

        add("v3_charge_unclamped", ticks(8), () -> server(mc, (level, player) -> {
            var al = (AlembicBlockEntity) level.getBlockEntity(aPos);
            for (int i = 0; i < 3; i++) al.inventory().setStackInSlot(AlembicBlockEntity.INPUT + i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.STRENGTH));
            al.inventory().setStackInSlot(AlembicBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER, 4));
            var fp = driver.ensure(level, aPos);
            al.openWorkingView(fp);
            new com.otectus.immersivebrewing.testing.WorkshopHand(fp, aPos)
                    .act(WorkshopParts.A_CHARGE, com.otectus.immersivebrewing.workshop.WorkshopAction.FINISH, 0);
        }));
        add("v3_shot_charged_unclamped", ticks(15), () -> shot(mc, "03_charged_unclamped"));

        add("v3_clamp_cold", ticks(8), () -> server(mc, (level, player) -> {
            var fp = driver.ensure(level, aPos);
            new com.otectus.immersivebrewing.testing.WorkshopHand(fp, aPos)
                    .act(WorkshopParts.A_CLAMP, com.otectus.immersivebrewing.workshop.WorkshopAction.SET_CONTROL, 1);
        }));
        add("v3_shot_clamped_cold", ticks(16), () -> shot(mc, "04_clamped_cold"));

        add("v3_heating", ticks(8), () -> server(mc, (level, player) -> {
            var fp = driver.ensure(level, aPos);
            var hand = new com.otectus.immersivebrewing.testing.WorkshopHand(fp, aPos);
            hand.act(WorkshopParts.A_BURNER, com.otectus.immersivebrewing.workshop.WorkshopAction.SET_CONTROL, 3);
            hand.act(WorkshopParts.A_VALVE, com.otectus.immersivebrewing.workshop.WorkshopAction.SET_CONTROL, 2);
        }));
        add("v3_shot_heating", ticks(18), () -> shot(mc, "05_heating"));

        add("v3_heads_enable", ticks(5), () -> { driver.alembicActive = true; });
        add("v3_wait_heads", () -> {
            server(mc, (level, player) -> driver.tickAlembic(level, aPos));
            return workshop(mc, aPos).getCompound("alembic").getByte("condensate") == com.otectus.immersivebrewing.workshop.AlembicProcess.Condensate.CLOUDY.ordinal();
        }, () -> {
            driver.alembicActive = false;
            shot(mc, "06_heads_waste");
        });

        add("v3_heart_enable", ticks(8), () -> { driver.alembicActive = true; });
        add("v3_wait_heart", () -> {
            server(mc, (level, player) -> driver.tickAlembic(level, aPos));
            var alTag = workshop(mc, aPos).getCompound("alembic");
            return alTag.getByte("condensate") == com.otectus.immersivebrewing.workshop.AlembicProcess.Condensate.CLEAR.ordinal()
                    && alTag.getBoolean("receiver") && alTag.getByte("toReceiver") >= 25;
        }, () -> {
            driver.alembicActive = false;
            shot(mc, "07_heart_receiver");
        });

        add("v3_tails_enable", ticks(8), () -> { driver.alembicActive = true; });
        add("v3_wait_tails", () -> {
            server(mc, (level, player) -> driver.tickAlembic(level, aPos));
            var alTag = workshop(mc, aPos).getCompound("alembic");
            return alTag.getByte("condensate") >= com.otectus.immersivebrewing.workshop.AlembicProcess.Condensate.HAZE_RISING.ordinal();
        }, () -> {
            driver.alembicActive = false;
            shot(mc, "08_tails_hazy");
        });

        add("v3_reclaim_setup", ticks(8), () -> server(mc, (level, player) -> {
            var al2 = (AlembicBlockEntity) level.getBlockEntity(a2Pos);
            for (int i = 0; i < 3; i++) al2.inventory().setStackInSlot(AlembicBlockEntity.INPUT + i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.STRENGTH));
            al2.inventory().setStackInSlot(AlembicBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER, 4));
            var fp2 = driver.ensure2(level, a2Pos);
            al2.openWorkingView(fp2);
            var hand = new com.otectus.immersivebrewing.testing.WorkshopHand(fp2, a2Pos);
            hand.act(WorkshopParts.A_MODE, com.otectus.immersivebrewing.workshop.WorkshopAction.SET_CONTROL, 1);
            hand.act(WorkshopParts.A_CHARGE, com.otectus.immersivebrewing.workshop.WorkshopAction.FINISH, 0);
            player.connection.teleport(a2Pos.getX() - 0.45, a2Pos.getY() + 0.02, a2Pos.getZ() + 1.95, -151.0F, 22.0F);
        }));
        add("v3_wait_reclaim", () -> workshop(mc, a2Pos).getByte("reclaimProgress") >= 30, () -> shot(mc, "09_reclaim_mode"));

        add("v3_finish_enable", ticks(8), () -> server(mc, (level, player) -> {
            player.connection.teleport(aPos.getX() - 0.45, aPos.getY() + 0.02, aPos.getZ() + 1.95, -151.0F, 22.0F);
            driver.alembicActive = true;
        }));
        add("v3_wait_finished", () -> {
            server(mc, (level, player) -> driver.tickAlembic(level, aPos));
            return !workshop(mc, aPos).contains("state") && outputs(mc, aPos) > 0;
        }, () -> {
            driver.alembicActive = false;
        });
        add("v3_shot_finished", ticks(12), () -> shot(mc, "10_finished_output"));
        add("v3_done", () -> pendingShot == null, () -> checks.put("v3_states_captured", true));
    }

    private static void aim(net.minecraft.server.level.ServerPlayer player, double px, double py, double pz, double tx, double ty, double tz) {
        double dx = tx - px;
        double dy = ty - (py + 1.62);
        double dz = tz - pz;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, Math.hypot(dx, dz)));
        player.connection.teleport(px, py, pz, yaw, pitch);
    }

    private static void showcasePlan(Minecraft mc) {
        BlockPos room = base.offset(0, 0, 20);
        BlockPos mortarPos = room.offset(-3, 0, 0);
        BlockPos kPos = room.offset(0, 0, 0);
        BlockPos aPos = room.offset(3, 0, 0);
        BlockPos rackPos = room.offset(-3, 1, -3);
        final FakePlayerHolder driver = new FakePlayerHolder();

        add("showcase_setup", ticks(6), () -> server(mc, (level, player) -> {
            level.setDayTime(4500);
            var blocks = net.minecraft.world.level.block.Blocks.class;
            var planks = net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState();
            var diorite = net.minecraft.world.level.block.Blocks.POLISHED_DIORITE.defaultBlockState();
            var bricks = net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState();
            var log = net.minecraft.world.level.block.Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
            var slabTop = net.minecraft.world.level.block.Blocks.SPRUCE_SLAB.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP);
            var pane = net.minecraft.world.level.block.Blocks.GLASS_PANE.defaultBlockState();
            var leaves = net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
            var barrel = net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.BarrelBlock.FACING, Direction.UP);
            var lantern = net.minecraft.world.level.block.Blocks.LANTERN.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true);

            // Floor: spruce planks with a bright diorite apothecary bay under the stations
            for (int dx = -6; dx <= 6; dx++) {
                for (int dz = -4; dz <= 6; dz++) {
                    boolean bay = dx >= -4 && dx <= 4 && dz >= -2 && dz <= 1;
                    level.setBlock(room.offset(dx, -1, dz), bay ? diorite : planks, 3);
                }
            }
            // Back & side walls (stone brick wainscoting + spruce upper + glass windows + rafters)
            for (int dx = -6; dx <= 6; dx++) {
                for (int dy = 0; dy <= 4; dy++) {
                    boolean isPillar = dx == -6 || dx == -1 || dx == 5 || dx == 6;
                    boolean backWin = !isPillar && dx >= 0 && dx <= 4 && (dy == 2 || dy == 3);
                    level.setBlock(room.offset(dx, dy, -4), isPillar ? log : (backWin ? pane : (dy <= 1 ? bricks : planks)), 3);
                }
                level.setBlock(room.offset(dx, 4, -3), slabTop, 3);
            }
            for (int dz = -3; dz <= 6; dz++) {
                for (int dy = 0; dy <= 4; dy++) {
                    boolean isPillar = dz == -3 || dz == 2 || dz == 6;
                    boolean sideWin = !isPillar && dz >= -2 && dz <= 0 && (dy == 2 || dy == 3);
                    level.setBlock(room.offset(-6, dy, dz), isPillar ? log : (sideWin ? pane : (dy <= 1 ? bricks : planks)), 3);
                    boolean rightWin = !isPillar && (dz >= -2 && dz <= 0 || dz >= 3 && dz <= 5) && (dy == 2 || dy == 3);
                    level.setBlock(room.offset(6, dy, dz), isPillar ? log : (rightWin ? pane : (dy <= 1 ? bricks : planks)), 3);
                }
                level.setBlock(room.offset(-1, 4, dz), log, 3);
                level.setBlock(room.offset(5, 4, dz), log, 3);
            }
            var glassBlock = net.minecraft.world.level.block.Blocks.GLASS.defaultBlockState();
            for (int dx = -6; dx <= 6; dx++) {
                for (int dz = -4; dz <= 6; dz++) {
                    boolean skylight = dx >= -4 && dx <= 4 && (dz == 2 || dz == 3);
                    boolean beam = dx == -6 || dx == -1 || dx == 5 || dx == 6;
                    level.setBlock(room.offset(dx, 5, dz), skylight ? glassBlock : (beam ? log : planks), 3);
                }
            }
            // Greenery hedges outside windows + bookshelves + crafting table + back cabinet
            for (int dx = 0; dx <= 4; dx++) {
                level.setBlock(room.offset(dx, 0, -5), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState(), 3);
                level.setBlock(room.offset(dx, 1, -5), leaves, 3);
                if (dx % 2 == 0) level.setBlock(room.offset(dx, 2, -5), leaves, 3);
            }
            for (int dz = -2; dz <= 0; dz++) {
                level.setBlock(room.offset(-7, 0, dz), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState(), 3);
                level.setBlock(room.offset(-7, 1, dz), leaves, 3);
            }
            for (int dx = -4; dx <= -2; dx++) level.setBlock(room.offset(dx, 0, -3), barrel, 3);
            level.setBlock(room.offset(-5, 0, -3), net.minecraft.world.level.block.Blocks.CRAFTING_TABLE.defaultBlockState(), 3);
            for (int dz = -3; dz <= -2; dz++) {
                level.setBlock(room.offset(5, 0, dz), net.minecraft.world.level.block.Blocks.BOOKSHELF.defaultBlockState(), 3);
                level.setBlock(room.offset(5, 1, dz), net.minecraft.world.level.block.Blocks.BOOKSHELF.defaultBlockState(), 3);
            }
            level.setBlock(room.offset(5, 2, -3), net.minecraft.world.level.block.Blocks.POTTED_OAK_SAPLING.defaultBlockState(), 3);

            // Overhead partial beam brackets & warm lanterns
            level.setBlock(room.offset(-5, 4, -2), slabTop, 3);
            level.setBlock(room.offset(-5, 3, -2), lantern, 3);
            level.setBlock(room.offset(2, 3, -3), lantern, 3);
            level.setBlock(room.offset(5, 4, 0), slabTop, 3);
            level.setBlock(room.offset(5, 3, 0), lantern, 3);

            // Stocked Apothecary Rack on back barrel counter
            level.setBlock(rackPos, ModBlocks.APOTHECARY_RACK.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
            var rack = (com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity) level.getBlockEntity(rackPos);
            var rackPotions = new net.minecraft.world.item.alchemy.Potion[] {
                    Potions.SWIFTNESS, Potions.HEALING, Potions.FIRE_RESISTANCE,
                    Potions.STRENGTH, Potions.NIGHT_VISION, Potions.POISON
            };
            var rackNames = new String[] {"Swift", "Heal", "Fire", "Str", "Night", "Pois"};
            for (int i = 0; i < 6; i++) {
                rack.inventory().setStackInSlot(i, PotionUtils.setPotion(new ItemStack(Items.POTION), rackPotions[i]));
                rack.setLabel(i, rackNames[i]);
            }
            rack.setChanged();
            level.sendBlockUpdated(rackPos, rack.getBlockState(), rack.getBlockState(), 3);

            // 6 Item Frames on the spruce wall displaying overhauled tools & supplies
            ItemStack[] wallItems = {
                    new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()),
                    new ItemStack(ModItems.IRON_BREWING_PADDLE.get()),
                    new ItemStack(ModItems.BREWERS_NOTEBOOK.get()),
                    new ItemStack(ModItems.PREPARED_REAGENT_KIT.get()),
                    new ItemStack(ModItems.BATCH_CARRIER.get()),
                    new ItemStack(ModItems.SPENT_ALCHEMICAL_SALT.get())
            };
            for (int i = 0; i < wallItems.length; i++) {
                BlockPos fPos = room.offset(-4 + (i % 3), 3 - (i / 3), -3);
                var frame = new net.minecraft.world.entity.decoration.ItemFrame(level, fPos, Direction.SOUTH);
                frame.setItem(wallItems[i], false);
                level.addFreshEntity(frame);
            }

            // Three showcase stations on the main bench (facing SOUTH)
            level.setBlock(mortarPos, ModBlocks.APOTHECARY_MORTAR.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
            var mortar = (ApothecaryMortarBlockEntity) level.getBlockEntity(mortarPos);
            mortar.inventory().setStackInSlot(ApothecaryMortarBlockEntity.INPUT, new ItemStack(Items.SUGAR));

            level.setBlock(kPos, ModBlocks.BREWERS_KETTLE.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
            var kettle = (BrewersKettleBlockEntity) level.getBlockEntity(kPos);
            for (int i = 0; i < 3; i++) kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.RACK + i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY, new ItemStack(Items.NETHER_WART));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY + 1, new ItemStack(Items.SUGAR));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER, 6));
            kettle.inventory().setStackInSlot(BrewersKettleBlockEntity.PADDLE, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
            var plans = com.otectus.immersivebrewing.recipe.PlanIndex.get(level.getServer().getRecipeManager()).plansFrom(kettle.rack().input());
            var swift = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.SWIFTNESS);
            var plan = plans.stream().filter(p -> ItemStack.isSameItemSameTags(p.output(), swift))
                    .min(java.util.Comparator.comparingInt(p -> p.steps().size())).orElseThrow();
            var fpK = driver.ensure(level, kPos);
            kettle.openWorkingView(fpK);
            kettle.startBrew(fpK, plan.key(), 1F, 1F);
            var kHand = new com.otectus.immersivebrewing.testing.WorkshopHand(fpK, kPos);
            for (int i = 0; i < 3; i++) kHand.act(WorkshopParts.K_RACK + i, com.otectus.immersivebrewing.workshop.WorkshopAction.POUR, i);
            kHand.act(WorkshopParts.K_BURNER, com.otectus.immersivebrewing.workshop.WorkshopAction.SET_CONTROL, 6);
            driver.active = true;
            driver.stopAtReady = true;

            level.setBlock(aPos, ModBlocks.ALEMBIC.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
            var alembic = (AlembicBlockEntity) level.getBlockEntity(aPos);
            for (int i = 0; i < 3; i++) alembic.inventory().setStackInSlot(AlembicBlockEntity.INPUT + i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.STRENGTH));
            alembic.inventory().setStackInSlot(AlembicBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER, 6));
            alembic.inventory().setStackInSlot(AlembicBlockEntity.FUEL + 0, new ItemStack(Items.BLAZE_POWDER, 6));
            driver.ensure2(level, aPos);
            mc.options.hideGui = true;
        }));
        add("showcase_fill_coolant", ticks(4), () -> server(mc, (level, player) -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
            aim(player, aPos.getX() + 0.5, aPos.getY() + 0.3, aPos.getZ() + 1.8, aPos.getX() + 0.5, aPos.getY() + 0.5, aPos.getZ() + 0.5);
        }));
        add("showcase_coolant_use", () -> mc.player.getMainHandItem().is(Items.WATER_BUCKET), () -> use(mc, aPos));
        add("showcase_start_alembic", () -> workshop(mc, aPos).getInt("coolantMb") >= 1000, () -> server(mc, (level, player) -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            var al = (AlembicBlockEntity) level.getBlockEntity(aPos);
            var fpA = driver.ensure2(level, aPos);
            al.openWorkingView(fpA);
            new com.otectus.immersivebrewing.testing.WorkshopHand(fpA, aPos)
                    .act(WorkshopParts.A_CHARGE, com.otectus.immersivebrewing.workshop.WorkshopAction.FINISH, 0);
            driver.alembicActive = true;
        }));
        add("showcase_wait_both_active", () -> {
            server(mc, (level, player) -> {
                driver.tick(level, kPos);
                driver.tickAlembicAt(level, aPos, driver.ensure2(level, aPos));
            });
            var kReady = stage(mc, kPos) == com.otectus.immersivebrewing.workshop.KettleProcess.Stage.REACTING.ordinal();
            var aTag = workshop(mc, aPos).getCompound("alembic");
            var aReady = aTag.getByte("condensate") == com.otectus.immersivebrewing.workshop.AlembicProcess.Condensate.CLEAR.ordinal()
                    && aTag.getBoolean("receiver") && aTag.getByte("toReceiver") >= 30;
            return kReady && aReady;
        }, () -> {
            driver.active = false;
            driver.alembicActive = false;
        });

        // 01: Daytime wide hero shot
        add("showcase_pos_01", ticks(10), () -> server(mc, (level, player) -> {
            player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
            aim(player, room.getX() - 3.6, room.getY() + 0.85, room.getZ() + 3.45, room.getX() + 0.25, room.getY() + 0.65, room.getZ() - 0.8);
        }));
        add("showcase_shot_01", ticks(12), () -> shot(mc, "01-apothecary-workshop"));

        // 02: Kettle tight front-right 3/4 (copper bands, firebox embers & flames, lectern, bottles)
        add("showcase_pos_02", ticks(6), () -> server(mc, (level, player) -> {
            aim(player, kPos.getX() + 1.52, kPos.getY() - 0.65, kPos.getZ() + 2.08, kPos.getX() + 0.50, kPos.getY() + 0.50, kPos.getZ() + 0.52);
        }));
        add("showcase_shot_02", ticks(12), () -> shot(mc, "02-kettle-copper-and-flames"));

        // 03: Kettle elevated hands-on look inside cauldron
        add("showcase_pos_03", ticks(6), () -> server(mc, (level, player) -> {
            aim(player, kPos.getX() - 0.15, kPos.getY() + 0.52, kPos.getZ() + 1.72, kPos.getX() + 0.5, kPos.getY() + 0.46, kPos.getZ() + 0.5);
        }));
        add("showcase_shot_03", ticks(12), () -> shot(mc, "03-kettle-hands-on-brewing"));

        // 04: Alembic tight front-left 3/4 (reworked handwheel/valve + condenser + sight strip + receiver)
        add("showcase_pos_04", ticks(6), () -> server(mc, (level, player) -> {
            aim(player, aPos.getX() - 0.55, aPos.getY() + 0.05, aPos.getZ() + 1.92, aPos.getX() + 0.5, aPos.getY() + 0.46, aPos.getZ() + 0.5);
        }));
        add("showcase_shot_04", ticks(12), () -> shot(mc, "04-alembic-distillation"));

        // 05: Low eye-level macro close-up squarely on the reworked left-side coolant valve column, 5x5 spoked handwheel, & condenser coil
        add("showcase_pos_05", ticks(6), () -> server(mc, (level, player) -> {
            aim(player, aPos.getX() - 1.10, aPos.getY() - 1.05, aPos.getZ() + 1.15, aPos.getX() + 0.62, aPos.getY() + 0.54, aPos.getZ() + 0.60);
        }));
        add("showcase_shot_05", ticks(12), () -> shot(mc, "05-alembic-valve-and-condenser"));

        // 09: Dusk lantern-lit hero shot while BOTH Kettle and Alembic are actively lit and glowing!
        add("showcase_pos_09", ticks(6), () -> server(mc, (level, player) -> {
            level.setDayTime(13600);
            aim(player, room.getX() - 3.6, room.getY() + 0.85, room.getZ() + 3.45, room.getX() + 0.25, room.getY() + 0.65, room.getZ() - 0.8);
        }));
        add("showcase_shot_09", ticks(15), () -> shot(mc, "09-lantern-lit-workshop"));

        // Restore bright daytime and stage Rack, Reclaim Alembic, Finished Kettle, and Sealed Kettle
        add("showcase_pos_10", ticks(6), () -> server(mc, (level, player) -> {
            level.setDayTime(4500);
            aim(player, rackPos.getX() + 0.9, room.getY() + 0.95, rackPos.getZ() + 3.9, rackPos.getX() + 0.85, rackPos.getY() + 1.05, rackPos.getZ() - 0.2);
        }));
        add("showcase_shot_10", ticks(12), () -> shot(mc, "10-apothecary-rack-and-tools"));

        // 06: Alembic in Reclamation mode (remove old block first so new BlockEntity replaces cleanly!)
        add("showcase_reclaim_clear", ticks(4), () -> server(mc, (level, player) -> {
            level.removeBlockEntity(aPos);
            level.setBlock(aPos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        }));
        add("showcase_reclaim_setup", ticks(6), () -> server(mc, (level, player) -> {
            level.setBlock(aPos, ModBlocks.ALEMBIC.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
            var al = (AlembicBlockEntity) level.getBlockEntity(aPos);
            for (int i = 0; i < 3; i++) al.inventory().setStackInSlot(AlembicBlockEntity.INPUT + i, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.STRENGTH));
            al.inventory().setStackInSlot(AlembicBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER, 4));
            var fpA = driver.ensure2(level, aPos);
            al.openWorkingView(fpA);
            var h = new com.otectus.immersivebrewing.testing.WorkshopHand(fpA, aPos);
            h.act(WorkshopParts.A_MODE, com.otectus.immersivebrewing.workshop.WorkshopAction.SET_CONTROL, 1);
            h.act(WorkshopParts.A_CHARGE, com.otectus.immersivebrewing.workshop.WorkshopAction.FINISH, 0);
            aim(player, aPos.getX() - 0.35, aPos.getY() + 0.35, aPos.getZ() + 1.75, aPos.getX() + 0.5, aPos.getY() + 0.65, aPos.getZ() + 0.52);
        }));
        add("showcase_wait_reclaim", () -> workshop(mc, aPos).getByte("reclaimProgress") >= 35, () -> shot(mc, "06-alembic-reclamation"));

        // 08: Sealed Kettle with woven linen cover + wax seal
        add("showcase_seal_kettle", ticks(8), () -> server(mc, (level, player) -> {
            var fpK = driver.ensure(level, kPos);
            new com.otectus.immersivebrewing.testing.WorkshopHand(fpK, kPos).act(WorkshopParts.K_LID, com.otectus.immersivebrewing.workshop.WorkshopAction.SEAL, 0);
            aim(player, kPos.getX() + 1.35, kPos.getY() + 0.15, kPos.getZ() + 1.75, kPos.getX() + 0.5, kPos.getY() + 0.5, kPos.getZ() + 0.5);
        }));
        add("showcase_shot_08", ticks(16), () -> shot(mc, "08-kettle-sealed-linen"));

        // 07: Unseal and drive Kettle to finished batch (3 glowing potions + brass pips on left lectern)
        add("showcase_finish_kettle", ticks(8), () -> server(mc, (level, player) -> {
            var fpK = driver.ensure(level, kPos);
            ((BrewersKettleBlockEntity) level.getBlockEntity(kPos)).openWorkingView(fpK);
            new com.otectus.immersivebrewing.testing.WorkshopHand(fpK, kPos).act(WorkshopParts.K_LID, com.otectus.immersivebrewing.workshop.WorkshopAction.UNSEAL, 0);
            driver.active = true;
            driver.stopAtReady = false;
            aim(player, kPos.getX() - 1.25, kPos.getY() - 0.45, kPos.getZ() + 1.88, kPos.getX() + 0.50, kPos.getY() + 0.54, kPos.getZ() + 0.50);
        }));
        add("showcase_wait_finished", () -> {
            server(mc, (level, player) -> driver.tick(level, kPos));
            return !workshop(mc, kPos).contains("state") && rackFinished(mc, kPos) == 3;
        }, () -> { driver.active = false; });
        add("showcase_shot_07", ticks(25), () -> shot(mc, "07-kettle-finished-batch"));

        // 11 & 12: Notebook GUI shots (1920x1080 GUI scale 3; stay in SPECTATOR so no hotbar/hand pokes behind UI)
        add("showcase_notebook_11", ticks(8), () -> {
            mc.options.hideGui = false;
            mc.setScreen(new NotebookScreen());
            VisualChecks.notebookTab(mc.screen, "start");
        });
        add("showcase_shot_11", ticks(8), () -> shot(mc, "11-brewers-notebook"));
        add("showcase_notebook_12", ticks(6), () -> {
            VisualChecks.notebookTab(mc.screen, "recipes");
        });
        add("showcase_shot_12", ticks(8), () -> shot(mc, "12-recipe-catalog"));
        add("showcase_done", () -> pendingShot == null, () -> {
            mc.setScreen(null);
            server(mc, (level, player) -> player.setGameMode(net.minecraft.world.level.GameType.CREATIVE));
            checks.put("showcase_captured", true);
        });
    }

    private static final class FakePlayerHolder {
        net.minecraftforge.common.util.FakePlayer fp, fp2;
        com.otectus.immersivebrewing.testing.KettleTender tender = com.otectus.immersivebrewing.testing.KettleTender.competent();
        com.otectus.immersivebrewing.testing.KettleTender tender2 = com.otectus.immersivebrewing.testing.KettleTender.competent();
        com.otectus.immersivebrewing.testing.AlembicTender alembicTender = com.otectus.immersivebrewing.testing.AlembicTender.competent();
        boolean active, active2, stopAtReady, alembicActive;

        net.minecraftforge.common.util.FakePlayer ensure(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
            if (fp == null) {
                fp = new net.minecraftforge.common.util.FakePlayer(level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "V1Review"));
            }
            fp.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.0);
            return fp;
        }

        net.minecraftforge.common.util.FakePlayer ensure2(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
            if (fp2 == null) {
                fp2 = new net.minecraftforge.common.util.FakePlayer(level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "V1Review2"));
            }
            fp2.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.0);
            return fp2;
        }

        void tick(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
            if (!active) return;
            if (level.getBlockEntity(pos) instanceof BrewersKettleBlockEntity kettle && kettle.ledger() != null) {
                if (stopAtReady && kettle.liveProcess() != null
                        && kettle.liveProcess().stage() == com.otectus.immersivebrewing.workshop.KettleProcess.Stage.READY) {
                    return;
                }
                tender.tick(kettle, new com.otectus.immersivebrewing.testing.WorkshopHand(ensure(level, pos), pos));
            }
        }

        void tick2(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
            if (!active2) return;
            if (level.getBlockEntity(pos) instanceof BrewersKettleBlockEntity kettle && kettle.ledger() != null) {
                if (kettle.liveProcess() != null
                        && kettle.liveProcess().stage() == com.otectus.immersivebrewing.workshop.KettleProcess.Stage.REACTING) {
                    return;
                }
                tender2.tick(kettle, new com.otectus.immersivebrewing.testing.WorkshopHand(ensure2(level, pos), pos));
            }
        }

        void tickAlembic(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
            tickAlembicAt(level, pos, ensure(level, pos));
        }

        void tickAlembicAt(net.minecraft.server.level.ServerLevel level, BlockPos pos, net.minecraftforge.common.util.FakePlayer player) {
            if (!alembicActive) return;
            if (level.getBlockEntity(pos) instanceof AlembicBlockEntity alembic && alembic.ledger() != null) {
                alembicTender.tick(alembic, new com.otectus.immersivebrewing.testing.WorkshopHand(player, pos));
            }
        }
    }

    private static void journeyPlan(Minecraft mc) {
        BlockPos kettle = base.offset(0, 0, 12), mortar = base.offset(-4, 0, 12), alembic = base.offset(4, 0, 12), watched = base.offset(9, 0, 12);
        add("journey_setup", ticks(5), () -> {
            mc.options.pauseOnLostFocus = false;
            checks.put("journey_ffmpeg", Footage.available());
            var acks = com.otectus.immersivebrewing.network.packet.WorkshopAckS2C.clientHandler;
            com.otectus.immersivebrewing.network.packet.WorkshopAckS2C.clientHandler = ack -> {
                if (JOURNEY.active()) journeyAcks[Math.max(0, Math.min(2, ack.outcome()))]++;
                acks.accept(ack);
            };
            server(mc, (level, player) -> {
                for (BlockPos p : List.of(kettle, mortar, alembic, watched)) level.setBlock(p.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
                level.setBlock(mortar, ModBlocks.APOTHECARY_MORTAR.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
                level.setBlock(kettle, ModBlocks.BREWERS_KETTLE.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
                level.setBlock(alembic, ModBlocks.ALEMBIC.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
                level.setBlock(watched, ModBlocks.BREWERS_KETTLE.get().defaultBlockState().setValue(StationBlock.FACING, Direction.SOUTH), 3);
                // A survival player, as a fresh player is: what is placed leaves the hand.
                player.setGameMode(GameType.SURVIVAL);
                player.removeAllEffects();
            });
        });
        ItemStack water = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER);
        List<ItemStack> brewing = List.of(water, water, water, new ItemStack(Items.NETHER_WART), new ItemStack(Items.SUGAR),
                new ItemStack(Items.BLAZE_POWDER), new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
        ItemStack strength = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.STRENGTH);
        journeySegment(mc, "mortar", mortar, com.otectus.immersivebrewing.workshop.WorkshopKind.MORTAR, List.of(new ItemStack(Items.SUGAR, 2)));
        journeySegment(mc, "first_batch", kettle, com.otectus.immersivebrewing.workshop.WorkshopKind.KETTLE, brewing);
        // The experienced batch: the same journey with every optional word off (handoff 15.3 item 2).
        add("journey_help_off", ticks(5), () -> {
            ClientConfig.GUIDANCE.set(ClientConfig.Guidance.MINIMAL);
            ClientConfig.SHOW_TUTORIAL.set(false);
            ClientConfig.PART_HINTS.set(false);
        });
        // The paddle stays on the kettle's rest from the first batch.
        journeySegment(mc, "experienced_batch", kettle, com.otectus.immersivebrewing.workshop.WorkshopKind.KETTLE, brewing.subList(0, 6));
        add("journey_help_restored", ticks(5), () -> {
            ClientConfig.GUIDANCE.set(ClientConfig.Guidance.AUTO);
            ClientConfig.SHOW_TUTORIAL.set(true);
            ClientConfig.PART_HINTS.set(true);
        });
        journeySegment(mc, "alembic", alembic, com.otectus.immersivebrewing.workshop.WorkshopKind.ALEMBIC,
                List.of(strength, strength, strength, new ItemStack(Items.BLAZE_POWDER), new ItemStack(Items.WATER_BUCKET)));

        // ---- The observer's view: a second brewer works a kettle while this client only watches from the world ----
        add("journey_observer_setup", ticks(10), () -> server(mc, (level, player) -> {
            player.setGameMode(GameType.CREATIVE);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            // Near and above, as a player standing beside a friend's kettle would look into it (no working view).
            player.connection.teleport(watched.getX() + 0.5, watched.getY() + 0.9, watched.getZ() + 2.4, 180F, 44F);
            BrewersKettleBlockEntity k = (BrewersKettleBlockEntity) level.getBlockEntity(watched);
            for (int i = 0; i < 3; i++) k.inventory().setStackInSlot(BrewersKettleBlockEntity.RACK + i, water.copy());
            k.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY, new ItemStack(Items.NETHER_WART));
            k.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY + 1, new ItemStack(Items.SUGAR));
            k.inventory().setStackInSlot(BrewersKettleBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER));
            k.inventory().setStackInSlot(BrewersKettleBlockEntity.PADDLE, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
        }));
        add("journey_observer_start", ticks(40), () -> {
            checks.put("journey_observer_recording", Footage.start(footageDir(), "journey_observer"));
            shot(mc, "journey_observer_before");
            server(mc, (level, player) -> observer = new ObserverBrewer(level, watched));
        });
        addLong("journey_observer_done", () -> {
            observe(mc, watched);
            ObserverBrewer o = observer;
            return o != null && o.done() && rackFinished(mc, watched) == 3;
        }, () -> {
            ObserverBrewer o = observer;
            checks.put("journey_observer_carries_tipped", o.carries());
            checks.put("journey_observer_refusals", o.refused());
            checks.put("journey_observer_saw_carried_objects", observerSawCarry);
            checks.put("journey_observer_saw_paddle_held", observerSawPaddle);
            checks.put("journey_observer_saw_liquid", observerSawLiquid);
            checks.put("journey_observer_saw_filled_bottles", rackFinished(mc, watched) == 3);
            checks.put("journey_observer_never_entered_view", !(mc.screen instanceof WorkshopScreen) && ClientWorkshop.focus() == null);
        }, 20 * 600);
        add("journey_observer_after", ticks(30), () -> {
            shot(mc, "journey_observer_filled");
            footage.add(Footage.stop());
            observer = null;
        });
        addLong("journey_footage", () -> footage.stream().allMatch(java.util.concurrent.CompletableFuture::isDone), () -> {
            List<Map<String, Object>> results = new ArrayList<>();
            for (var f : footage) results.add(f.join());
            checks.put("journey_footage", results);
            if (Footage.available()) checks.put("journey_footage_written", results.stream().allMatch(r -> Boolean.TRUE.equals(r.get("recorded"))));
        }, 20 * 300);
        // Documentation captures after all real-input segments and recordings have ended.
        for(String chapter:List.of("start","stations","recipes")) {
            add("documentation_notebook_"+chapter,ticks(2),()->{
                mc.setScreen(new NotebookScreen());
                checks.put("documentation_chapter_"+chapter,VisualChecks.notebookTab(mc.screen,chapter));
            });
            add("documentation_notebook_"+chapter+"_shot",ticks(2),()->shot(mc,"documentation_notebook_"+chapter));
        }
        add("documentation_notebook_close",ticks(2),()->mc.setScreen(null));
        add("documentation_drawer_fixture",ticks(2),()->server(mc,(level,player)->{
            var station=(BrewersKettleBlockEntity)level.getBlockEntity(kettle);
            for(int i=0;i<3;i++) station.inventory().setStackInSlot(BrewersKettleBlockEntity.RACK+i,water.copy());
            station.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY,new ItemStack(Items.NETHER_WART));
            station.inventory().setStackInSlot(BrewersKettleBlockEntity.TRAY+1,new ItemStack(Items.SUGAR));
            player.connection.teleport(kettle.getX()+.5,kettle.getY(),kettle.getZ()+3.5,180F,30F);
        }));
        add("documentation_drawer_open",ticks(6),()->openMenu(mc,kettle));
        add("documentation_drawer_shot",()->mc.screen instanceof KettleScreen,()->shot(mc,"documentation_kettle_menu"));
        add("documentation_plans_open",ticks(2),()->askPlanner(kettle));
        add("documentation_plans_shot",()->mc.screen instanceof KettlePlanScreen,()->shot(mc,"documentation_plans"));
        add("documentation_plans_close",ticks(2),()->mc.setScreen(null));
    }

    private static Path footageDir() {
        return Path.of(OUTPUT).getParent().resolve("footage");
    }

    /** What an observer's client has been sent about the watched kettle: carried objects, the paddle, the liquid. */
    private static void observe(Minecraft mc, BlockPos watched) {
        var snapshot = workshop(mc, watched);
        var held = snapshot.getList("held", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < held.size(); i++) {
            var h = held.getCompound(i);
            if (!"Brewer".equals(h.getString("name"))) continue;
            if (h.getBoolean("carry") && !observerSawCarry) {
                observerSawCarry = true;
                shot(mc, "journey_observer_carry");
            }
            if (h.getByte("part") == com.otectus.immersivebrewing.workshop.WorkshopParts.K_PADDLE && !observerSawPaddle) {
                observerSawPaddle = true;
                shot(mc, "journey_observer_stirring");
            }
        }
        if (snapshot.getCompound("kettle").contains("stage")) observerSawLiquid = true;
    }

    /**
     * One real-input segment: the fixture (what the player carries, where the player stands, facing the station), then
     * the journey itself through the window's input only, recorded uncut; the outcome is checked on the server after.
     */
    private static void journeySegment(Minecraft mc, String name, BlockPos at, com.otectus.immersivebrewing.workshop.WorkshopKind kind, List<ItemStack> hotbar) {
        add("journey_" + name + "_fixture", ticks(10), () -> server(mc, (level, player) -> {
            player.getInventory().clearContent();
            for (int i = 0; i < hotbar.size(); i++) player.getInventory().setItem(i, hotbar.get(i).copy());
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
            double eye = player.getEyeHeight();
            double dz = 3.2, dy = eye - 0.55;
            float pitch = (float) Math.toDegrees(Math.atan2(dy, dz - 0.5));
            player.connection.teleport(at.getX() + 0.5, at.getY(), at.getZ() + dz, 180F, pitch);
        }));
        add("journey_" + name + "_start", () -> mc.player != null && !mc.player.getInventory().getItem(0).isEmpty()
                && mc.player.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(at)) < 3.6 && mc.screen == null, () -> {
            journeyScreens.clear();
            java.util.Arrays.fill(journeyAcks, 0);
            checks.put("journey_" + name + "_recording", Footage.start(footageDir(), "journey_" + name));
            JOURNEY.begin(name, at, kind);
        });
        addLong("journey_" + name + "_done", JOURNEY::finished, () -> {
            Map<String, Object> report = JOURNEY.report();
            report.put("acks_accepted", journeyAcks[0]);
            report.put("acks_refused", journeyAcks[1]);
            report.put("acks_ignored", journeyAcks[2]);
            report.put("screens_other_than_the_working_view", new ArrayList<>(journeyScreens));
            checks.put("journey_" + name, report);
            checks.put("journey_" + name + "_every_part_pointed_at", JOURNEY.failures().isEmpty());
            checks.put("journey_" + name + "_no_menu_or_minigame", journeyScreens.isEmpty());
            checks.put("journey_" + name + "_camera_translated", Boolean.TRUE.equals(report.get("camera_moved")));
            footage.add(Footage.stop());
            JOURNEY.end();
        }, 20 * 600);
        add("journey_" + name + "_outcome", ticks(10), () -> server(mc, (level, player) -> {
            var inv = player.getInventory();
            switch (kind) {
                case KETTLE -> {
                    int graded = 0;
                    for (int i = 0; i < inv.getContainerSize(); i++) {
                        ItemStack s = inv.getItem(i);
                        if (PotionUtils.getPotion(s) == Potions.SWIFTNESS && BrewingMetadata.read(s).isPresent()) graded += s.getCount();
                    }
                    checks.put("journey_" + name + "_three_swiftness_in_hand", graded == 3);
                    var result = ((BrewersKettleBlockEntity) level.getBlockEntity(at)).lastResult();
                    checks.put("journey_" + name + "_quality", result == null ? -1 : result.quality());
                    checks.put("journey_" + name + "_tip", result == null ? "" : result.tipKey());
                }
                case MORTAR -> {
                    int kits = 0;
                    for (int i = 0; i < inv.getContainerSize(); i++) if (KitData.read(inv.getItem(i)).isPresent()) kits += inv.getItem(i).getCount();
                    checks.put("journey_" + name + "_kits_in_hand", kits);
                    checks.put("journey_" + name + "_prepared", kits > 0);
                }
                case ALEMBIC -> {
                    int purified = 0;
                    for (int i = 0; i < inv.getContainerSize(); i++) {
                        ItemStack s = inv.getItem(i);
                        if (s.is(Items.POTION) && PotionUtils.getPotion(s) == Potions.STRENGTH && BrewingMetadata.read(s).isPresent()) purified += s.getCount();
                    }
                    checks.put("journey_" + name + "_purified_in_hand", purified);
                    checks.put("journey_" + name + "_purified", purified == 2);
                    var result = ((AlembicBlockEntity) level.getBlockEntity(at)).lastResult();
                    checks.put("journey_" + name + "_quality", result == null ? -1 : result.quality());
                }
                default -> { }
            }
        }));
    }

    private static void denseMatrix(Minecraft mc) {
        add("dense_instrumentation", ticks(1), () -> {
            var visualHandler = com.otectus.immersivebrewing.network.packet.StationVisualS2C.clientHandler;
            com.otectus.immersivebrewing.network.packet.StationVisualS2C.clientHandler = packet -> {
                if (denseMeasuring()) {
                    var buffer = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
                    try { packet.encode(buffer); denseBytes += buffer.readableBytes(); } finally { buffer.release(); }
                }
                visualHandler.accept(packet);
            };
            checks.put("dense_jvm", System.getProperty("java.vm.name") + " " + System.getProperty("java.version"));
            checks.put("dense_os", System.getProperty("os.name") + " " + System.getProperty("os.arch"));
            checks.put("dense_cpu", com.mojang.blaze3d.platform.GlUtil.getCpuInfo());
            checks.put("dense_gpu", org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER));
            checks.put("dense_driver", org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_VERSION));
            checks.put("dense_heap_max_bytes", Runtime.getRuntime().maxMemory());
            checks.put("dense_graphics", mc.options.graphicsMode().get().toString());
            checks.put("dense_particles", mc.options.particles().get().toString());
            checks.put("dense_view_distance", mc.options.renderDistance().get());
            checks.put("dense_resource_packs", mc.getResourcePackRepository().getSelectedIds());
            checks.put("dense_palette",ClientConfig.get(ClientConfig.PALETTE).name());
            checks.put("dense_fps_limit", mc.options.framerateLimit().get());
            // A recorded setting, not a check (a boolean here would count as a failed check whenever vsync is off).
            checks.put("dense_vsync", mc.options.enableVsync().get() ? "on" : "off");
            checks.put("dense_frame_note", "Frame interval includes frame cap and GPU wait; level CPU sample is AFTER_SKY to AFTER_LEVEL. Visual bytes exclude transport/full BE baselines; allocations are render thread only. Integrated-server tick includes all loaded work.");
        });
        for (int count : new int[] {0, 1, 8, 32, -128}) {
            String name = count < 0 ? "racks_128" : "kettles_" + count;
            add("dense_setup_" + name, ticks(5), () -> server(mc, (level, player) -> {
                int actual = count < 0 ? StationGallery.denseRacks(level, base, -count) : StationGallery.denseKettles(level, base, count);
                checks.put("dense_" + name + "_configured", actual);
                BlockPos arena = StationGallery.denseBase;
                player.getAbilities().flying = true; player.onUpdateAbilities();
                player.connection.teleport(arena.getX()+7.5, arena.getY()+6, arena.getZ()+12, 180, 22);
            }));
            add("dense_warmup_" + name, ticks(200), () -> shot(mc, "dense_" + name));
            add("dense_sample_start_" + name, ticks(1), () -> {
                DENSE_FRAMES.clear(); DENSE_INTERVALS.clear(); DENSE_SERVER.clear(); previousDenseFrame = 0;
                denseBytes = 0; denseParticles = denseEmissions = denseVoices = denseCache = 0;
                StationGallery.denseWorkingMin = Integer.MAX_VALUE; StationGallery.denseWorkingMax = 0;
                allocationStart = ALLOCATIONS.isThreadAllocatedMemorySupported() ? ALLOCATIONS.getThreadAllocatedBytes(Thread.currentThread().getId()) : -1;
                denseUntilMillis = Util.getMillis()+60_000L;
            });
            add("dense_sample_" + name, () -> Util.getMillis() >= denseUntilMillis, () -> {
                denseUntilMillis = Long.MAX_VALUE;
                String key = "dense_" + name + "_";
                checks.put(key+"samples", DENSE_FRAMES.samples());
                checks.put(key+"frame_p50_ms", DENSE_INTERVALS.medianMs());
                checks.put(key+"frame_p95_ms", DENSE_INTERVALS.p95Ms());
                checks.put(key+"frame_p99_ms", DENSE_INTERVALS.p99Ms());
                checks.put(key+"level_cpu_p50_ms", DENSE_FRAMES.medianMs());
                checks.put(key+"level_cpu_p95_ms", DENSE_FRAMES.p95Ms());
                checks.put(key+"level_cpu_p99_ms", DENSE_FRAMES.p99Ms());
                checks.put(key+"server_tick_p50_ms", DENSE_SERVER.medianMs());
                checks.put(key+"server_tick_p95_ms", DENSE_SERVER.p95Ms());
                checks.put(key+"server_tick_p99_ms", DENSE_SERVER.p99Ms());
                checks.put(key+"working_min", StationGallery.denseWorkingMin == Integer.MAX_VALUE ? 0 : StationGallery.denseWorkingMin);
                checks.put(key+"working_max", StationGallery.denseWorkingMax);
                checks.put(key+"restarts", StationGallery.denseRestarts);
                checks.put(key+"particles_live_max", denseParticles);
                checks.put(key+"particles_per_second_max", denseEmissions);
                checks.put(key+"loop_voices_max", denseVoices);
                checks.put(key+"visual_cache_max", denseCache);
                checks.put(key+"visual_payload_bytes", denseBytes);
                checks.put(key+"render_thread_allocated_bytes", allocationStart < 0 ? -1 : ALLOCATIONS.getThreadAllocatedBytes(Thread.currentThread().getId()) - allocationStart);
                checks.put(key+"window", mc.getWindow().getWidth()+"x"+mc.getWindow().getHeight());
                checks.put(key+"gui_scale", mc.getWindow().getGuiScale());
                checks.put(key+"camera", mc.player.position().toString());
                checks.put(key+"measured", DENSE_FRAMES.samples() > 100 && (count <= 0 || StationGallery.denseWorkingMax == count));
            });
        }
        add("dense_cleanup", ticks(1), () -> server(mc, (level, player) -> StationGallery.clearDense(level)));
    }


    private static int probes;

    /** A marker block placed on the server must reach the client within half a second (chunk change broadcast). */
    private static void probe(Minecraft mc, String name) {
        int n = probes++;
        BlockPos[] at = new BlockPos[1];
        add("probe_set_" + name, ticks(2), () -> server(mc, (level, player) -> {
            at[0] = base.offset(-6 + n, 4, -2);
            level.setBlock(at[0], net.minecraft.world.level.block.Blocks.GLASS.defaultBlockState(), 3);
        }));
        add("probe_get_" + name, () -> at[0] != null && (mc.level.getBlockState(at[0]).is(net.minecraft.world.level.block.Blocks.GLASS) || stepTicks >= 20), () -> {
            checks.put("block_sync_" + name, at[0] != null && mc.level.getBlockState(at[0]).is(net.minecraft.world.level.block.Blocks.GLASS));
            server(mc, (level, player) -> level.setBlock(at[0], net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3));
        });
    }

    private static boolean buttonReady(Minecraft mc, String key, Object... args) {
        String label = Component.translatable(key, args).getString();
        return mc.screen != null && mc.screen.children().stream().anyMatch(child -> child instanceof net.minecraft.client.gui.components.Button b
                && b.visible && b.active && b.getMessage().getString().equals(label));
    }

    /** New actions run through their actual menus and packets, with exact inventory state checked by the server. */
    private static void workflow110(Minecraft mc) {
        add("finishing_setup", ticks(2), () -> server(mc, (level, player) -> {
            player.connection.teleport(base.getX() + .5, base.getY(), base.getZ() + 3.5, 180, 30);
            player.getInventory().clearContent();
            var kettle = (BrewersKettleBlockEntity) level.getBlockEntity(kettlePos());
            for (int i = 0; i < kettle.inventory().getSlots(); i++) kettle.inventory().setStackInSlot(i, ItemStack.EMPTY);
            ItemStack potion = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.SWIFTNESS);
            BrewingMetadata.write(potion, BrewingMetadata.brewed(100, 100, 100, 110L, player.getUUID(), "Smoke"));
            potion.getOrCreateTag().putString("fixture_foreign", "preserve");
            for (int i = 0; i < 3; i++) kettle.inventory().setStackInSlot(i, potion.copy());
            player.getInventory().setItem(10, new ItemStack(Items.GUNPOWDER));
            player.getInventory().setItem(11, new ItemStack(Items.BLAZE_POWDER));
        }));
        add("finishing_menu", ticks(10), () -> openMenu(mc, kettlePos()));
        add("finishing_query", () -> mc.screen instanceof KettleScreen, () -> {
            com.otectus.immersivebrewing.client.ClientPacketHandler.plannerAsked();
            sendSmokeCatalogQuery(kettlePos(), 20, "minecraft:splash_potion", 0, 3);
        });
        // The compact layout (GUI 427x320 and smaller) shows Prepare and Finish only on the route page.
        add("finishing_route", () -> mc.screen instanceof KettlePlanScreen p && p.plans().request() == 20 && !p.plans().entries().isEmpty(), () -> {
            if (mc.screen.width < 480 || mc.screen.height < 300) VisualChecks.click(mc.screen, "screen.immersive_brewing.plan.show_route");
        });
        add("finishing_prepare", () -> buttonReady(mc, "staging.immersive_brewing.prepare"), () ->
                checks.put("prepare_button", VisualChecks.click(mc.screen, "staging.immersive_brewing.prepare")));
        add("finishing_start", () -> buttonReady(mc, "finishing.immersive_brewing.finish"), () ->
                checks.put("finish_button", VisualChecks.click(mc.screen, "finishing.immersive_brewing.finish")));
        add("finishing_view", () -> mc.screen instanceof WorkshopScreen && workshop(mc, kettlePos()).contains("finishing"), () -> {
            checks.put("finishing_opens_fitting", true);
            WORKSHOP.enable();
        });
        add("finishing_closed", () -> workshop(mc, kettlePos()).getCompound("finishing").getBoolean("closed"), () -> {
            WORKSHOP.disable();
            shot(mc, "finishing_progress");
            mc.screen.onClose();
        });
        add("finishing_menu", ticks(5), () -> openMenu(mc, kettlePos()));
        add("finishing_seal", () -> mc.screen instanceof KettleScreen && buttonReady(mc, "screen.immersive_brewing.seal"),
                () -> checks.put("finish_seal_button", VisualChecks.click(mc.screen, "screen.immersive_brewing.seal")));
        add("finishing_resume", () -> view(mc, kettlePos()).view().state() == JobState.SEALED && buttonReady(mc, "screen.immersive_brewing.resume"),
                () -> checks.put("finish_resume_button", VisualChecks.click(mc.screen, "screen.immersive_brewing.resume")));
        add("finishing_done", () -> view(mc, kettlePos()).view().state() == null, () -> server(mc, (level, player) -> {
            var kettle = (BrewersKettleBlockEntity) level.getBlockEntity(kettlePos());
            boolean exact = true;
            for (int i = 0; i < 3; i++) {
                ItemStack out = kettle.inventory().getStackInSlot(i);
                exact &= out.is(Items.SPLASH_POTION) && BrewingMetadata.read(out).orElseThrow().quality() == 100
                        && out.getTag().getString("fixture_foreign").equals("preserve");
            }
            checks.put("finish_exact_outputs", exact);
        }));
        add("finishing_collect_menu", () -> checks.containsKey("finish_exact_outputs"), () -> {
            if (mc.screen != null) mc.screen.onClose();
            openMenu(mc, kettlePos());
        });
        add("finishing_collect", () -> mc.screen instanceof KettleScreen && buttonReady(mc, "screen.immersive_brewing.collect_short"), () ->
                checks.put("collect_button", VisualChecks.click(mc.screen, "screen.immersive_brewing.collect_short")));
        add("finishing_close", ticks(5), () -> mc.setScreen(null));
        rack110(mc);
    }

    /**
     * The rack's working view through whichever host the run asked for: open it with an empty hand, take one bottle and put
     * it back through the real intents, with exact counts on the server, then close it and check the camera and HUD came back.
     */
    private static void rackWorkingView(Minecraft mc, BlockPos pos) {
        int slot = 1;
        add("rack_view_setup", ticks(2), () -> server(mc, (level, player) -> {
            player.getInventory().selected = 0;
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.connection.teleport(pos.getX() + .5, pos.getY(), pos.getZ() + 2.5, 180, 20);
        }));
        add("rack_view_open", ticks(5), () -> use(mc, pos));
        addCameraCheck("rack", pos);
        add("rack_view_take", ticks(5), () -> ClientWorkshop.send(com.otectus.immersivebrewing.workshop.WorkshopParts.R_POSITION + slot,
                com.otectus.immersivebrewing.workshop.WorkshopAction.TAKE, 0, false));
        add("rack_view_taken", ticks(10), () -> server(mc, (level, player) -> {
            var rack = (com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity) level.getBlockEntity(pos);
            checks.put("rack_view_take_exact", rack.inventory().getStackInSlot(slot).isEmpty() && player.getMainHandItem().getCount() == 1
                    && PotionUtils.getPotion(player.getMainHandItem()) == Potions.STRENGTH);
        }));
        add("rack_view_place", () -> checks.containsKey("rack_view_take_exact"), () -> ClientWorkshop.send(
                com.otectus.immersivebrewing.workshop.WorkshopParts.R_POSITION + slot, com.otectus.immersivebrewing.workshop.WorkshopAction.INSERT, 0, false));
        add("rack_view_placed", ticks(10), () -> server(mc, (level, player) -> {
            var rack = (com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity) level.getBlockEntity(pos);
            int bottles = 0;
            for (int i = 0; i < 6; i++) bottles += rack.inventory().getStackInSlot(i).getCount();
            checks.put("rack_view_place_exact", PotionUtils.getPotion(rack.inventory().getStackInSlot(slot)) == Potions.STRENGTH
                    && player.getMainHandItem().isEmpty() && bottles == 6);
        }));
        add("rack_view_close", () -> checks.containsKey("rack_view_place_exact"), () -> {
            if (mc.screen != null) mc.screen.onClose();
        });
        // The close-up camera glides back on real time after the view closes, so it is checked once the glide has had time.
        add("rack_view_closed", () -> ClientWorkshop.focus() == null
                && (!com.otectus.immersivebrewing.client.workshop.WorkshopCamera.active() || stepTicks > 100), () -> {
            checks.put("rack_view_hud_restored", !mc.options.hideGui);
            checks.put("rack_view_camera_returned", !com.otectus.immersivebrewing.client.workshop.WorkshopCamera.active());
            server(mc, (level, player) -> player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.BATCH_CARRIER.get())));
        });
    }

    /**
     * The gallery's reclaiming Alembic is still running, or has finished with exactly what three Awkward potions reclaim to
     * (one spent salt and the three bottles); records which state was seen.
     */
    private static boolean reclaimRunningOrExact(Minecraft mc, String when) {
        var still = view(mc, StationGallery.at(4));
        if (still != null && still.view().state() == JobState.RUNNING) {
            checks.put("reclaim_state_" + when, "running");
            return true;
        }
        int salt = 0, bottles = 0;
        if (still instanceof AlembicBlockEntity alembic) {
            for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE; i++) {
                ItemStack s = alembic.inventory().getStackInSlot(AlembicBlockEntity.OUTPUT + i);
                if (s.is(ModItems.SPENT_ALCHEMICAL_SALT.get())) salt += s.getCount();
                if (s.is(Items.GLASS_BOTTLE)) bottles += s.getCount();
            }
        }
        boolean exact = still != null && still.view().state() == null && salt == 1 && bottles == 3;
        checks.put("reclaim_state_" + when, exact ? "finished with exact outputs" : "state " + (still == null ? "none" : still.view().state())
                + ", salt " + salt + ", bottles " + bottles);
        return exact;
    }

    /** Records that the camera settled on the station. */
    private static void addCameraCheck(String station, BlockPos pos) {
        add(station + "_camera", () -> com.otectus.immersivebrewing.client.workshop.WorkshopCamera.settled() || stepTicks > 100, () -> {
            checks.put("camera_settled_" + station, com.otectus.immersivebrewing.client.workshop.WorkshopCamera.settled());
            checks.put("camera_at_" + station, pos.equals(ClientWorkshop.focus()));
        });
    }

    /** Every loaded mod with its version and file (smoketest-result.json). */
    static List<Map<String, String>> modInventory() {
        List<Map<String, String>> out = new ArrayList<>();
        for (var info : net.minecraftforge.fml.ModList.get().getMods()) {
            Map<String, String> mod = new LinkedHashMap<>();
            mod.put("modId", info.getModId());
            mod.put("version", info.getVersion().toString());
            mod.put("file", info.getOwningFile().getFile().getFilePath().getFileName().toString());
            out.add(mod);
        }
        return out;
    }

    private static void rack110(Minecraft mc) {
        BlockPos pos = base.offset(4, 0, 0);
        add("rack_setup", ticks(3), () -> {
            String label = Component.translatable("smoketest.immersive_brewing.loadout").getString();
            server(mc, (level, player) -> {
                level.setBlockAndUpdate(pos, ModBlocks.APOTHECARY_RACK.get().defaultBlockState());
                var rack = (com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity) level.getBlockEntity(pos);
                var potions = List.of(Potions.SWIFTNESS, Potions.STRENGTH, Potions.FIRE_RESISTANCE, Potions.NIGHT_VISION, Potions.WATER_BREATHING, Potions.SLOW_FALLING);
                for (int i = 0; i < 6; i++) {
                    ItemStack bottle = PotionUtils.setPotion(new ItemStack(i % 2 == 0 ? Items.POTION : Items.SPLASH_POTION), potions.get(i));
                    BrewingMetadata.write(bottle, BrewingMetadata.brewed(80, 80, 80, 110L + i, player.getUUID(), "Smoke"));
                    rack.inventory().setStackInSlot(i, bottle);
                }
                rack.setLabel(0, label);
                player.getInventory().selected = 0;
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.BATCH_CARRIER.get()));
                player.connection.teleport(pos.getX() + .5, pos.getY(), pos.getZ() + 2.5, 180, 20);
            });
        });
        add("rack_world", ticks(15), () -> shot(mc, "apothecary_rack_world"));
        rackWorkingView(mc, pos);
        add("rack_open", ticks(2), () -> openMenu(mc, pos));
        add("rack_menu", () -> mc.screen instanceof com.otectus.immersivebrewing.client.screen.ApothecaryRackScreen,
                () -> shot(mc, "apothecary_rack_menu"));
        add("rack_pack", () -> buttonReady(mc, "screen.immersive_brewing.rack.confirm_pack", 6),
                () -> checks.put("rack_pack_button", VisualChecks.click(mc.screen, "screen.immersive_brewing.rack.confirm_pack", 6)));
        add("rack_packed", ticks(8), () -> server(mc, (level, player) -> {
            checks.put("rack_packed_six", com.otectus.immersivebrewing.item.CarrierContents.count(player.getMainHandItem()) == 6);
        }));
        add("rack_close", () -> checks.containsKey("rack_packed_six"), () -> mc.setScreen(null));
        add("carrier_open_110", ticks(3), () -> server(mc, (level, player) -> ModItems.BATCH_CARRIER.get().use(level, player, InteractionHand.MAIN_HAND)));
        add("carrier_selected_110", () -> mc.screen instanceof com.otectus.immersivebrewing.client.screen.BatchCarrierScreen, () -> {
            var buttons = mc.screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
                    .map(net.minecraft.client.gui.components.Button.class::cast).toList();
            mc.screen.setFocused(buttons.get(2));
            mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
        });
        add("carrier_shot_110", ticks(5), () -> shot(mc, "batch_carrier_selected"));
        add("carrier_close_110", ticks(2), () -> mc.screen.onClose());
        add("carrier_equip_110", ticks(3), () -> ModNetwork.sendToServer(new com.otectus.immersivebrewing.network.packet.EquipCarrierSelectedC2S(InteractionHand.MAIN_HAND)));
        add("carrier_equipped_110", ticks(8), () -> server(mc, (level, player) -> {
            checks.put("carrier_equips_without_drinking", player.getMainHandItem().is(Items.POTION)
                    && PotionUtils.getPotion(player.getMainHandItem()) == Potions.FIRE_RESISTANCE
                    && !player.hasEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE));
            player.getMainHandItem().getOrCreateTag().putBoolean("IBSmokeDrink", true);
        }));
        add("drink_real_start", () -> mc.player.getMainHandItem().hasTag()
                && mc.player.getMainHandItem().getTag().getBoolean("IBSmokeDrink"), () -> {
            mc.options.keyUse.setDown(true);
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            int expected = PotionContentsService.effectiveUseTicks(mc.player.getMainHandItem(), 24);
            checks.put("drink_animation_composes_modifier", com.otectus.immersivebrewing.client.ClientDrinkTiming
                    .duration(mc.player.getMainHandItem()) == expected);
            checks.put("drink_expected_ticks", expected);
        });
        add("drink_real_animation", ticks(8), () -> shot(mc, "composed_drinking_animation"));
        add("drink_real_finish", () -> mc.player.hasEffect(MobEffects.FIRE_RESISTANCE), () -> {
            mc.options.keyUse.setDown(false);
            checks.put("drink_real_use_completed", true);
            checks.put("drink_server_composes_modifier", DrinkTimingFixture.serverDuration == (Integer) checks.get("drink_expected_ticks"));
        });
    }

    /** Every page and JEI at 320x240, in each shipped language. */
    private static void visualMatrix(Minecraft mc) {
        add("material_reference_setup",ticks(2),()->{
            if(mc.screen!=null) mc.screen.onClose();
            server(mc,(level,player)->{
                BlockPos origin=StationGallery.materialReference(level,base);
                level.setDayTime(6000);player.removeAllEffects();player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
                player.connection.teleport(origin.getX()+.5,origin.getY()+2,origin.getZ()+7.5,180F,23F);
            });
        });
        add("material_reference_day",ticks(30),()->shot(mc,"material_reference_day"));
        add("material_reference_night_time",ticks(2),()->server(mc,(level,player)->level.setDayTime(18000)));
        add("material_reference_night",ticks(20),()->shot(mc,"material_reference_night"));
        // Native close views make material density, vessel seams and the actual funnel mouths reviewable.
        for(int i=0;i<4;i++) {
            final int stationIndex=i;
            String detail=List.of("mortar","kettle","alembic","rack").get(i);
            add("material_detail_setup_"+detail,ticks(2),()->{
                mc.options.hideGui=true;
                server(mc,(level,player)->{
                    BlockPos at=base.offset(-3+stationIndex*2,0,-20);
                    level.setDayTime(6000);
                    player.connection.teleport(at.getX()+.5,at.getY()+.65,at.getZ()+2.4,180F,27F);
                });
            });
            add("material_detail_"+detail,ticks(16),()->shot(mc,"material_detail_"+detail));
        }
        add("material_reference_return",ticks(2),()->server(mc,(level,player)->{
            mc.execute(()->mc.options.hideGui=false);
            level.setDayTime(6000);player.connection.teleport(base.getX()+.5,base.getY(),base.getZ()+3.5,180F,30F);
        }));
        add("visual_favorite_seed",ticks(2),()->{
            var entry=reviewPlans.entries().stream().filter(e->!e.contextual()
                            &&e.key().serialize().length()<=com.otectus.immersivebrewing.guide.PlayerGuide.MAX_KEY)
                    .max(java.util.Comparator.comparingInt(e->e.steps().size())).orElseThrow();
            ModNetwork.sendToServer(new com.otectus.immersivebrewing.network.packet.NotebookPrefsC2S(
                    com.otectus.immersivebrewing.network.packet.NotebookPrefsC2S.Action.ADD_FAVORITE,entry.key().serialize(),entry.output(),0));
        });
        add("visual_favorite_ready",()->!com.otectus.immersivebrewing.client.ClientGuide.favorites().isEmpty(),()->checks.put("favorites_populated",true));
        // Actual GUI-scale changes exercise the rebuilt drawers and wrapped selected rows in one live client.
        for(int scale=1;scale<=4;scale++) {
            final int chosenScale=scale;
            String prefix="scale"+scale+"_";
            add(prefix+"resize",ticks(2),()->{
                mc.options.guiScale().set(chosenScale);mc.resizeDisplay();mc.setScreen(new NotebookScreen());
                checks.put(prefix+"actual_gui_scale",mc.getWindow().getGuiScale()==chosenScale);
            });
            add(prefix+"journal",ticks(3),()->{VisualChecks.notebookTab(mc.screen,"journal");shot(mc,prefix+"journal");});
            for(String station:List.of("mortar","kettle","alembic","rack")) {
                BlockPos at=station.equals("mortar")?mortarPos():station.equals("kettle")?kettlePos():station.equals("rack")?base.offset(4,0,0):alembicPos();
                add(prefix+station+"_open",ticks(3),()->{if(mc.screen!=null)mc.screen.onClose();openMenu(mc,at);});
                add(prefix+station+"_shot",()->switch(station) {
                    case "mortar" -> mc.screen instanceof com.otectus.immersivebrewing.client.screen.MortarScreen;
                    case "kettle" -> mc.screen instanceof KettleScreen;
                    case "alembic" -> mc.screen instanceof com.otectus.immersivebrewing.client.screen.AlembicScreen;
                    default -> mc.screen instanceof com.otectus.immersivebrewing.client.screen.ApothecaryRackScreen;
                },()->{
                    shot(mc,prefix+station+"_menu");
                    if(chosenScale==4&&station.equals("alembic")&&mc.screen instanceof com.otectus.immersivebrewing.client.screen.AlembicScreen alembicScreen) {
                        VisualChecks.alembicNarrowCheck(mc,alembicScreen,checks);
                    }
                });
            }
            add(prefix+"plans",ticks(3),()->{
                mc.setScreen(new KettlePlanScreen(null,reviewPlans));VisualChecks.longestPlan((KettlePlanScreen)mc.screen);
                if(mc.screen.width<480||mc.screen.height<300) VisualChecks.click(mc.screen,"screen.immersive_brewing.plan.show_route");
            });
            add(prefix+"plans_shot",ticks(3),()->{
                VisualChecks.selectedLongestPlan((KettlePlanScreen)mc.screen,checks,prefix+"plans");shot(mc,prefix+"plans");
                if(chosenScale==4&&mc.screen instanceof KettlePlanScreen planScreen) VisualChecks.planBoundaryResize(mc,planScreen,checks);
            });
        }
        for (String language : List.of("en_us", "es_es", "pt_br", "ru_ru", "zh_cn")) {
            add("language_" + language, ticks(2), () -> {
                mc.getLanguageManager().setSelected(language);
                mc.options.languageCode = language;
                languageReload = mc.reloadResourcePacks();
            });
            add("language_ready_" + language, () -> languageReload != null && languageReload.isDone() && mc.getOverlay() == null, () -> {
                languageReload.join();
                String label = Component.translatable("smoketest.immersive_brewing.loadout").getString();
                server(mc, (level, player) -> ((com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity)
                        level.getBlockEntity(base.offset(4, 0, 0))).setLabel(0, label));
            });
            for (String tab : List.of("start", "stations", "controls", "quality", "recovery", "recipes", "reagents", "compatibility", "favorites", "journal", "practice")) {
                add("notebook_" + language + "_" + tab, ticks(3), () -> {
                    mc.setScreen(new NotebookScreen());
                    checks.put("tab_" + language + "_" + tab, VisualChecks.notebookTab(mc.screen, tab));
                    if (tab.equals("recipes") || tab.equals("reagents")) mc.screen.children().stream()
                            .filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                            .map(net.minecraft.client.gui.components.EditBox.class::cast).forEach(box -> box.setValue(""));
                });
                add("notebook_shot_" + language + "_" + tab, ticks(3), () -> shot(mc, language + "_notebook_" + tab));
                if (tab.equals("recipes") || tab.equals("reagents")) {
                    add("notebook_empty_" + language + "_" + tab, ticks(2), () -> mc.screen.children().stream()
                            .filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                            .map(net.minecraft.client.gui.components.EditBox.class::cast).forEach(box -> box.setValue("zzzz_no_match")));
                    add("notebook_empty_shot_" + language + "_" + tab, ticks(3), () -> shot(mc, language + "_notebook_" + tab + "_empty"));
                }
            }
            add("notebook_scroll_" + language, ticks(2), () -> {
                VisualChecks.notebookTab(mc.screen, "start");
            });
            add("notebook_scroll_end_" + language, ticks(3), () -> VisualChecks.scrollEnd(mc.screen, "content", checks, language + "_notebook", true));
            add("notebook_bottom_" + language, ticks(3), () -> shot(mc, language + "_notebook_bottom"));
            add("label_" + language, ticks(2), () -> {
                ItemStack potion = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.LONG_FIRE_RESISTANCE);
                mc.setScreen(new com.otectus.immersivebrewing.client.screen.LabelScreen(potion, InteractionHand.MAIN_HAND));
                VisualChecks.resizeEdits(mc.screen, checks, language + "_label");
            });
            add("label_shot_" + language, ticks(3), () -> shot(mc, language + "_label"));
            add("result_" + language, ticks(2), () -> mc.setScreen(new ResultScreen(reviewResult)));
            add("result_shot_" + language, ticks(3), () -> shot(mc, language + "_result"));
            add("result_scroll_" + language, ticks(2), () -> VisualChecks.scrollEnd(mc.screen, "content", checks, language + "_result", false));
            add("result_bottom_" + language, ticks(3), () -> shot(mc, language + "_result_bottom"));
            add("plans_" + language, ticks(2), () -> {
                mc.setScreen(new KettlePlanScreen(null, reviewPlans));
                VisualChecks.longestPlan((KettlePlanScreen) mc.screen);
                // The compact layout keeps the route on its own page.
                if (mc.screen.width < 480 || mc.screen.height < 300) VisualChecks.click(mc.screen, "screen.immersive_brewing.plan.show_route");
            });
            add("plans_shot_" + language,ticks(3),()->{
                VisualChecks.selectedLongestPlan((KettlePlanScreen)mc.screen,checks,language);shot(mc,language+"_plans");
            });
            add("plans_scroll_" + language, ticks(2), () -> VisualChecks.scrollEnd(mc.screen, "detail", checks, language + "_plans", true));
            add("plans_bottom_" + language, ticks(3), () -> shot(mc, language + "_plans_bottom"));
            for (String station : List.of("mortar", "kettle", "alembic", "rack")) {
                BlockPos at = station.equals("mortar") ? mortarPos() : station.equals("kettle") ? kettlePos()
                        : station.equals("rack") ? base.offset(4, 0, 0) : alembicPos();
                add("workshop_place_" + language + "_" + station, ticks(3), () -> server(mc, (level, player) -> {
                    // An empty hand opens the working view (holding a carrier or a potion would use it on the station).
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    player.connection.teleport(base.getX() + 0.5, base.getY(), base.getZ() + 3.5, 180F, 30F);
                }));
                add("workshop_open_" + language + "_" + station, ticks(5), () -> use(mc, at));
                // After the camera has glided in, so the capture shows the close-up each language is read in.
                add("workshop_shot_" + language + "_" + station, () -> mc.screen instanceof WorkshopScreen
                                && com.otectus.immersivebrewing.client.workshop.WorkshopCamera.settled(),
                        () -> shot(mc, language + "_" + station + "_workshop"));
                add("workshop_close_" + language + "_" + station, ticks(2), () -> {
                    if (mc.screen != null) mc.screen.onClose();
                });
            }
            for (String station : List.of("mortar", "kettle", "alembic", "rack")) {
                add("station_open_" + language + "_" + station, ticks(3), () -> server(mc, (level, player) ->
                        player.connection.teleport(base.getX() + 0.5, base.getY(), base.getZ() + 3.5, 180F, 30F)));
                add("station_menu_" + language + "_" + station, ticks(3), () -> openMenu(mc,
                        station.equals("mortar") ? mortarPos() : station.equals("kettle") ? kettlePos()
                                : station.equals("rack") ? base.offset(4, 0, 0) : alembicPos()));
                add("station_shot_" + language + "_" + station, ticks(6), () -> shot(mc, language + "_" + station + "_menu"));
                add("station_close_" + language + "_" + station, ticks(2), () -> mc.setScreen(null));
            }
            add("carrier_setup_" + language, ticks(2), () -> {
                String label = Component.translatable("smoketest.immersive_brewing.loadout").getString();
                server(mc, (level, player) -> {
                    ItemStack carrier = new ItemStack(ModItems.BATCH_CARRIER.get());
                    CarrierContents.Meta meta = CarrierContents.meta(carrier);
                    CarrierContents.writeMeta(carrier, new CarrierContents.Meta(0, label, meta.labelColor(), meta.emblem(), false, meta.templates()));
                    CarrierContents.write(carrier, List.of(PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.SWIFTNESS)));
                    player.setItemInHand(InteractionHand.MAIN_HAND, carrier);
                });
            });
            // The client constructs the menu from its held stack; wait for inventory sync before opening it.
            add("carrier_open_" + language, () -> Component.translatable("smoketest.immersive_brewing.loadout").getString()
                    .equals(CarrierContents.meta(mc.player.getMainHandItem()).loadoutName()), () -> server(mc, (level, player) ->
                    ModItems.BATCH_CARRIER.get().use(level, player, InteractionHand.MAIN_HAND)));
            add("carrier_shot_" + language, () -> mc.screen instanceof com.otectus.immersivebrewing.client.screen.BatchCarrierScreen,
                    () -> {
                        String label = Component.translatable("smoketest.immersive_brewing.loadout").getString();
                        checks.put("carrier_label_localized_" + language, mc.screen.children().stream()
                                .filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                                .map(net.minecraft.client.gui.components.EditBox.class::cast).anyMatch(box -> box.getValue().equals(label)));
                        VisualChecks.carrierControls((com.otectus.immersivebrewing.client.screen.BatchCarrierScreen) mc.screen, checks, language);
                        shot(mc, language + "_carrier");
                    });
            add("carrier_close_" + language, ticks(2), () -> mc.setScreen(null));
            for (String category : List.of("brewing", "preparation", "distillation", "reclamation")) {
                add("jei_" + language + "_" + category, ticks(2), () -> VisualJeiPlugin.show(category));
                add("jei_shot_" + language + "_" + category, ticks(6), () -> {
                    if (language.equals("en_us")) {
                        checks.put("jei_count_positive_" + category,
                                com.otectus.immersivebrewing.client.compat.jei.JeiStatus.counts().getOrDefault(category, 0L) > 0L);
                    }
                    shot(mc, language + "_jei_" + category);
                });
                add("jei_close_" + language + "_" + category, ticks(2), () -> mc.setScreen(null));
            }
        }
        add("restore_language", ticks(2), () -> {
            mc.getLanguageManager().setSelected("en_us");
            mc.options.languageCode = "en_us";
            languageReload = mc.reloadResourcePacks();
        });
        add("restore_language_ready", () -> languageReload.isDone() && mc.getOverlay() == null, () -> languageReload.join());
    }

    static void add(String name, BooleanSupplier ready, Runnable action) {
        steps.add(new Step(name, ready, action, STEP_TIMEOUT));
    }

    /** A step that may wait longer than the usual two minutes (a whole real-input batch). */
    private static void addLong(String name, BooleanSupplier ready, Runnable action, int timeout) {
        steps.add(new Step(name, ready, action, timeout));
    }

    private static BooleanSupplier always() {
        return () -> true;
    }

    /** Ready after {@code n} ticks of waiting at this step. */
    static BooleanSupplier ticks(int n) {
        return () -> stepTicks >= n;
    }

    /** Whether this step has waited longer than {@code n} ticks (its check then records what is missing). */
    static boolean waited(int n) {
        return stepTicks > n;
    }

    private static StationBlockEntity view(Minecraft mc, BlockPos pos) {
        return mc.level.getBlockEntity(pos) instanceof StationBlockEntity be ? be : null;
    }

    /** An ordinary right-click on the station's top with whatever is in hand (the real use path). */
    static void use(Minecraft mc, BlockPos pos) {
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos).add(0, 0.45, 0), Direction.UP, pos, false));
    }

    /** The synced workshop snapshot of a station (empty when there is none). */
    static net.minecraft.nbt.CompoundTag workshop(Minecraft mc, BlockPos pos) {
        StationBlockEntity be = view(mc, pos);
        return be == null ? new net.minecraft.nbt.CompoundTag() : be.workshopView();
    }

    private static int stage(Minecraft mc, BlockPos pos) {
        var k = workshop(mc, pos).getCompound("kettle");
        return k.contains("stage") ? k.getByte("stage") : -1;
    }

    @org.jetbrains.annotations.Nullable
    private static Object tutorialPrompt(Minecraft mc) {
        if (!(mc.screen instanceof WorkshopScreen screen) || ClientWorkshop.kind() == null) return null;
        var be = mc.level.getBlockEntity(screen.pos());
        return be == null ? null : com.otectus.immersivebrewing.client.workshop.WorkshopTutorial.prompt(
                com.otectus.immersivebrewing.client.workshop.WorkshopTargets.view(be, ClientWorkshop.kind()), ClientWorkshop.hand());
    }

    private static int kitsOnShelf(Minecraft mc) {
        if (!(mc.level.getBlockEntity(mortarPos()) instanceof ApothecaryMortarBlockEntity mortar)) return 0;
        int n = 0;
        for (int i = 0; i < ApothecaryMortarBlockEntity.OUTPUT_SIZE; i++) n += mortar.inventory().getStackInSlot(ApothecaryMortarBlockEntity.OUTPUT + i).getCount();
        return n;
    }

    private static int kitExtraction(Minecraft mc) {
        if (!(mc.level.getBlockEntity(mortarPos()) instanceof ApothecaryMortarBlockEntity mortar)) return -1;
        for (int i = 0; i < ApothecaryMortarBlockEntity.OUTPUT_SIZE; i++) {
            var kit = KitData.read(mortar.inventory().getStackInSlot(ApothecaryMortarBlockEntity.OUTPUT + i));
            if (kit.isPresent()) return kit.get().extraction();
        }
        return -1;
    }

    private static int rackFinished(Minecraft mc, BlockPos pos) {
        if (!(mc.level.getBlockEntity(pos) instanceof BrewersKettleBlockEntity kettle)) return 0;
        int n = 0;
        for (int i = 0; i < BrewersKettleBlockEntity.RACK_SIZE; i++) {
            ItemStack s = kettle.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + i);
            if (s.is(Items.POTION) && BrewingMetadata.read(s).isPresent()) n++;
        }
        return n;
    }

    private static int outputs(Minecraft mc, BlockPos pos) {
        if (!(mc.level.getBlockEntity(pos) instanceof AlembicBlockEntity alembic)) return 0;
        int n = 0;
        for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE; i++) n += alembic.inventory().getStackInSlot(AlembicBlockEntity.OUTPUT + i).getCount();
        return n;
    }

    /** Every item the player and the main stations own, and their jobs (practice must leave all of it unchanged). */
    private static String ownership(ServerLevel level, ServerPlayer player) {
        StringBuilder out = new StringBuilder();
        for (BlockPos pos : List.of(mortarPos(), kettlePos(), alembicPos())) {
            if (!(level.getBlockEntity(pos) instanceof StationBlockEntity station)) continue;
            for (int i = 0; i < station.inventory().getSlots(); i++) out.append(station.inventory().getStackInSlot(i).save(new net.minecraft.nbt.CompoundTag())).append('|');
            out.append(station.ledger() == null ? "no-job" : station.ledger().jobId().toString()).append(';').append(station.fuelCharges()).append('\n');
        }
        for (int i = 0; i < 36; i++) out.append(player.getInventory().getItem(i).save(new net.minecraft.nbt.CompoundTag())).append('|');
        out.append(player.totalExperience).append('|').append(com.otectus.immersivebrewing.guide.PlayerGuide.data(player).getList("history", 10).size());
        return out.toString();
    }

    private static int[] windowSize() {
        if (WINDOW != null) {
            String[] parts = WINDOW.toLowerCase(java.util.Locale.ROOT).split("x");
            if (parts.length == 2) return new int[] {Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim())};
        }
        return new int[] {1280, 960};
    }

    /** The bot's frames go straight into the session, except in the keyboard trial, where the keys carry them. */
    private static void scripted(java.util.function.ToIntFunction<com.otectus.immersivebrewing.session.SimHandle> bot) {
        ClientSession.scriptedInput = KEYBOARD ? null : bot;
    }

    private static void applyVariant(Minecraft mc) {
        // The desktop may take the window's focus during a run: the pause menu would then pause the integrated server
        // under a waiting step. Never pause on focus loss in a smoke run (the working view still drops held input).
        mc.options.pauseOnLostFocus = false;
        boolean accessible = "accessible".equals(VARIANT);
        com.otectus.immersivebrewing.config.ClientConfig.PALETTE.set("colorblind".equals(VARIANT)
                ? com.otectus.immersivebrewing.config.ClientConfig.Palette.COLORBLIND_SAFE
                : accessible ? com.otectus.immersivebrewing.config.ClientConfig.Palette.HIGH_CONTRAST
                : com.otectus.immersivebrewing.config.ClientConfig.Palette.STANDARD);
        com.otectus.immersivebrewing.config.ClientConfig.REDUCED_MOTION.set(accessible);
        com.otectus.immersivebrewing.config.ClientConfig.NUMERIC_DISPLAY.set(accessible);
        com.otectus.immersivebrewing.config.ClientConfig.LARGE_MARKERS.set(accessible);
        com.otectus.immersivebrewing.config.ClientConfig.SHOW_TUTORIAL.set(true);
        com.otectus.immersivebrewing.config.ClientConfig.REQUEST_ASSIST.set(false);
        com.otectus.immersivebrewing.config.ClientConfig.TOGGLE_STIR.set(false);
        com.otectus.immersivebrewing.config.ClientConfig.TOGGLE_PRESSURE.set(false);
        com.otectus.immersivebrewing.config.ClientConfig.REDUCED_INPUT.set(accessible);
        // Hands-on options start from their defaults each run (the tutorial stage persists in the client config).
        com.otectus.immersivebrewing.config.ClientConfig.TUTORIAL_STAGE.set(0);
        com.otectus.immersivebrewing.config.ClientConfig.CAMERA_MODE.set(com.otectus.immersivebrewing.config.ClientConfig.CameraMode.FOCUS);
        // The keyboard-only run also covers the eye-position camera (handoff 15.3 item 7); every other run the default.
        com.otectus.immersivebrewing.config.ClientConfig.CAMERA_STYLE.set(EYE ? com.otectus.immersivebrewing.config.ClientConfig.CameraStyle.EYE
                : com.otectus.immersivebrewing.config.ClientConfig.CameraStyle.AUTO);
        com.otectus.immersivebrewing.config.ClientConfig.GUIDANCE.set(com.otectus.immersivebrewing.config.ClientConfig.Guidance.AUTO);
        com.otectus.immersivebrewing.config.ClientConfig.HANDS.set(com.otectus.immersivebrewing.config.ClientConfig.HandStyle.ARMS);
        com.otectus.immersivebrewing.config.ClientConfig.ARM_OPACITY.set(.45);
        com.otectus.immersivebrewing.config.ClientConfig.HOLD_TO_GRAB.set(false);
        com.otectus.immersivebrewing.config.ClientConfig.MIRROR_TOOLS.set(false);
        com.otectus.immersivebrewing.config.ClientConfig.PART_HINTS.set(true);
        // Written through, so a config-file reload (the previous run saved its tutorial progress) can not undo the reset.
        com.otectus.immersivebrewing.config.ClientConfig.SPEC.save();
        mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(accessible ? 0.0 : 1.0);
        checks.put("variant", VARIANT == null ? "default" : VARIANT);
    }

    /** Closes a game screen's tutorial overlay through the real key binding, if it is showing. */
    private static void closeHelp(Minecraft mc) {
        if (!(mc.screen instanceof GameScreen screen) || !screen.helpShowing()) return;
        var key = com.otectus.immersivebrewing.client.Keys.HELP.getKey();
        screen.keyPressed(key.getValue(), 0, 0);
        screen.keyReleased(key.getValue(), 0, 0);
        checks.put("help_closed_" + screen.game().name().toLowerCase(java.util.Locale.ROOT), !screen.helpShowing());
    }

    static int smokeMenuId(BlockPos pos) {
        var player = Minecraft.getInstance().player;
        if (player != null && player.containerMenu instanceof com.otectus.immersivebrewing.menu.StationMenu sm && sm.pos().equals(pos)) {
            return sm.containerId;
        }
        return com.otectus.immersivebrewing.menu.StationMenu.FOCUS_MENU_ID;
    }

    static int smokeFocusEpoch(int menuId) {
        return menuId >= 0 ? 0 : com.otectus.immersivebrewing.client.workshop.ClientWorkshop.epoch();
    }

    static void sendSmokeCatalogQuery(BlockPos pos, int request, String text, int flags, int servings) {
        int menuId = smokeMenuId(pos);
        int focusEpoch = smokeFocusEpoch(menuId);
        ModNetwork.sendToServer(new com.otectus.immersivebrewing.network.packet.CatalogQueryC2S(
                pos, com.otectus.immersivebrewing.client.ClientPacketHandler.committedSyncEpoch(),
                menuId, focusEpoch, request, text, List.of(), flags, 0, false, servings));
    }

    static void sendSmokeStartBrew(BlockPos pos, PlanListS2C plans, com.otectus.immersivebrewing.recipe.PlanKey key) {
        int menuId = plans.menuId() >= 0 ? plans.menuId() : smokeMenuId(pos);
        int focusEpoch = menuId >= 0 ? 0 : (plans.focusEpoch() > 0 ? plans.focusEpoch() : smokeFocusEpoch(menuId));
        ModNetwork.sendToServer(new StartBrewC2S(
                pos, com.otectus.immersivebrewing.client.ClientPacketHandler.committedSyncEpoch(),
                menuId, focusEpoch, com.otectus.immersivebrewing.client.ClientPacketHandler.nextClientRequestId(),
                plans.generation(), key, 1F, 1F));
    }

    /** The planner of the Kettle whose drawer is open, asked for as its button does. */
    static void askPlanner(BlockPos pos) {
        com.otectus.immersivebrewing.client.ClientPacketHandler.plannerAsked();
        int menuId = smokeMenuId(pos);
        int focusEpoch = smokeFocusEpoch(menuId);
        var mc = Minecraft.getInstance();
        java.util.UUID inc = mc.level != null && mc.level.getBlockEntity(pos) instanceof StationBlockEntity st
                ? st.incarnation() : com.otectus.immersivebrewing.blockentity.StationVisual.NONE;
        long rev = mc.level != null && mc.level.getBlockEntity(pos) instanceof StationBlockEntity st ? st.stateRevision() : -1L;
        ModNetwork.sendToServer(new StationActionC2S(pos, menuId, focusEpoch, inc, rev, StationActionC2S.Action.REQUEST_PLANS, 0));
    }

    private static void openMenu(Minecraft mc, BlockPos pos) {
        server(mc, (level, player) -> {
            if (level.getBlockEntity(pos) instanceof net.minecraft.world.MenuProvider menu) NetworkHooks.openScreen(player, menu, buf -> buf.writeBlockPos(pos));
        });
    }

    interface ServerAction {
        void run(ServerLevel level, ServerPlayer player);
    }

    static void server(Minecraft mc, ServerAction action) {
        var server = mc.getSingleplayerServer();
        if (server == null) throw new IllegalStateException("no integrated server");
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(mc.player.getUUID());
            action.run(player.serverLevel(), player);
        });
    }

    private static void createWorld(Minecraft mc) {
        String name = "BrewingSmokeTest" + System.currentTimeMillis();
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        // No animals (a flat world gets them only by spawning): one that wanders into the player can push them out of a station's
        // range, which seals a running batch.
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(20261010L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
    }

    static void shot(Minecraft mc, String name) {
        mc.getToasts().clear();
        VisualChecks.widgets(mc.screen, checks, name);
        checks.put("shot_size_" + name, mc.getWindow().getGuiScaledWidth() + "x" + mc.getWindow().getGuiScaledHeight());
        if ("visual".equals(VARIANT) && name.equals("header_detailed_wide")) checks.put("wide_gui_" + name,
                mc.getWindow().getGuiScaledWidth() == 640 && mc.getWindow().getGuiScaledHeight() == 480);
        else if ("visual".equals(VARIANT) && !name.matches("scale[1-4]_.*")) checks.put("minimum_gui_" + name,
                mc.getWindow().getGuiScaledWidth() == 320 && mc.getWindow().getGuiScaledHeight() == 240);
        pendingShot = name;
        pendingFrames = 3;
        pendingTicks = 0;
        checks.put("shot_" + name, false);
    }

    @SubscribeEvent
    public static void onRender(TickEvent.RenderTickEvent event) {
        if (OUTPUT == null || pendingShot == null || event.phase != TickEvent.Phase.END || --pendingFrames > 0) return;
        Minecraft mc = Minecraft.getInstance();
        String name = pendingShot;
        String file = "smoketest_" + (VARIANT == null ? "" : VARIANT + "_") + (WINDOW == null ? "" : WINDOW + "_")
                + (GUI_SCALE == null ? "" : "gui" + GUI_SCALE + "_") + name;
        pendingShot = null;
        Screenshot.grab(mc.gameDirectory, file + ".png", mc.getMainRenderTarget(), msg -> log("screenshot " + file));
        checks.put("shot_" + name, true);
    }

    @SubscribeEvent
    public static void footageFrame(TickEvent.RenderTickEvent event) {
        if (OUTPUT != null && event.phase == TickEvent.Phase.END) Footage.frame();
    }

    /** Every screen opened during a real-input journey other than the working view (handoff 15.4: there must be none). */
    @SubscribeEvent
    public static void journeyScreen(net.minecraftforge.client.event.ScreenEvent.Opening event) {
        if (OUTPUT == null || !JOURNEY.active() || event.getNewScreen() == null || event.getNewScreen() instanceof WorkshopScreen) return;
        journeyScreens.add(event.getNewScreen().getClass().getSimpleName());
    }

    /** Screens a journey drew beside the working view. */
    @SubscribeEvent
    public static void journeyDrawn(net.minecraftforge.client.event.ScreenEvent.Render.Pre event) {
        if (OUTPUT == null || !JOURNEY.active() || event.getScreen() instanceof WorkshopScreen) return;
        journeyScreens.add(event.getScreen().getClass().getSimpleName() + " (drawn)");
    }

    @SubscribeEvent
    public static void observerTick(TickEvent.ServerTickEvent event) {
        ObserverBrewer brewer = observer;
        if (OUTPUT != null && brewer != null && event.phase == TickEvent.Phase.END) brewer.tick();
    }

    private static boolean allPassed() {
        synchronized (checks) {
            for (Map.Entry<String, Object> e : checks.entrySet()) {
                if (e.getValue() instanceof Boolean b && !b) return false;
            }
        }
        return true;
    }

    private static void finish(Minecraft mc, boolean pass, String reason) {
        finished = true;
        ClientSession.scriptedInput = null;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pass", pass);
        result.put("reason", reason);
        synchronized (checks) {
            result.put("checks", new LinkedHashMap<>(checks));
        }
        result.put("mods", modInventory());
        try {
            Files.createDirectories(Path.of(OUTPUT));
            Files.writeString(Path.of(OUTPUT, "smoketest-result.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result), StandardCharsets.UTF_8);
        } catch (IOException e) {
            ImmersiveBrewing.LOGGER.error("SMOKETEST could not write result", e);
        }
        log("finished: pass=" + pass + " (" + reason + ")");
        mc.stop();
    }

    private static void log(String message) {
        ImmersiveBrewing.LOGGER.info("SMOKETEST {}", message);
    }

    /** One graded potion's tooltip, for the screenshot. */
    private static final class TooltipSheet extends Screen {
        private final ItemStack stack;

        TooltipSheet(ItemStack stack) {
            super(Component.literal("Tooltip"));
            this.stack = stack;
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            renderBackground(g);
            g.renderTooltip(font, stack, width / 2 - 60, height / 2 - 30);
        }
    }

    private ClientSmokeTest() {}
}
