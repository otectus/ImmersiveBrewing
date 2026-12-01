package com.otectus.immersivebrewing.smoketest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.client.guide.NotebookBook;
import com.otectus.immersivebrewing.client.render.SeeThroughItems;
import com.otectus.immersivebrewing.client.screen.KettlePlanScreen;
import com.otectus.immersivebrewing.client.workshop.ClientWorkshop;
import com.otectus.immersivebrewing.client.workshop.WorkshopCamera;
import com.otectus.immersivebrewing.client.workshop.WorkshopKeys;
import com.otectus.immersivebrewing.client.workshop.WorkshopScreen;
import com.otectus.immersivebrewing.interaction.WorkshopPresence;
import com.otectus.immersivebrewing.registry.ModBlocks;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;

import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.add;
import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.checks;
import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.server;
import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.shot;
import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.ticks;
import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.use;
import static com.otectus.immersivebrewing.smoketest.ClientSmokeTest.waited;

/**
 * Presentation edges an ordinary walkthrough does not reach: what opens over a view at each station (the drawer, the
 * planner, JEI's pages, the Notebook) and the view returning when it closes, plus see-through hints of every kind of item.
 */
final class HostEdgeChecks {

    /** Overlays over each station's working view and see-through item hints. */
    static void everywhere(Minecraft mc, BlockPos kettle) {
        BlockPos rack = kettle.offset(4, 0, 0);
        add("overlay_rack_placed", ticks(5), () -> server(mc, (level, player) -> {
            level.setBlockAndUpdate(rack.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(rack, ModBlocks.APOTHECARY_RACK.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH));
        }));
        overlays(mc, "mortar", kettle.offset(-2, 0, 0), WorkshopKind.MORTAR);
        overlays(mc, "kettle", kettle, WorkshopKind.KETTLE);
        overlays(mc, "alembic", kettle.offset(2, 0, 0), WorkshopKind.ALEMBIC);
        overlays(mc, "rack", rack, WorkshopKind.RACK);
        add("edge_ghosts", ticks(2), () -> seeThrough(mc));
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
     * the camera stays on the station meanwhile, and the view returns when they close.
     */
    private static void overlays(Minecraft mc, String station, BlockPos pos, WorkshopKind kind) {
        String name = "overlay_" + station;
        stand(mc, pos);
        add(name + "_open", ticks(5), () -> use(mc, pos));
        add(name + "_view", settled(pos), () -> {});
        add(name + "_check", ticks(5), () -> {
            presented(mc, name, pos);
            framed(mc, name, pos);
            shot(mc, name + "_view");
        });
        over(mc, name + "_drawer", pos, () -> press(mc, WorkshopKeys.DRAWER), () -> mc.screen instanceof AbstractContainerScreen<?>);
        if (kind == WorkshopKind.KETTLE) lateResults(mc, name + "_drawer", pos, () -> mc.screen instanceof AbstractContainerScreen<?>);
        back(mc, name + "_drawer", pos);
        if (kind == WorkshopKind.KETTLE) {
            String planner = name + "_planner";
            over(mc, planner, pos, () -> press(mc, WorkshopKeys.BOOK), () -> mc.screen instanceof KettlePlanScreen);
            if (ModList.get().isLoaded("jei")) {
                over(mc, planner + "_jei", pos, () -> VisualJeiPlugin.show("brewing"), () -> recipePages(mc));
                lateResults(mc, planner + "_jei", pos, () -> recipePages(mc));
                add(planner + "_jei_close", ticks(5), () -> close(mc));
                add(planner + "_jei_closed", () -> mc.screen instanceof KettlePlanScreen || waited(60),
                        () -> checks.put(planner + "_jei_back_to_planner", mc.screen instanceof KettlePlanScreen));
            }
            back(mc, planner, pos);
            lateResults(mc, planner, pos, () -> mc.screen instanceof WorkshopScreen);
        }
        over(mc, name + "_notebook", pos, () -> press(mc, WorkshopKeys.READ), NotebookBook::isOpen);
        back(mc, name + "_notebook", pos);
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

    private static void over(Minecraft mc, String name, BlockPos pos, Runnable open, BooleanSupplier shown) {
        add(name + "_ask", ticks(5), open);
        add(name + "_shown", () -> shown.getAsBoolean() || waited(100), () -> checks.put(name + "_opens", shown.getAsBoolean()));
        add(name + "_held", ticks(10), () -> {
            checks.put(name + "_view_held", WorkshopCamera.active());
            framed(mc, name + "_over", pos);
            shot(mc, name);
        });
    }

    /** Closed in the tick, as a controller mod does, or (the Notebook) between frames, as a key or the server does. */
    private static void back(Minecraft mc, String name, BlockPos pos) {
        add(name + "_close", ticks(5), () -> {
            if (name.endsWith("_notebook")) mc.tell(() -> close(mc));
            else close(mc);
        });
        add(name + "_back", () -> mc.screen instanceof WorkshopScreen && WorkshopCamera.settled() || waited(120), () -> {});
        add(name + "_back_check", ticks(10), () -> {
            checks.put(name + "_returns", !ClientWorkshop.returning() && pos.equals(ClientWorkshop.focus()));
            presented(mc, name, pos);
            framed(mc, name, pos);
            server(mc, (level, player) -> checks.put(name + "_server_view", WorkshopPresence.at(player, pos)));
        });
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

    // ---- shared checks ----

    private static void close(Minecraft mc) {
        if (mc.screen != null) mc.screen.onClose();
    }

    private static BooleanSupplier settled(BlockPos pos) {
        return () -> WorkshopCamera.settled() && pos.equals(ClientWorkshop.focus()) || waited(120);
    }

    /** The view is on screen: its working screen takes input, the survival HUD is in place and the player's own body is not in the picture. */
    private static void presented(Minecraft mc, String name, BlockPos pos) {
        checks.put(name + "_working_screen", mc.screen instanceof WorkshopScreen screen && screen.pos().equals(pos));
        checks.put(name + "_hud", !mc.options.hideGui);
        checks.put(name + "_own_body_hidden", !mc.gameRenderer.getMainCamera().isDetached());
    }

    /** The world was drawn from where Brewing's own fit puts the camera (from the eyes in an eye view). */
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
        return WorkshopCamera.framing(mc, pos, kind, WorkshopCamera.facingAt(mc.level, pos));
    }

    private static void leave(Minecraft mc, String name) {
        add(name + "_close", ticks(2), () -> close(mc));
        add(name + "_closed", () -> !WorkshopCamera.active() && ClientWorkshop.focus() == null || waited(120), () -> {
            checks.put(name + "_closed_camera_back", !WorkshopCamera.active()
                    && mc.gameRenderer.getMainCamera().getPosition().distanceTo(mc.player.getEyePosition()) < 0.1);
            checks.put(name + "_closed_hud_back", !mc.options.hideGui && mc.screen == null);
            server(mc, (ServerLevel level, ServerPlayer player) -> checks.put(name + "_closed_view_ended", WorkshopPresence.of(player.getUUID()) == null));
        });
    }

    private HostEdgeChecks() {}
}
