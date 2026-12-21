package com.otectus.immersivebrewing.smoketest;

import com.google.gson.GsonBuilder;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.client.screen.KettlePlanScreen;
import com.otectus.immersivebrewing.client.screen.KettleScreen;
import com.otectus.immersivebrewing.client.workshop.ClientWorkshop;
import com.otectus.immersivebrewing.client.workshop.WorkshopCamera;
import com.otectus.immersivebrewing.client.workshop.WorkshopScreen;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.PlanListS2C;
import com.otectus.immersivebrewing.network.packet.StartBrewC2S;
import com.otectus.immersivebrewing.workshop.ReactionFamilyDefinition;
import com.otectus.immersivebrewing.workshop.WorkshopAction;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.gui.ModMismatchDisconnectedScreen;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.ConnectionData;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * The two-client run on a dedicated server (handoff 5.1, 5.2, 5.3), driven by tools/run_dependency_matrix.py, which stages the
 * stations by console and moves players on request (a chat line {@code smoketest:tp:x,y,z}). Roles, from
 * {@code -Dimmersive_brewing.smoketest.multiplayer}:
 * <ul>
 * <li><b>brewer</b> (an operator): opens the spawn-protected Kettle (operators may), then each of the four workshop stations,
 * takes a rack bottle, sets out a batch at the shared Kettle and works it to the end with the reference driver.</li>
 * <li><b>observer</b> (not an operator, joins late): is refused at the spawn-protected Kettle without any view, session, HUD or
 * camera left behind; at the rack sees the brewer's take, gets nothing from the same position and its own bottle from the
 * next; at the shared Kettle sees the running batch, opens its own view of it and can not take the paddle the brewer holds.</li>
 * <li><b>probe</b>: records the connection outcome.</li>
 * </ul>
 * Writes {@code smoketest-result.json} like {@link ClientSmokeTest}. Test-only, never shipped.
 */
@Mod.EventBusSubscriber(modid = SmokeTestAgent.MOD_ID, value = Dist.CLIENT)
public final class MultiplayerSmokeTest {
    static final String ROLE = System.getProperty("immersive_brewing.smoketest.multiplayer");
    private static final String OUTPUT = System.getProperty(SmokeTestAgent.OUTPUT_PROPERTY);
    /** Staged by the runner: the shared workshop beyond spawn protection, and one Kettle inside it. */
    private static final BlockPos KETTLE = new BlockPos(24, -60, 24);
    private static final BlockPos MORTAR = KETTLE.offset(-2, 0, 0), ALEMBIC = KETTLE.offset(2, 0, 0), RACK = KETTLE.offset(4, 0, 0);
    private static final BlockPos PROTECTED = new BlockPos(0, -60, -3);
    private static final int TIMEOUT = 20 * 180;

    private record Step(String name, BooleanSupplier ready, Runnable action, int timeout) {}

    private static final List<Step> steps = new ArrayList<>();
    private static final Map<String, Object> checks = java.util.Collections.synchronizedMap(new LinkedHashMap<>());
    private static final WorkshopDriver DRIVER = new WorkshopDriver(false);
    private static int stepIndex, stepTicks, worldTicks, outsideTicks;
    private static boolean finished;
    private static CompoundTag sampled;
    /** Signals heard in chat from the other agent ("smoketest:observer:ready-shared", ...). */
    private static final java.util.Set<String> HEARD = java.util.concurrent.ConcurrentHashMap.newKeySet();

    @SubscribeEvent
    public static void onChat(net.minecraftforge.client.event.ClientChatReceivedEvent event) {
        if (ROLE == null) return;
        String text = event.getMessage().getString();
        int at = text.indexOf("smoketest:");
        if (at >= 0) HEARD.add(text.substring(at).trim());
    }

    private static void say(Minecraft mc, String signal) {
        mc.player.connection.sendChat(signal);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (ROLE == null || OUTPUT == null || finished || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (mc.player == null || mc.level == null || mc.getConnection() == null) {
                String refusal = refusal(mc.screen);
                if (refusal != null) {
                    checks.put("connection_outcome", refusal);
                    finish(mc, "probe".equals(ROLE), "disconnected");
                } else if (++outsideTicks > 20 * 240) {
                    finish(mc, false, "never joined the server");
                }
                return;
            }
            if (++worldTicks < 60) return;
            DRIVER.tick(mc);
            if (steps.isEmpty()) plan(mc);
            if (stepIndex >= steps.size()) {
                finish(mc, allPassed(), "complete");
                return;
            }
            Step step = steps.get(stepIndex);
            if (step.ready().getAsBoolean()) {
                ImmersiveBrewing.LOGGER.info("SMOKETEST multiplayer {} step {}", ROLE, step.name());
                step.action().run();
                stepIndex++;
                stepTicks = 0;
            } else if (++stepTicks > step.timeout()) {
                checks.put("timeout_" + step.name(), false);
                finish(mc, false, "timed out waiting for " + step.name());
            }
        } catch (Exception e) {
            ImmersiveBrewing.LOGGER.error("SMOKETEST multiplayer failed", e);
            checks.put("agent_exception", e.toString());
            finish(mc, false, "agent exception");
        }
    }

    /**
     * How the connection ended before a world loaded, or null while it is still connecting: vanilla's disconnect screen (its
     * title and reason, as narration reads them), or Forge's own screen for a refused channel or registry, with the
     * channels it lists.
     */
    private static String refusal(Screen screen) {
        if (screen instanceof DisconnectedScreen disconnected) {
            return "disconnected: " + disconnected.getNarrationMessage().getString();
        }
        if (screen instanceof ModMismatchDisconnectedScreen mismatch) {
            StringBuilder outcome = new StringBuilder("refused by Forge's mod mismatch check: ").append(mismatch.getTitle().getString());
            try {
                // Forge's own fields keep their names in production.
                var reason = ModMismatchDisconnectedScreen.class.getDeclaredField("reason");
                reason.setAccessible(true);
                outcome.append(" - ").append(((Component) reason.get(mismatch)).getString());
                var data = ModMismatchDisconnectedScreen.class.getDeclaredField("modMismatchData");
                data.setAccessible(true);
                var mismatched = (ConnectionData.ModMismatchData) data.get(mismatch);
                outcome.append("; mismatched ").append(mismatched.mismatchedModData())
                        .append(", data from the server: ").append(mismatched.mismatchedDataFromServer());
            } catch (ReflectiveOperationException | RuntimeException e) {
                outcome.append(" (details unavailable: ").append(e).append(')');
            }
            return outcome.toString();
        }
        return null;
    }

    private static void add(String name, BooleanSupplier ready, Runnable action) {
        steps.add(new Step(name, ready, action, TIMEOUT));
    }

    private static BooleanSupplier ticks(int n) {
        return () -> stepTicks >= n;
    }

    private static void plan(Minecraft mc) {
        add("joined", ticks(1), () -> {
            configure();
            checks.put("connection_outcome", "connected");
            checks.put("player", mc.player.getGameProfile().getName());
        });
        switch (ROLE) {
            case "brewer" -> brewer(mc);
            case "observer" -> observer(mc);
            case "custom_family" -> customFamily(mc);
            default -> probe(mc);
        }
    }

    private static void configure() {
        ClientConfig.CAMERA_MODE.set(ClientConfig.CameraMode.FOCUS);
        ClientConfig.CAMERA_STYLE.set(ClientConfig.CameraStyle.AUTO);
        ClientConfig.SPEC.save();
    }

    // ---- brewer ----

    private static void brewer(Minecraft mc) {
        // The runner makes this player an operator once it has joined; spawn protection exempts operators.
        add("operator", () -> mc.player.hasPermissions(2), () -> checks.put("brewer_is_operator", true));
        teleport(mc, "protected", 0, -60, 1);
        openAndCheck(mc, "protected_operator", PROTECTED);
        teleport(mc, "workshop", 25, -60, 27);
        for (var station : List.of(Map.entry("mortar", MORTAR), Map.entry("alembic", ALEMBIC), Map.entry("rack", RACK), Map.entry("kettle", KETTLE))) {
            openAndCheck(mc, station.getKey(), station.getValue());
        }
        // The rack: the first bottle is the brewer's (the observer finds the position empty later).
        open(mc, "rack_take", RACK);
        add("rack_take_send", ticks(10), () -> ClientWorkshop.send(WorkshopParts.R_POSITION, WorkshopAction.TAKE, 0, false));
        add("rack_taken", () -> PotionUtils.getPotion(mc.player.getMainHandItem()) == Potions.SWIFTNESS || stepTicks > 100, () -> {
            checks.put("brewer_took_first_bottle", PotionUtils.getPotion(mc.player.getMainHandItem()) == Potions.SWIFTNESS
                    && mc.player.getMainHandItem().getCount() == 1);
            checks.put("rack_position_emptied", rackSlot(mc, 0).isEmpty());
        });
        close(mc, "rack_take");
        add("hand_cleared", ticks(2), () -> mc.player.getInventory().selected = 1);
        // The late observer watches the Kettle through its own view before the batch is set out (chat signal).
        add("observer_watching", () -> HEARD.contains("smoketest:observer:ready-shared"), () -> checks.put("observer_joined_late", true));
        // A batch at the shared Kettle: the drawer, the plan list, set out, then the reference driver works it.
        open(mc, "batch", KETTLE);
        // The drawer through its real key (the working screen remembers to return to the view, then asks the server).
        add("batch_drawer", ticks(10), () -> {
            var key = com.otectus.immersivebrewing.client.workshop.WorkshopKeys.DRAWER.getKey();
            mc.screen.keyPressed(key.getValue(), 0, 0);
            mc.screen.keyReleased(key.getValue(), 0, 0);
        });
        add("batch_menu", () -> mc.screen instanceof KettleScreen, () -> ClientSmokeTest.askPlanner(KETTLE));
        // The first page need not hold it: ask for Swiftness by name, as the single-player walkthrough does.
        add("batch_plans", () -> mc.screen instanceof KettlePlanScreen, () ->
                ClientSmokeTest.sendSmokeCatalogQuery(KETTLE, 2, "minecraft:swiftness", 1, 3));
        add("batch_plan", () -> mc.screen instanceof KettlePlanScreen p && p.plans().request() == 2 && PlanAccess.swiftness(p) != null, () -> {
            KettlePlanScreen screen = (KettlePlanScreen) mc.screen;
            PlanListS2C.Entry plan = PlanAccess.swiftness(screen);
            ClientSmokeTest.sendSmokeStartBrew(KETTLE, screen.plans(), plan.key());
        });
        add("batch_view", () -> mc.screen instanceof WorkshopScreen && workshop(mc, KETTLE).contains("kettle")
                && (WorkshopCamera.settled() || stepTicks > 100), () -> {
            checks.put("camera_settled_batch", WorkshopCamera.settled());
            DRIVER.enable();
        });
        add("batch_done", () -> !workshop(mc, KETTLE).contains("state") && filled(mc, KETTLE) == 3, () -> {
            DRIVER.disable();
            checks.put("shared_batch_bottled", true);
        });
        close(mc, "batch");
        add("observer_done", () -> HEARD.contains("smoketest:observer:done-shared"), () -> checks.put("observer_finished_its_checks", true));
    }

    // ---- observer ----

    private static void observer(Minecraft mc) {
        teleport(mc, "protected", 0, -60, 1);
        add("protected_use", ticks(20), () -> use(mc, PROTECTED));
        add("protected_refused", ticks(60), () -> {
            checks.put("non_operator_refused_at_spawn", !(mc.screen instanceof WorkshopScreen) && ClientWorkshop.focus() == null);
            checks.put("refusal_leaves_no_camera", !WorkshopCamera.active());
            checks.put("refusal_leaves_hud", !mc.options.hideGui);
        });
        teleport(mc, "workshop", 25, -60, 28);
        // The rack: the brewer's take reaches this client; the same position then gives nothing, the next one a bottle.
        add("rack_seen_taken", () -> rack(mc) != null && rackSlot(mc, 0).isEmpty(), () -> checks.put("observer_sees_rack_change", true));
        openAndCheck(mc, "rack", RACK);
        open(mc, "rack_claim", RACK);
        add("rack_claim_same", ticks(10), () -> ClientWorkshop.send(WorkshopParts.R_POSITION, WorkshopAction.TAKE, 0, false));
        add("rack_claim_next", ticks(20), () -> {
            checks.put("second_claim_gets_nothing", mc.player.getMainHandItem().isEmpty());
            ClientWorkshop.send(WorkshopParts.R_POSITION + 1, WorkshopAction.TAKE, 0, false);
        });
        add("rack_claimed", ticks(20), () -> checks.put("observer_takes_its_own_bottle",
                PotionUtils.getPotion(mc.player.getMainHandItem()) == Potions.STRENGTH && rackSlot(mc, 1).isEmpty()));
        close(mc, "rack_claim");
        add("hand_cleared", ticks(2), () -> mc.player.getInventory().selected = 1);
        // The shared Kettle: this player's own view of it first, then the brewer's batch arrives in that view.
        open(mc, "shared", KETTLE);
        add("shared_view", () -> WorkshopCamera.settled() || stepTicks > 100, () -> {
            checks.put("camera_settled_shared_kettle", WorkshopCamera.settled());
            sampled = workshop(mc, KETTLE).copy();
            checks.put("shared_kettle_idle_before", !sampled.contains("state"));
            say(mc, "smoketest:observer:ready-shared");
        });
        add("batch_seen_running", () -> workshop(mc, KETTLE).contains("state"), () -> checks.put("observer_sees_running_batch", true));
        add("shared_paddle_held", () -> heldBy(mc, KETTLE, WorkshopParts.K_PADDLE) != null, () ->
                ClientWorkshop.send(WorkshopParts.K_PADDLE, WorkshopAction.GRAB, 0, false));
        add("shared_paddle_contended", ticks(20), () -> {
            String holder = heldBy(mc, KETTLE, WorkshopParts.K_PADDLE);
            checks.put("paddle_stays_with_its_holder", holder != null && !holder.equals(mc.player.getUUID().toString()));
            checks.put("observer_updates_arrive", !workshop(mc, KETTLE).equals(sampled));
        });
        close(mc, "shared");
        add("shared_done", ticks(2), () -> say(mc, "smoketest:observer:done-shared"));
        add("shared_done_sent", ticks(20), () -> {});
    }

    // ---- custom_family ----

    private static void customFamily(Minecraft mc) {
        ResourceLocation familyId = new ResourceLocation("example_alchemy", "gentle_eddies");
        add("custom_family_synced", () -> BrewingDefinitions.client().reactionFamilies().containsKey(familyId), () -> {
            ReactionFamilyDefinition def = BrewingDefinitions.client().reactionFamilies().get(familyId);
            checks.put("custom_family_received", def != null && "Gentle Eddies".equals(def.displayName())
                    && "floating_motes".equals(def.visualPreset().serialized())
                    && def.cue() != null && def.cue().contains("Soft slow eddies"));
            var choice = BrewingDefinitions.client().reagentProfile(Items.SUGAR, null, null);
            var brewId = choice != null ? choice.value().reaction().profile() : null;
            var brew = brewId != null ? BrewingDefinitions.client().brewProfiles().get(brewId) : null;
            checks.put("sugar_override_synced", choice != null && choice.value().operatorOverride()
                    && "serverconfig:reagents.mappings[0]".equals(choice.value().provenance())
                    && brew != null && brew.accentColor() == 0x5AB89C);
        });
        teleport(mc, "workshop", 25, -60, 27);
        open(mc, "custom_batch", KETTLE);
        add("custom_batch_drawer", ticks(10), () -> {
            var key = com.otectus.immersivebrewing.client.workshop.WorkshopKeys.DRAWER.getKey();
            mc.screen.keyPressed(key.getValue(), 0, 0);
            mc.screen.keyReleased(key.getValue(), 0, 0);
        });
        add("custom_batch_menu", () -> mc.screen instanceof KettleScreen, () -> ClientSmokeTest.askPlanner(KETTLE));
        add("custom_batch_plans", () -> mc.screen instanceof KettlePlanScreen, () ->
                ClientSmokeTest.sendSmokeCatalogQuery(KETTLE, 2, "minecraft:swiftness", 1, 3));
        add("custom_batch_plan", () -> mc.screen instanceof KettlePlanScreen p && p.plans().request() == 2 && PlanAccess.swiftness(p) != null, () -> {
            KettlePlanScreen screen = (KettlePlanScreen) mc.screen;
            PlanListS2C.Entry plan = PlanAccess.swiftness(screen);
            ClientSmokeTest.sendSmokeStartBrew(KETTLE, screen.plans(), plan.key());
        });
        add("custom_batch_view", () -> mc.screen instanceof WorkshopScreen && workshop(mc, KETTLE).contains("kettle")
                && (WorkshopCamera.settled() || stepTicks > 100), () -> {
            checks.put("kettle_uses_custom_family", "example_alchemy:gentle_eddies".equals(
                    workshop(mc, KETTLE).getCompound("kettle").getString("familyId")));
            DRIVER.enable();
        });
        add("custom_batch_done", () -> !workshop(mc, KETTLE).contains("state") && filled(mc, KETTLE) == 3, () -> {
            DRIVER.disable();
            checks.put("custom_family_batch_bottled", true);
        });
        close(mc, "custom_batch");
        add("disconnect_cleanup", ticks(5), () -> {
            if (mc.level != null) mc.level.disconnect();
            mc.clearLevel();
            checks.put("custom_family_cleared_on_disconnect", !BrewingDefinitions.client().reactionFamilies().containsKey(familyId));
            checks.put("effective_policy_cleared_on_disconnect", !com.otectus.immersivebrewing.config.EffectivePolicy.clientReady());
            checks.put("server_catalog_cleared_on_disconnect", !com.otectus.immersivebrewing.client.ServerCatalog.ready());
            checks.put("practice_cleared_on_disconnect", !com.otectus.immersivebrewing.client.workshop.PracticeBench.any());
            finish(mc, allPassed(), "complete");
        });
    }

    // ---- probe ----

    private static void probe(Minecraft mc) {
        teleport(mc, "workshop", 25, -60, 27);
        open(mc, "probe", KETTLE);
        add("probe_view", () -> WorkshopCamera.settled() || stepTicks > 100, () -> {
            checks.put("probe_view_opened", mc.screen instanceof WorkshopScreen);
            checks.put("probe_camera_settled", WorkshopCamera.settled());
            checks.put("connection_outcome", "connected");
        });
        close(mc, "probe");
    }

    // ---- shared steps ----

    /** Asks the runner to move this player (non-operators can not teleport themselves), then waits until it happened. */
    private static void teleport(Minecraft mc, String name, int x, int y, int z) {
        add("tp_" + name, ticks(5), () -> mc.player.connection.sendChat("smoketest:tp:" + x + "," + y + "," + z));
        add("tp_" + name + "_arrived", () -> mc.player.blockPosition().closerThan(new BlockPos(x, y, z), 1.5), () -> {});
        add("tp_" + name + "_settled", ticks(20), () -> {});
    }

    /** An ordinary right-click on the station's top (the hand is whatever the selected hotbar slot holds on the server). */
    private static void use(Minecraft mc, BlockPos pos) {
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.45, 0), Direction.UP, pos, false));
    }

    private static void open(Minecraft mc, String name, BlockPos pos) {
        add(name + "_open", () -> !WorkshopCamera.active() && ClientWorkshop.focus() == null && mc.screen == null, () -> use(mc, pos));
        add(name + "_opened", () -> mc.screen instanceof WorkshopScreen screen && screen.pos().equals(pos), () -> {});
    }

    private static void close(Minecraft mc, String name) {
        add(name + "_close", ticks(5), () -> {
            if (mc.screen != null) mc.screen.onClose();
        });
        add(name + "_closed", () -> ClientWorkshop.focus() == null
                && (!WorkshopCamera.active() || stepTicks > 100), () -> {
            checks.put(name + "_hud_restored", !mc.options.hideGui);
            checks.put(name + "_camera_returned", !WorkshopCamera.active());
        });
    }

    /** Opens a station, verifies the camera settles, and closes it again. */
    private static void openAndCheck(Minecraft mc, String name, BlockPos pos) {
        open(mc, name, pos);
        add(name + "_camera", () -> WorkshopCamera.settled() || stepTicks > 100,
                () -> checks.put("camera_settled_" + name, WorkshopCamera.settled()));
        close(mc, name);
    }

    private static CompoundTag workshop(Minecraft mc, BlockPos pos) {
        return mc.level.getBlockEntity(pos) instanceof StationBlockEntity be ? be.workshopView() : new CompoundTag();
    }

    private static ApothecaryRackBlockEntity rack(Minecraft mc) {
        return mc.level.getBlockEntity(RACK) instanceof ApothecaryRackBlockEntity r ? r : null;
    }

    private static ItemStack rackSlot(Minecraft mc, int slot) {
        ApothecaryRackBlockEntity r = rack(mc);
        return r == null ? ItemStack.EMPTY : r.inventory().getStackInSlot(slot);
    }

    /** The holder (UUID) of a part lease in the station's synced snapshot, or null. */
    private static String heldBy(Minecraft mc, BlockPos pos, int part) {
        for (Tag t : workshop(mc, pos).getList("held", Tag.TAG_COMPOUND)) {
            CompoundTag h = (CompoundTag) t;
            if (h.getByte("part") == part) return h.getUUID("id").toString();
        }
        return null;
    }

    private static int filled(Minecraft mc, BlockPos pos) {
        if (!(mc.level.getBlockEntity(pos) instanceof com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity k)) return 0;
        int n = 0;
        for (int i = 0; i < 3; i++) {
            ItemStack s = k.inventory().getStackInSlot(com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.RACK + i);
            if (s.is(Items.POTION) && PotionUtils.getPotion(s) == Potions.SWIFTNESS) n++;
        }
        return n;
    }

    private static boolean allPassed() {
        synchronized (checks) {
            return checks.values().stream().noneMatch(v -> v instanceof Boolean b && !b);
        }
    }

    private static void finish(Minecraft mc, boolean pass, String reason) {
        finished = true;
        DRIVER.disable();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pass", pass);
        result.put("reason", reason);
        result.put("role", ROLE);
        synchronized (checks) {
            result.put("checks", new LinkedHashMap<>(checks));
        }
        result.put("mods", ClientSmokeTest.modInventory());
        try {
            Files.createDirectories(Path.of(OUTPUT));
            Files.writeString(Path.of(OUTPUT, "smoketest-result.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result), StandardCharsets.UTF_8);
        } catch (IOException e) {
            ImmersiveBrewing.LOGGER.error("SMOKETEST could not write result", e);
        }
        ImmersiveBrewing.LOGGER.info("SMOKETEST multiplayer {} finished: pass={} ({})", ROLE, pass, reason);
        if (mc.level != null) mc.level.disconnect();
        mc.stop();
    }

    private MultiplayerSmokeTest() {}
}
