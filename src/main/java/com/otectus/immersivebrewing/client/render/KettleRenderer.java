package com.otectus.immersivebrewing.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.block.StationBlock;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationVisual;
import com.otectus.immersivebrewing.client.presentation.BrewingPalette;
import com.otectus.immersivebrewing.client.presentation.KettleSignatureVisuals;
import com.otectus.immersivebrewing.client.presentation.KettleSurface;
import com.otectus.immersivebrewing.client.presentation.PresentationPolicy;
import com.otectus.immersivebrewing.client.presentation.PresentationProfiles;
import com.otectus.immersivebrewing.client.presentation.StationAnchors;
import com.otectus.immersivebrewing.client.presentation.StationVisualCache;
import com.otectus.immersivebrewing.client.presentation.ToolMotion;
import com.otectus.immersivebrewing.client.sound.StationSoundManager;
import com.otectus.immersivebrewing.client.workshop.ClientWorkshop;
import com.otectus.immersivebrewing.client.workshop.WorkshopTargets;
import com.otectus.immersivebrewing.client.workshop.WorkshopTransfers;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.network.packet.StationEffectEvent;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.workshop.KettleProcess;
import com.otectus.immersivebrewing.workshop.ReactionFamily;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.otectus.immersivebrewing.client.render.WorkshopRenderBits.mirror;

/**
 * The Kettle in the world (handoff 4, 7, 8): one apparatus for every viewer, drawn from the synced workshop state at the
 * same coordinates as the server's part table. The bottles stand on the foreground rail (staged, emptied into the
 * vessel, filled at the spout), the liquid's level is the owned, unbottled servings and its surface answers the paddle's
 * actual contact, every stream and dose that lands, the circulation and the heat; the reaction family shows in the
 * material itself (froth, sediment, shimmer, ribbons, trapped gas, whorls, glints, motes). Bottles and cups travel,
 * tip and return through {@link WorkshopTransfers}; the spout's carriage slides over the bottle it fills; a player's
 * arm grips what they hold. The recipe page on the book stand shows what a tipped bottle would start. A batch from an
 * earlier version keeps its legacy presentation until it is finished.
 */
public class KettleRenderer implements BlockEntityRenderer<BrewersKettleBlockEntity> {
    private static final int SHEET_W = 128, SHEET_H = 64;
    private static final int[] FAMILY_SIGNATURE = {0, 3, 4, 5, 6, 7, 8, 9, 10};
    /** Where the paddle rests: its blade tip, and the direction up its shaft through the handle loop. */
    private static final Vec3 REST_TIP = new Vec3(1.1, 4.8, 10.8), REST_SHAFT = new Vec3(0, 10.5, -5.0).normalize();
    /** Beyond this many blocks from the camera a kettle is drawn at reduced detail (one flat quad, §5.1). */
    private static final double FAR = 12;
    private static final Vec3 HELD_SHAFT = new Vec3(-0.28, 1, -0.66).normalize();
    /** The forearm reaches in from the player's side, low and from the right, never toward the lens. */
    private static final Vec3 ARM_TOWARD = new Vec3(-0.5, 0.22, -1).normalize();
    private record WetLine(float highY, long droppedAtMs, int color) {}
    private static final Map<BlockPos, Float> LAST_WATERLINE = new HashMap<>();
    private static final Map<BlockPos, WetLine> WET_LINES = new HashMap<>();

    public KettleRenderer(BlockEntityRendererProvider.Context context) {}

    /** Called by client lifecycle wiring on disconnect/resource teardown. */
    public static void clearPresentationCache() {
        StationVisualCache.clear();
        KettleSurface.clear();
        ToolMotion.clear();
        LAST_WATERLINE.clear();
        WET_LINES.clear();
    }

    @Override
    public void render(BrewersKettleBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        net.minecraft.world.level.Level scope = com.otectus.immersivebrewing.client.presentation.PresentationScope.enter(be.getLevel());
        try {
            renderScoped(be, partialTick, pose, buffers, light, overlay);
        } finally {
            com.otectus.immersivebrewing.client.presentation.PresentationScope.exit(scope);
        }
    }

    private void renderScoped(BrewersKettleBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        RenderBits.face(pose, be.getBlockState().getValue(StationBlock.FACING));
        WorkshopTargets.View view = WorkshopTargets.view(be, WorkshopKind.KETTLE);
        if (view.physical() || view.state() == null) renderWorkshop(be, view, partialTick, pose, buffers, light);
        else renderLegacy(be, partialTick, pose, buffers, light);
        pose.popPose();
    }

    // ---- the hands-on apparatus ----

    private void renderWorkshop(BrewersKettleBlockEntity be, WorkshopTargets.View view, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        Level level = be.getLevel();
        long time = level == null ? 0 : level.getGameTime();
        var policy = PresentationPolicy.current();
        double motion = policy.decorativeMotion();
        double liquidMotion = policy.liquidAmplitude();
        CompoundTag k = view.kettle();
        boolean brewing = k.contains("stage");
        var pos = be.getBlockPos();
        PresentationProfiles.Profile profile = PresentationProfiles.forStation(pos);
        if (profile == null) profile = PresentationProfiles.GENERIC;
        // Level of detail: a kettle more than FAR blocks from the camera that nobody here is working at keeps its state
        // and material but simulates its liquid at 20 Hz, draws it flat and leaves the page's small print undrawn.
        boolean far = !pos.equals(com.otectus.immersivebrewing.client.presentation.PresentationScope.localFocus())
                && Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5) > FAR * FAR;

        // Rail: public bottles, or each reserved serving's state at its own position (staged full, emptied, filled).
        int charged = 0;
        byte[] portions = k.getByteArray("portions");
        for (byte b : portions) if (b != KettleProcess.Portion.STAGED.ordinal()) charged++;
        for (int i = 0; i < BrewersKettleBlockEntity.RACK_SIZE; i++) {
            int part = WorkshopParts.K_RACK + i;
            double x = WorkshopParts.railX(i);
            if (WorkshopTransfers.away(pos, part)) continue;
            ItemStack shown = be.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + i);
            int portion = brewing ? WorkshopTargets.portionAt(k, i) : finishingPortion(view, i);
            float fill;
            boolean stopper;
            if (!shown.isEmpty()) {
                float filling = WorkshopTransfers.filling(pos, part);
                fill = filling >= 0 ? filling : shown.is(Items.GLASS_BOTTLE) ? 0 : 1;
                stopper = !shown.is(Items.GLASS_BOTTLE) && (filling < 0 || filling > 0.95F);
            } else if (portion >= 0) {
                int state = brewing && portion < portions.length ? portions[portion] : 0;
                if (state == KettleProcess.Portion.STAGED.ordinal()) {
                    shown = WorkshopTargets.portionItem(view, portion);
                    fill = 1;
                    stopper = true;
                } else {
                    // Its serving is in the vessel; the bottle waits, reserved, for the spout.
                    shown = new ItemStack(Items.GLASS_BOTTLE);
                    fill = 0;
                    stopper = false;
                }
            } else {
                ItemStack ghost = WorkshopTargets.ghost(view, part);
                if (!ghost.isEmpty()) ApparatusBits.ghost(pose, buffers, level, ghost, x, WorkshopParts.RAIL_TOP + 2, WorkshopParts.RAIL_Z, 0.28F, 0, time);
                continue;
            }
            if(far) WorkshopRenderBits.item(pose,buffers,level,shown,x,WorkshopParts.RAIL_TOP+2.0,WorkshopParts.RAIL_Z,.25F,0,0,light,30+i);
            else ApparatusBits.bottle(pose, buffers, level, shown, x, WorkshopParts.RAIL_TOP, WorkshopParts.RAIL_Z, fill, stopper, 0, 0, light);
        }
        if (!brewing) charged = 0;

        // The liquid: the owned, unbottled servings, held back while a stream is still running into or out of it.
        double servings = WorkshopTransfers.servings(pos, charged);
        double surfaceY = WorkshopParts.kettleLevel(servings);
        int liquidTint = liquidColor(view, k, profile);
        long nowMs = Util.getMillis();
        Float prevY = LAST_WATERLINE.put(pos, (float) surfaceY);
        if (prevY != null && prevY - (float) surfaceY > 0.12F) {
            WET_LINES.put(pos, new WetLine(prevY, nowMs, liquidTint));
        }
        WetLine wet = WET_LINES.get(pos);
        if (wet != null) {
            long age = nowMs - wet.droppedAtMs;
            if (age > 4000L || surfaceY >= wet.highY) {
                WET_LINES.remove(pos);
            } else {
                int wetAlpha = Math.round((1F - age / 4000F) * 110F);
                drawWetBand(pose, buffers, wet.highY, BrewingPalette.withAlpha(wet.color, wetAlpha), light);
            }
        }
        KettleSurface surface = KettleSurface.get(pos);
        ToolMotion paddleMotion = ToolMotion.of(pos, WorkshopParts.K_PADDLE);
        double[] paddlePose = WorkshopRenderBits.toolPose(pos, view.snapshot(), WorkshopParts.K_PADDLE);
        boolean paddleIn = paddlePose != null && paddlePose[2] > 0 && servings > 0.05;
        float[] contact = paddleIn ? new float[] {paddleMotion.x, paddleMotion.z, paddlePose.length > 3 && paddlePose[3] > 0 ? 1 : 0} : null;
        int heat = brewing ? KettleProcess.heatBand(k.getByte("temp") / 100.0) : 0;
        boolean resting = brewing && (k.getByte("stage") == KettleProcess.Stage.RESTING.ordinal()
                || k.getByte("stage") == KettleProcess.Stage.READY.ordinal());
        double restProgress = k.getByte("rest") / 100.0;
        surface.step(contact, brewing ? k.getByte("circ") / 100.0 : 0, heat, brewing ? k.getByte("undissolved") / 100.0 : 0,
                liquidMotion, far, resting, restProgress);
        boolean readyToFinish = brewing && (k.getByte("stage") == KettleProcess.Stage.READY.ordinal()
                || (k.getByte("stage") == KettleProcess.Stage.RESTING.ordinal() && k.getByte("finalized") != 0));
        if (servings > 0.02) {
            int color = liquidTint;
            if (view.sealed()) color = RenderBits.darken(color, 0.75F);
            int alpha = (int) (150 + 80 * profile.clarity());
            liquid(pose, buffers, surface, (float) surfaceY, BrewingPalette.withAlpha(color, alpha), light, time, partialTick,
                    liquidMotion, far || liquidMotion <= 0.0);
            drawDepthCue(pose, buffers, (float) surfaceY, color, alpha, light);
            int family = Math.max(0, Math.min(ReactionFamily.values().length - 1, k.getByte("family")));
            if (brewing) {
                material(pose, buffers, surface, k, ReactionFamily.values()[family], (float) surfaceY, time, partialTick, liquidMotion, light, profile);
                if (!far && !readyToFinish) drawHeatBandCue(pose, buffers, k, (float) surfaceY, light);
            }
            if (readyToFinish && !far) drawSettledSheen(pose, buffers, (float) surfaceY, time, partialTick, motion, light);
            fragments(pose, buffers, level, surface, (float) surfaceY, light);
            renderHeat(pose, buffers, surface, heat, (float) surfaceY, time, partialTick, liquidMotion, light, profile.bubbles());
            if (!far && brewing && ClientConfig.guidance() != ClientConfig.Guidance.MINIMAL
                    && k.getByte("stage") == KettleProcess.Stage.REACTING.ordinal()
                    && (k.getByte("trouble") > 25 || k.getByte("circ") < 35)) {
                drawStirGuideArc(pose, buffers, (float) surfaceY, time, partialTick, motion);
            }
        }

        // The paddle: in its holder's hand at the liquid (or swept along the bottom), else easing back to its rest.
        ItemStack paddle = be.inventory().getStackInSlot(BrewersKettleBlockEntity.PADDLE);
        if (paddle.isEmpty() && view.practice()) paddle = new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get());
        if (!paddle.isEmpty()) {
            boolean covered = view.state() == JobState.SEALED || view.state() == JobState.RECOVERY || view.finishing().getBoolean("closed");
            boolean holding = !covered && paddlePose != null;
            float tx = (float) mirror(REST_TIP.x), ty = (float) REST_TIP.y, tz = (float) REST_TIP.z;
            if (holding) {
                tx = (float) (WorkshopParts.KETTLE_CX + paddlePose[0] * WorkshopParts.KETTLE_HX);
                tz = (float) (WorkshopParts.KETTLE_CZ + paddlePose[1] * WorkshopParts.KETTLE_HZ);
                boolean deep = paddlePose.length > 3 && paddlePose[3] > 0;
                ty = paddlePose[2] > 0 ? (deep ? WorkshopParts.KETTLE_FLOOR + 0.35F : (float) surfaceY - 0.9F) : (float) surfaceY + 1.6F;
                ty = Math.max(WorkshopParts.KETTLE_FLOOR + 0.3F, ty);
            }
            boolean local = pos.equals(com.otectus.immersivebrewing.client.presentation.PresentationScope.localFocus()) && ClientWorkshop.tool() == WorkshopParts.K_PADDLE;
            // Closing the mouth seats the paddle in its external rest immediately, clear of the fitted cover.
            paddleMotion.update(holding, tx, ty, tz, local, covered ? 0 : motion);
            Vec3 shaft = slerp(REST_SHAFT, lean(HELD_SHAFT, paddleMotion), paddleMotion.held);
            Vec3 tip = new Vec3(paddleMotion.x, paddleMotion.y, paddleMotion.z);
            drawPaddle(pose, buffers, level, paddle, tip, shaft, light);
            if (holding && paddleMotion.held > 0.1F && ty > (servings > 0.02 ? surfaceY : WorkshopParts.KETTLE_FLOOR)) {
                double refY = servings > 0.02 ? surfaceY : WorkshopParts.KETTLE_FLOOR;
                WorkshopRenderBits.contactShadow(pose, buffers, tip.x, refY, tip.z, tip.y - refY, 0.9, light);
            }
            if (holding) {
                UUID holder = view.holderId(WorkshopParts.K_PADDLE);
                if (holder == null && local && Minecraft.getInstance().player != null) holder = Minecraft.getInstance().player.getUUID();
                ApparatusBits.arm(pose, buffers, holder, tip.add(shaft.scale(10.5)), ARM_TOWARD, light);
            }
        } else {
            ItemStack ghost = WorkshopTargets.ghost(view, WorkshopParts.K_PADDLE);
            if (!ghost.isEmpty()) ApparatusBits.ghost(pose, buffers, level, ghost, mirror(1.4), 10.5, 9.0, 0.45F, 0, time);
        }

        // The dose tray: cups while a batch owns the doses, the loading positions (and what the page still needs) otherwise.
        if (view.physical()) {
            CompoundTag process = brewing ? k : view.finishing();
            int steps = process.getByte("steps"), doses = process.getByte("doses");
            for (int i = 0; i < Math.min(steps, WorkshopParts.MAX_CUPS); i++) {
                int part = WorkshopParts.K_CUP + i;
                var cup = WorkshopParts.get(WorkshopKind.KETTLE, part);
                double cx = cup.cx(), cz = cup.cz();
                boolean next = i == doses;
                double lift = next && !WorkshopTransfers.away(pos, part) ? (Math.sin((time + partialTick) * 0.15) + 1) * 0.12 * motion : 0;
                if (WorkshopTransfers.away(pos, part)) continue;
                drawCup(pose, buffers, level, i >= doses ? WorkshopTargets.doseItem(view, i) : ItemStack.EMPTY, cx, 4.4 + lift, cz, next, light);
            }
        } else {
            for (int i = 0; i < BrewersKettleBlockEntity.TRAY_SIZE; i++) {
                int part = WorkshopParts.K_TRAY + i;
                var spot = WorkshopParts.get(WorkshopKind.KETTLE, part);
                if (WorkshopTransfers.away(pos, part)) continue;
                ItemStack s = be.inventory().getStackInSlot(BrewersKettleBlockEntity.TRAY + i);
                if (!s.isEmpty()) WorkshopRenderBits.item(pose, buffers, level, s, spot.cx(), 4.55, spot.cz(), 0.13F, 0, 90, light, 100 + i);
                else {
                    ItemStack ghost = WorkshopTargets.ghost(view, part);
                    if (!ghost.isEmpty()) ApparatusBits.ghost(pose, buffers, level, ghost, spot.cx(), 4.6, spot.cz(), 0.13F, 90, time);
                }
            }
        }

        // The burner: a brass dial on the ceramic deck, stepped glowing ember bed, and scaled flame at the grate.
        int burner = brewing ? k.getByte("burner") : 0;
        float flame = brewing ? k.getByte("flame") / 100F : 0;
        drawBurnerSteps(pose, buffers, k, light);
        if (burner > 0) {
            drawEmberSlits(pose, buffers, burner);
        }
        float flameYaw = be.getBlockState().getValue(StationBlock.FACING).toYRot()
                - Minecraft.getInstance().gameRenderer.getMainCamera().getYRot();
        drawFlame(pose, buffers, burner, flame, time, partialTick, motion, flameYaw);
        ItemStack fuel = be.inventory().getStackInSlot(BrewersKettleBlockEntity.FUEL);
        if (!fuel.isEmpty() || be.fuelCharges() > 0) {
            int fuelLight = be.fuelCharges() > 0 && burner > 0 ? BrewingPalette.FULL_BRIGHT : light;
            WorkshopRenderBits.sheetBox(pose, buffers, RenderBits.kettleSheet(), 1.8, 2.3, 1.4, 3.8, 3.2, 2.5,
                    56, 32, 64, 40, SHEET_W, SHEET_H, BrewingPalette.WHITE, fuelLight);
        }
        if (!fuel.isEmpty()) WorkshopRenderBits.item(pose, buffers, level, fuel, 2.8, 4.7, 1.9, 0.1F, 0, 90, light, 140);
        else {
            ItemStack ghost = WorkshopTargets.ghost(view, WorkshopParts.K_FUEL);
            if (!ghost.isEmpty()) ApparatusBits.ghost(pose, buffers, level, ghost, 2.8, 4.9, 1.9, 0.12F, 90, time);
        }

        // The spout carriage slides along its pipe to the bottle being filled; its valve opens while an accepted fill flows.
        float carriage = WorkshopTransfers.carriageX(pos);
        boolean spouting = false;
        for (int i = 0; i < BrewersKettleBlockEntity.RACK_SIZE && !spouting; i++) spouting = WorkshopTransfers.filling(pos, WorkshopParts.K_RACK + i) > 0;

        // Lid: leaning behind, tied over the mouth when sealed (linen + wax) or held for recovery (dull red), fitted when finishing.
        JobState state = view.state();
        boolean covered = state == JobState.SEALED || state == JobState.RECOVERY || view.finishing().getBoolean("closed");
        int fuelState = be.fuelCharges() + fuel.getCount() * 100;
        // The knob, fuel door, carriage, nozzle valve, lid and recipe leaf are a GeckoLib rig (ADR-7); plain sheet parts are fallback.
        boolean rigged = com.otectus.immersivebrewing.client.presentation.geo.BrewingRigs.kettle(be, pose, buffers, light, burner,
                KettleProcess.BURNER_STEPS, carriage, spouting, !covered, covered ? 1 : 0, view.setup().getByte("page"), fuelState);
        if (!rigged) {
            drawBurnerKnob(pose, buffers, burner, light);
            drawCarriage(pose, buffers, carriage, light);
            drawLidFallback(pose, buffers, covered, light);
        }
        if (state == JobState.SEALED || state == JobState.RECOVERY) {
            drawLidSeal(pose, buffers, state == JobState.RECOVERY, light);
        }

        // The recipe page on the book stand, and the by-products in their basket.
        drawBook(pose, buffers, level, view, light, time, far);
        for (int i = 0; i < BrewersKettleBlockEntity.BYPRODUCT_SIZE; i++) {
            WorkshopRenderBits.item(pose, buffers, level, be.inventory().getStackInSlot(BrewersKettleBlockEntity.BYPRODUCT + i), 1.2, 4.6, 12.4 + i * 1.1,
                    0.12F, 0, 90, light, 130 + i);
        }

        // Everything moving through the scene: lifted, carried, tipping, pouring, returning, settling.
        drawTransfers(be, view, pose, buffers, level, surface, (float) surfaceY, light, motion);
    }

    private static int finishingPortion(WorkshopTargets.View view, int slot) {
        byte[] slots = view.finishing().getByteArray("slots");
        for (int i = 0; i < slots.length; i++) if (slots[i] == slot) return i;
        return -1;
    }

    /** The liquid's colour: the reaction's stage colours as it progresses, keeping profile tint off completed/bottled states (§5.1). */
    private static int liquidColor(WorkshopTargets.View view, CompoundTag k, PresentationProfiles.Profile profile) {
        int[] colors = view.snapshot().getIntArray("stageColors");
        int doses = k.getByte("doses");
        double progress = k.getByte("progress") / 100.0;
        boolean reacting = k.getByte("stage") == KettleProcess.Stage.REACTING.ordinal() && k.getByte("finalized") == 0;
        int[] pair = com.otectus.immersivebrewing.blockentity.StationPresentations.colorPair(colors, doses, reacting);
        int color = reacting ? WorkshopRenderBits.mix(pair[0], pair[1], progress) : pair[1];
        if (profile.tinted() && doses > 0 && reacting) color = WorkshopRenderBits.mix(color, profile.tint(), 0.35 * progress);
        return color;
    }

    // ---- the liquid ----

    /** The surface mesh: the height field over the interior, lighter on crests and darker in hollows. */
    private static void liquid(PoseStack pose, MultiBufferSource buffers, KettleSurface s, float y, int argb, int light, long time, float partialTick,
                               double motion, boolean flat) {
        VertexConsumer vc = buffers.getBuffer(RenderBits.translucent());
        TextureAtlasSprite sprite = RenderBits.brewStill();
        Matrix4f m = pose.last().pose();
        float x0 = KettleSurface.x0(), x1 = KettleSurface.x1(), z0 = KettleSurface.z0(), z1 = KettleSurface.z1();
        float a = (argb >>> 24) / 255F, r = (argb >> 16 & 0xFF) / 255F, g = (argb >> 8 & 0xFF) / 255F, b = (argb & 0xFF) / 255F;
        float lipCeiling = WorkshopParts.KETTLE_NEAR_RIM - 0.12F;
        if (flat) {
            float cy = Math.min(lipCeiling, y);
            vertex(vc, m, sprite, x0, cy, z0, r, g, b, a, 0, light);
            vertex(vc, m, sprite, x0, cy, z1, r, g, b, a, 0, light);
            vertex(vc, m, sprite, x1, cy, z1, r, g, b, a, 0, light);
            vertex(vc, m, sprite, x1, cy, z0, r, g, b, a, 0, light);
            return;
        }
        int nx = KettleSurface.NX, nz = KettleSurface.NZ;
        for (int j = 0; j < nz - 1; j++) {
            for (int i = 0; i < nx - 1; i++) {
                float xa = x0 + (x1 - x0) * i / (nx - 1), xb = x0 + (x1 - x0) * (i + 1) / (nx - 1);
                float za = z0 + (z1 - z0) * j / (nz - 1), zb = z0 + (z1 - z0) * (j + 1) / (nz - 1);
                float h00 = s.height(i, j), h01 = s.height(i, j + 1), h11 = s.height(i + 1, j + 1), h10 = s.height(i + 1, j);
                vertex(vc, m, sprite, xa, Math.min(lipCeiling, y + h00), za, r, g, b, a, h00, light);
                vertex(vc, m, sprite, xa, Math.min(lipCeiling, y + h01), zb, r, g, b, a, h01, light);
                vertex(vc, m, sprite, xb, Math.min(lipCeiling, y + h11), zb, r, g, b, a, h11, light);
                vertex(vc, m, sprite, xb, Math.min(lipCeiling, y + h10), za, r, g, b, a, h10, light);
            }
        }
    }

    /** 1-texel dark depth cue where liquid meets the vessel walls. */
    private static void drawDepthCue(PoseStack pose, MultiBufferSource buffers, float y, int rgb, int alpha, int light) {
        int rim = BrewingPalette.withAlpha(RenderBits.darken(rgb, 0.55F), Math.min(230, alpha + 30));
        float x0 = KettleSurface.x0(), x1 = KettleSurface.x1(), z0 = KettleSurface.z0(), z1 = KettleSurface.z1();
        TextureAtlasSprite white = ApparatusBits.common();
        // Single top quads lifted 0.02 model pixels clear of the liquid surface (§5.1).
        float top = y + 0.02F;
        WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x0, z0, x1, z0 + 0.35, top, 0, 16, 8, 24, 32, 32, rim, light);
        WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x0, z1 - 0.35, x1, z1, top, 0, 16, 8, 24, 32, 32, rim, light);
        WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x0, z0 + 0.35, x0 + 0.35, z1 - 0.35, top, 0, 16, 8, 24, 32, 32, rim, light);
        WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x1 - 0.35, z0 + 0.35, x1, z1 - 0.35, top, 0, 16, 8, 24, 32, 32, rim, light);
    }

    /** Fading wet line on the inner wall when liquid level drops after pouring or bottling. */
    private static void drawWetBand(PoseStack pose, MultiBufferSource buffers, float y, int argb, int light) {
        TextureAtlasSprite white = ApparatusBits.common();
        float x0 = KettleSurface.x0(), x1 = KettleSurface.x1(), z0 = KettleSurface.z0(), z1 = KettleSurface.z1();
        WorkshopRenderBits.translucentSheetBox(pose, buffers, white, x0 + 0.05, y - 0.15, z0 + 0.05, x1 - 0.05, y + 0.12, z0 + 0.12,
                0, 16, 8, 24, 32, 32, argb, light);
        WorkshopRenderBits.translucentSheetBox(pose, buffers, white, x0 + 0.05, y - 0.15, z1 - 0.12, x1 - 0.05, y + 0.12, z1 - 0.05,
                0, 16, 8, 24, 32, 32, argb, light);
    }

    /** Stationary shape-coded heat indicator (§5.1): separated ticks (low), paired brackets (ideal), broken foam ring (excess). */
    private static void drawHeatBandCue(PoseStack pose, MultiBufferSource buffers, CompoundTag k, float y, int light) {
        if (!k.contains("idealLow") || !k.contains("idealHigh")) return;
        int stage = k.getByte("stage");
        if (stage == KettleProcess.Stage.CHARGING.ordinal() || stage == KettleProcess.Stage.READY.ordinal()) return;
        double temp = k.getByte("temp") / 100.0;
        double low = k.getByte("idealLow") / 100.0;
        double high = k.getByte("idealHigh") / 100.0;
        if (stage == KettleProcess.Stage.RESTING.ordinal()) {
            high = k.contains("restMax") ? k.getByte("restMax") / 100.0 : high;
            low = 0.0;
        }
        TextureAtlasSprite white = ApparatusBits.common();
        float top = y + 0.04F;
        float x0 = KettleSurface.x0() + 0.55F, x1 = KettleSurface.x1() - 0.55F;
        float z0 = KettleSurface.z0() + 0.55F, z1 = KettleSurface.z1() - 0.55F;
        if (temp < low) {
            // Low heat: separated ticks along the near rim
            int col = BrewingPalette.withAlpha(BrewingPalette.SLATE_4, 155);
            for (int i = 0; i < 4; i++) {
                float tx = Mth.lerp((i + 0.5F) / 4F, x0, x1);
                WorkshopRenderBits.translucentSheetTop(pose, buffers, white, tx - 0.25, z0, tx + 0.25, z0 + 0.18, top,
                        0, 16, 8, 24, 32, 32, col, light);
            }
        } else if (temp <= high) {
            // Ideal range: paired brackets framing the center along the near and far sides
            int col = BrewingPalette.withAlpha(BrewingPalette.BRASS_4, 150);
            WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x0, z0, x0 + 0.9, z0 + 0.18, top, 0, 16, 8, 24, 32, 32, col, light);
            WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x0, z0, x0 + 0.18, z0 + 0.9, top, 0, 16, 8, 24, 32, 32, col, light);
            WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x1 - 0.9, z0, x1, z0 + 0.18, top, 0, 16, 8, 24, 32, 32, col, light);
            WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x1 - 0.18, z0, x1, z0 + 0.9, top, 0, 16, 8, 24, 32, 32, col, light);
        } else {
            // Excess heat: broken foam ring segments around all four edges
            int col = BrewingPalette.withAlpha(BrewingPalette.PAPER_3, 185);
            for (int i = 0; i < 3; i++) {
                float sx = Mth.lerp((i + 0.2F) / 3F, x0, x1), ex = Mth.lerp((i + 0.72F) / 3F, x0, x1);
                WorkshopRenderBits.translucentSheetTop(pose, buffers, white, sx, z0, ex, z0 + 0.24, top, 0, 16, 8, 24, 32, 32, col, light);
                WorkshopRenderBits.translucentSheetTop(pose, buffers, white, sx, z1 - 0.24, ex, z1, top, 0, 16, 8, 24, 32, 32, col, light);
            }
            for (int i = 0; i < 3; i++) {
                float sz = Mth.lerp((i + 0.2F) / 3F, z0, z1), ez = Mth.lerp((i + 0.72F) / 3F, z0, z1);
                WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x0, sz, x0 + 0.24, ez, top, 0, 16, 8, 24, 32, 32, col, light);
                WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x1 - 0.24, sz, x1, ez, top, 0, 16, 8, 24, 32, 32, col, light);
            }
        }
    }

    /** Still clear ring on ready liquid plus optional slow pale sheen sweep when motion is active (§5.1). */
    private static void drawSettledSheen(PoseStack pose, MultiBufferSource buffers, float y, long time, float partialTick, double motion, int light) {
        TextureAtlasSprite white = ApparatusBits.common();
        float x0 = KettleSurface.x0() + 0.65F, x1 = KettleSurface.x1() - 0.65F;
        float z0 = KettleSurface.z0() + 0.65F, z1 = KettleSurface.z1() - 0.65F;
        float ringY = y + 0.025F;
        int ring = BrewingPalette.withAlpha(BrewingPalette.GLASS_GLINT, 130);
        // Stationary clear ring persists even under reduced motion
        WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x0, z0, x1, z0 + 0.22, ringY, 0, 16, 8, 24, 32, 32, ring, light);
        WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x0, z1 - 0.22, x1, z1, ringY, 0, 16, 8, 24, 32, 32, ring, light);
        WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x0, z0 + 0.22, x0 + 0.22, z1 - 0.22, ringY, 0, 16, 8, 24, 32, 32, ring, light);
        WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x1 - 0.22, z0 + 0.22, x1, z1 - 0.22, ringY, 0, 16, 8, 24, 32, 32, ring, light);
        if (motion > 0) {
            double phase = ((time + partialTick) * 0.03 * motion) % 1.0;
            float z = Mth.lerp((float) phase, z0 + 0.25F, z1 - 0.25F);
            int sheen = BrewingPalette.withAlpha(BrewingPalette.CERAMIC_4, 90);
            WorkshopRenderBits.translucentSheetTop(pose, buffers, white, x0 + 0.25, z - 0.25, x1 - 0.25, z + 0.25, y + 0.035F,
                    0, 16, 8, 24, 32, 32, sheen, light);
        }
    }

    /** Faint brass arc on the surface suggesting stirring when guidance is active. */
    private static void drawStirGuideArc(PoseStack pose, MultiBufferSource buffers, float y, long time, float partialTick, double motion) {
        int color = BrewingPalette.withAlpha(BrewingPalette.BRASS_4, 130);
        double offset = motion > 0 ? (time + partialTick) * 0.08 : 0;
        for (int i = 0; i < 6; i++) {
            double a = offset + i * 0.45;
            double px = WorkshopParts.KETTLE_CX + Math.cos(a) * 2.2;
            double pz = WorkshopParts.KETTLE_CZ + Math.sin(a) * 2.6;
            ApparatusBits.clearBox(pose, buffers, ApparatusBits.common(), px - 0.22, y + 0.05, pz - 0.22,
                    px + 0.22, y + 0.08, pz + 0.22, color, BrewingPalette.FULL_BRIGHT);
        }
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, TextureAtlasSprite sprite, float x, float y, float z, float r, float g, float b, float a,
                               float h, int light) {
        float shade = Mth.clamp(1 + h * 0.9F, 0.7F, 1.3F);
        vc.addVertex(m, x / 16F, y / 16F, z / 16F).setColor(Math.min(1, r * shade), Math.min(1, g * shade), Math.min(1, b * shade), a)
                .setUv(sprite.getU(x / 16F), sprite.getV(z / 16F)).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-h * 0.4F, 1, 0);
    }

    /**
     * The reaction family in the material itself (handoff 8.3): what the trouble is, where it is, and how it answers
     * the paddle and the heat. Counts are bounded; reduced motion freezes the patterns but keeps them.
     */
    private static void material(PoseStack pose, MultiBufferSource buffers, KettleSurface s, CompoundTag k, ReactionFamily family, float y, long time,
                                 float partialTick, double motion, int light, PresentationProfiles.Profile profile) {
        double trouble = k.getByte("trouble") / 100.0, heat = k.getByte("heatTrouble") / 100.0, mix = k.contains("mix") ? k.getByte("mix") / 100.0 : trouble;
        double circ = k.getByte("circ") / 100.0;
        float swirl = motion > 0 ? s.swirl() : 0;
        var signature = KettleSignatureVisuals.of(FAMILY_SIGNATURE[family.ordinal()]);
        float cx = WorkshopParts.KETTLE_CX, cz = WorkshopParts.KETTLE_CZ;
        TextureAtlasSprite plain = ApparatusBits.common();
        TextureAtlasSprite sheet = RenderBits.kettleSheet();
        switch (family) {
            case LIGHT_FOAM -> {
                // Froth gathers at turbulent contact and the hot edges; it thins as the folds slow and the heat eases.
                int n = Math.max(3, (int) Math.round(Math.min(1, mix + heat) * 14));
                for (int i = 0; i < n; i++) {
                    double a = swirl * 0.6 + i * 2.399;
                    double r = 3.1 + (i % 3) * 0.5;
                    float fx = (float) (cx + Math.cos(a) * r * 0.95), fz = (float) (cz + Math.sin(a) * r * 1.1);
                    fx = Mth.clamp(fx, KettleSurface.x0() + 0.3F, KettleSurface.x1() - 0.3F);
                    fz = Mth.clamp(fz, KettleSurface.z0() + 0.3F, KettleSurface.z1() - 0.3F);
                    float sz = 0.4F + (i % 4) * 0.12F;
                    decal(pose, buffers, "foam", fx, y + s.heightAt(fx, fz) + 0.035, fz, sz * 1.8,
                            BrewingPalette.withAlpha(profile.foam(), (int) (160 + 85 * Math.min(1, mix + heat))), light);
                }
            }
            case DENSE_SEDIMENT -> {
                // Dark roasted sediment gathers on the vessel floor; a deep sweep along the bottom lifts grains into the flow.
                WorkshopRenderBits.sheetBox(pose, buffers, sheet, cx - 2.6, WorkshopParts.KETTLE_FLOOR + 0.02, cz - 3.0,
                        cx + 2.6, WorkshopParts.KETTLE_FLOOR + 0.08, cz + 3.0, 80, 32, 88, 40, SHEET_W, SHEET_H,
                        BrewingPalette.withAlpha(BrewingPalette.WHITE, 185), light);
                int n = 6 + (int) Math.round(trouble * 10);
                int grainColor = BrewingPalette.withAlpha(RenderBits.darken(signature.troubleColor(), 0.65F), 255);
                for (int i = 0; i < n; i++) {
                    double a = swirl * 0.35 + i * 1.91;
                    double r = 0.8 + (i * 37 % 10) / 10.0 * 3.2;
                    float fx = (float) (cx + Math.cos(a) * r), fz = (float) (cz + Math.sin(a) * r * 1.2);
                    float lift = (float) (1 - trouble) * (float) circ * 2.2F;
                    float fy = WorkshopParts.KETTLE_FLOOR + 0.12F + lift * ((i % 3) / 2F);
                    WorkshopRenderBits.sheetBox(pose, buffers, sheet, fx - 0.2, fy, fz - 0.2, fx + 0.2, fy + 0.16, fz + 0.2,
                            80, 32, 88, 40, SHEET_W, SHEET_H, grainColor, light);
                }
            }
            case DELICATE_SHIMMER -> {
                // Thin coherent streaks along the flow; harsh treatment breaks them into ragged pieces.
                int n = 8;
                int tint = BrewingPalette.withAlpha(signature.healthyColor(), (int) (110 + 115 * (1 - trouble)));
                for (int i = 0; i < n; i++) {
                    double a = swirl * 0.5 + i * (Math.PI * 2 / n);
                    double r = 1.4 + (i % 3) * 0.9;
                    float fx = (float) (cx + Math.cos(a) * r), fz = (float) (cz + Math.sin(a) * r * 1.2);
                    float len = (float) (1.7 * (1 - trouble) + 0.35);
                    float ang = (float) (a + Math.PI / 2 + trouble * Math.sin(i * 3.1) * 1.4);
                    streak(pose, buffers, plain, fx, y + s.heightAt(fx, fz) + 0.03F, fz, ang, len, 0.14F, tint, light);
                }
            }
            case MAGMA_STREAKS -> {
                // Thick warm ribbons that soften as warmth reaches them and fold in as they are worked.
                int n = 4 + (int) Math.round(trouble * 4);
                int tint = BrewingPalette.withAlpha(signature.troubleColor(), (int) (135 + 105 * trouble));
                for (int i = 0; i < n; i++) {
                    double a = swirl * 0.25 + i * 2.1;
                    float fx = (float) (cx + Math.cos(a) * 2.1), fz = (float) (cz + Math.sin(a) * 2.5);
                    float thick = (float) (0.24 + trouble * 0.35);
                    streak(pose, buffers, plain, fx, y + s.heightAt(fx, fz) + 0.025F, fz, (float) (a + 1.2), 2.3F, thick, tint, light);
                }
            }
            case SUSPENDED_BUBBLES -> {
                // Trapped pockets swell under the surface and break; calm movement and rest let them go.
                int n = 4 + (int) Math.round(trouble * 9);
                int bubbleColor = BrewingPalette.withAlpha(BrewingPalette.GLASS_BODY_RGB, 190);
                for (int i = 0; i < n; i++) {
                    double phase = ((time + partialTick) * 0.04 * motion + i * 0.37) % 1.0;
                    double a = i * 2.7 + swirl * 0.3;
                    float fx = (float) (cx + Math.cos(a) * (0.8 + i % 4)), fz = (float) (cz + Math.sin(a) * (1 + i % 3) * 1.2);
                    float r = (float) (0.22 + phase * 0.45 * (0.4 + trouble));
                    float by = y - 0.8F + (float) phase * 0.85F;
                    decal(pose, buffers, "bubble", fx, by, fz, r * 1.7, bubbleColor, light);
                }
            }
            case DARK_WHORLS -> {
                // Dense dark clouds trail each addition and thin out along the flow.
                int n = Math.max(3, (int) Math.round(trouble * 10));
                int whorlColor = BrewingPalette.withAlpha(BrewingPalette.LINE, (int) (110 + 120 * trouble));
                for (int i = 0; i < n; i++) {
                    double a = swirl * 0.8 + i * 0.62;
                    double r = 0.6 + i * 0.32;
                    float fx = (float) (cx + Math.cos(a) * r), fz = (float) (cz + Math.sin(a) * r * 1.25);
                    float sz = (float) (0.45 + 0.25 * (i % 3));
                    decal(pose, buffers, "foam", fx, y + s.heightAt(fx, fz) + 0.025, fz, sz * 1.5, whorlColor, light);
                }
            }
            case ALIGNING_GLINTS -> {
                // Grains dissolve, then glints line up along the flow once agitation stops.
                int n = 10;
                double order = 1 - Math.min(1, mix * 1.5 + circ * 0.6);
                int glintColor = BrewingPalette.withAlpha(BrewingPalette.BRASS_4, 210);
                for (int i = 0; i < n; i++) {
                    double a = i * 0.628 + swirl * 0.4;
                    double r = 1 + (i % 4) * 0.8;
                    float fx = (float) (cx + Math.cos(a) * r), fz = (float) (cz + Math.sin(a) * r * 1.2);
                    float ang = (float) (order * (a + Math.PI / 2) + (1 - order) * i * 1.3);
                    streak(pose, buffers, plain, fx, y + s.heightAt(fx, fz) + 0.04F, fz, ang, 0.5F, 0.1F, glintColor, light);
                }
            }
            case FLOATING_MOTES -> {
                // Light flakes ride the surface and collect at the edges until gentle surface strokes draw them under.
                int n = (int) Math.round(trouble * 14) + 3;
                int flakeTint = BrewingPalette.withAlpha(signature.healthyColor(), 225);
                for (int i = 0; i < n; i++) {
                    double a = i * 2.399 + swirl * 0.2;
                    double edge = 0.55 + 0.4 * Math.min(1, trouble * 1.5);
                    float fx = (float) (cx + Math.cos(a) * WorkshopParts.KETTLE_HX * edge), fz = (float) (cz + Math.sin(a) * WorkshopParts.KETTLE_HZ * edge);
                    decal(pose, buffers, "flake", fx, y + s.heightAt(fx, fz) + 0.035, fz, 0.45, flakeTint, light);
                }
            }
            case GENERIC -> { }
        }
        // The batch's presentation accents (bounded): glints riding the flow and motes on the surface.
        int glints = (int) Math.round(profile.glints() * 6), motes = (int) Math.round(profile.motes() * 8);
        int accentGlint = BrewingPalette.withAlpha(k.contains("accent") ? k.getInt("accent") : BrewingPalette.CERAMIC_4, 176);
        int accentMote = BrewingPalette.withAlpha(k.contains("accent") ? k.getInt("accent") : signature.healthyColor(), 192);
        for (int i = 0; i < glints; i++) {
            double a = i * 1.047 + swirl * 0.45;
            double r = 1.2 + (i % 3) * 0.9;
            float fx = (float) (cx + Math.cos(a) * r), fz = (float) (cz + Math.sin(a) * r * 1.2);
            streak(pose, buffers, plain, fx, y + s.heightAt(fx, fz) + 0.05F, fz, (float) (a + Math.PI / 2), 0.35F, 0.07F, accentGlint, light);
        }
        for (int i = 0; i < motes; i++) {
            double a = i * 2.399 + swirl * 0.25 + 0.7;
            double r = 1.0 + (i % 4) * 0.8;
            float fx = (float) (cx + Math.cos(a) * r), fz = (float) (cz + Math.sin(a) * r * 1.2);
            ApparatusBits.clearBox(pose, buffers, plain, fx - 0.12, y + s.heightAt(fx, fz), fz - 0.12, fx + 0.12, y + s.heightAt(fx, fz) + 0.05,
                    fz + 0.12, accentMote, light);
        }
        // Heat trouble over any family: a rising head of froth over the whole surface.
        if (heat > 0.08) {
            for (int i = 0; i < (int) Math.round(heat * 12); i++) {
                double fx = KettleSurface.x0() + 0.6 + (i * 1.73) % (KettleSurface.x1() - KettleSurface.x0() - 1.2);
                double fz = KettleSurface.z0() + 0.6 + (i * 2.37) % (KettleSurface.z1() - KettleSurface.z0() - 1.2);
                decal(pose, buffers, "foam", fx, y + s.heightAt((float) fx, (float) fz) + 0.065, fz, 1.25,
                        BrewingPalette.withAlpha(BrewingPalette.PAPER_3, (int) (70 + heat * 140)), light);
            }
        }
    }

    private static void decal(PoseStack pose, MultiBufferSource buffers, String kind, double x, double y, double z, double radius, int argb, int light) {
        RenderBits.decalClipped(pose, buffers, kind, (float) (x - radius) / 16F, (float) (z - radius) / 16F, (float) (x + radius) / 16F, (float) (z + radius) / 16F,
                (float) y / 16F, (KettleSurface.x0() + .02F) / 16F, (KettleSurface.z0() + .02F) / 16F, (KettleSurface.x1() - .02F) / 16F, (KettleSurface.z1() - .02F) / 16F, argb, light);
    }

    /** A thin flat streak on the surface: centre, angle (radians), length and width in model pixels. */
    private static void streak(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite, float x, float y, float z, float angle, float length,
                               float width, int argb, int light) {
        pose.pushPose();
        pose.translate(x / 16F, y / 16F, z / 16F);
        pose.mulPose(Axis.YP.rotation(-angle));
        WorkshopRenderBits.translucentSheetBox(pose, buffers, ApparatusBits.common(), -length / 2, 0, -width / 2, length / 2, 0.05, width / 2,
                0, 16, 8, 24, 32, 32, argb, light);
        pose.popPose();
    }

    /** Dose representatives riding the flow, shaped by their material tile/tint, shrinking & sinking as the dose dissolves. */
    private static void fragments(PoseStack pose, MultiBufferSource buffers, Level level, KettleSurface s, float y, int light) {
        TextureAtlasSprite plain = ApparatusBits.common();
        TextureAtlasSprite sheet = RenderBits.kettleSheet();
        int seed = 0;
        for (KettleSurface.Fragment f : s.fragments) {
            if (f.remaining < 0.04F || f.material == null) continue;
            seed++;
            float depthY = Mth.lerp(f.depth, y + s.heightAt(f.x, f.z), WorkshopParts.KETTLE_FLOOR + 0.25F);
            float size = f.size * (0.35F + 0.65F * f.remaining);
            int color = BrewingPalette.withAlpha(f.color, 255);
            switch (f.material) {
                case CRYSTAL -> {
                    float g = 0.22F * size;
                    decal(pose, buffers, "shard", f.x, Math.min(y + 0.04F, depthY + 0.1F), f.z, g * 2.0, color, light);
                    if (f.depth < 0.9F) streak(pose, buffers, plain, f.x, y + 0.03F, f.z, f.angle, 0.8F * f.remaining, 0.25F,
                            BrewingPalette.withAlpha(BrewingPalette.WHITE, 64), light);
                }
                case FIBROUS, GENERIC -> {
                    pose.pushPose();
                    pose.translate(f.x / 16F, depthY / 16F, f.z / 16F);
                    pose.mulPose(Axis.YP.rotation(f.angle));
                    pose.mulPose(Axis.XP.rotationDegrees(90));
                    float sc = 0.075F * size;
                    pose.scale(sc, sc, sc);
                    Minecraft.getInstance().getItemRenderer().renderStatic(f.item, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, level, seed);
                    pose.popPose();
                    if (f.material == PresentationProfiles.Arrival.FIBROUS) {
                        streak(pose, buffers, plain, f.x, y + 0.025F, f.z, f.angle + 1.57F, 1.2F * f.remaining, 0.3F,
                                BrewingPalette.withAlpha(f.color, 80), light);
                    }
                }
                case PASTE -> streak(pose, buffers, plain, f.x, depthY + 0.05F, f.z, f.angle, 1.6F * size, 0.5F * size,
                        BrewingPalette.withAlpha(f.color, 224), light);
                case LIQUID -> {
                    float r = 0.6F + (1 - f.remaining) * 2.2F;
                    decal(pose, buffers, "foam", f.x, y + .03F, f.z, r,
                            BrewingPalette.withAlpha(f.color, (int) (160 * f.remaining)), light);
                }
                case PARTICULATE -> {
                    int grainTint = BrewingPalette.withAlpha(f.color, 224);
                    for (int i = 0; i < 3; i++) {
                        float ox = (float) Math.cos(f.angle + i * 2.1) * 0.45F, oz = (float) Math.sin(f.angle + i * 2.1) * 0.45F;
                        WorkshopRenderBits.sheetBox(pose, buffers, sheet, f.x + ox - 0.14, depthY, f.z + oz - 0.14, f.x + ox + 0.14, depthY + 0.1,
                                f.z + oz + 0.14, 80, 32, 88, 40, SHEET_W, SHEET_H, grainTint, light);
                    }
                }
            }
        }
    }

    /** Heat shows first in the flame, then as bubbles breaking at the surface (the height field carries their rings). */
    private static void renderHeat(PoseStack pose, MultiBufferSource buffers, KettleSurface s, int band, float y, long time, float partialTick,
                                   double motion, int light, double bubbles) {
        if (band < 1) return;
        int rings = (int) Math.round(band * 2 * (0.5 + bubbles));
        double t = (time + partialTick) * 0.25 * motion;
        for (int i = 0; i < rings; i++) {
            double phase = (t + i * 1.7) % 4.0 / 4.0;
            float x = (float) (KettleSurface.x0() + 1 + ((i * 53) % 60) / 10.0), z = (float) (KettleSurface.z0() + 1 + ((i * 29) % 80) / 10.0);
            double r = 0.15 + phase * (0.25 + band * 0.12);
            int alpha = (int) ((1 - phase) * (60 + band * 25));
            decal(pose, buffers, "bubble", x, y + s.heightAt(x, z) + 0.045, z, r * 1.5,
                    BrewingPalette.withAlpha(BrewingPalette.GLASS_BODY_RGB, alpha), light);
        }
    }

    // ---- tools, cups, controls ----

    /** A paddle as an object: shaft and blade sampling station_kettle.png (item model kept for modded paddles). */
    private static void drawPaddle(PoseStack pose, MultiBufferSource buffers, Level level, ItemStack paddle, Vec3 tip, Vec3 shaft, int light) {
        boolean iron = paddle.is(ModItems.IRON_BREWING_PADDLE.get());
        boolean wooden = paddle.is(ModItems.WOODEN_BREWING_PADDLE.get());
        pose.pushPose();
        pose.translate(tip.x / 16, tip.y / 16, tip.z / 16);
        pose.mulPose(new org.joml.Quaternionf().rotationTo(new org.joml.Vector3f(0, 1, 0), new org.joml.Vector3f((float) shaft.x, (float) shaft.y, (float) shaft.z)));
        if (!iron && !wooden) {
            pose.translate(0, 6 / 16F, 0);
            pose.scale(0.55F, 0.55F, 0.55F);
            Minecraft.getInstance().getItemRenderer().renderStatic(paddle, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, level, 7);
            pose.popPose();
            return;
        }
        TextureAtlasSprite sheet = RenderBits.kettleSheet();
        float bladeU = iron ? 72 : 64;
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.9, 0, -0.22, 0.9, 0.65, 0.22, bladeU, 36, bladeU + 8, 44, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -1.25, 0.65, -0.22, 1.25, 3.5, 0.22, bladeU, 34, bladeU + 8, 42, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.9, 3.5, -0.22, 0.9, 4.15, 0.22, bladeU, 32, bladeU + 8, 36, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.4, 4.15, -0.4, 0.4, 13.0, 0.4, 64, 32, 72, 48, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.48, 9.8, -0.48, 0.48, 12.2, 0.48, 64, 34, 72, 46, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        pose.popPose();
    }

    /** Shared ceramic dose cup with reagent mound/tint on top. */
    private static void drawCup(PoseStack pose, MultiBufferSource buffers, Level level, ItemStack dose, double cx, double y, double cz, boolean next, int light) {
        int color = dose.isEmpty() ? BrewingPalette.PAPER_1 : PresentationProfiles.reagent(dose).color();
        ApparatusBits.doseCup(pose, buffers, cx, y, cz, !dose.isEmpty(), color, 0.78F, light);
        if (!dose.isEmpty()) {
            WorkshopRenderBits.item(pose, buffers, level, dose, cx, y + 1.42, cz, 0.095F, 0, 90, light, 80);
        }
    }

    /** The burner dial's brass ticks and optional guidance notch; the knob itself is the rig's. */
    private static void drawBurnerSteps(PoseStack pose, MultiBufferSource buffers, CompoundTag k, int light) {
        double cx = 13.9, cz = 1.9, y = 5.02;
        int low = k.contains("idealLow") ? (int) Math.round(k.getByte("idealLow") / 100.0 * KettleProcess.BURNER_STEPS) : -1;
        int high = k.contains("idealHigh") ? (int) Math.round(k.getByte("idealHigh") / 100.0 * KettleProcess.BURNER_STEPS) : -1;
        boolean showGuide = ClientConfig.guidance() != ClientConfig.Guidance.MINIMAL;
        TextureAtlasSprite sheet = RenderBits.kettleSheet();
        for (int s = 0; s <= KettleProcess.BURNER_STEPS; s++) {
            double a = Math.toRadians(-135 + s * (270.0 / KettleProcess.BURNER_STEPS));
            boolean ideal = s >= low && s <= high && low >= 0;
            double r0 = 1.05, r1 = ideal ? 1.45 : 1.3;
            double mx = cx + Math.sin(a) * (r0 + r1) / 2, mz = cz - Math.cos(a) * (r0 + r1) / 2;
            boolean highlight = ideal && showGuide;
            WorkshopRenderBits.sheetBox(pose, buffers, sheet, mx - 0.09, y, mz - 0.09, mx + 0.09, y + 0.06, mz + 0.09,
                    highlight ? 104 : 48, highlight ? 32 : 0, highlight ? 112 : 56, highlight ? 40 : 8,
                    SHEET_W, SHEET_H, BrewingPalette.WHITE, highlight ? BrewingPalette.FULL_BRIGHT : light);
        }
    }

    /** Glowing ember bed behind the firebox's 3 front slits scaled smoothly across burner steps 1..8. */
    private static void drawEmberSlits(PoseStack pose, MultiBufferSource buffers, int burner) {
        float brightness = 0.45F + 0.55F * (Mth.clamp(burner, 1, KettleProcess.BURNER_STEPS) / (float) KettleProcess.BURNER_STEPS);
        int emberTint = BrewingPalette.withAlpha(BrewingPalette.darken(BrewingPalette.WHITE, brightness), 255);
        // Overlay only the front of the baked ember bed at z=2. A box's top face overlaps the grate tops at y=4.8.
        RenderBits.opaqueNorthFace(pose, buffers, RenderBits.emberBed(), 5 / 16F, 2.8F / 16F, 11 / 16F, 4.8F / 16F, 1.875F / 16F,
                5, 8, 11, 10, emberTint, BrewingPalette.FULL_BRIGHT);
    }

    /** The plain burner knob (fallback when rig unavailable). */
    private static void drawBurnerKnob(PoseStack pose, MultiBufferSource buffers, int burner, int light) {
        double cx = 13.5, cz = 1.9, y = 5.0;
        pose.pushPose();
        pose.translate(cx / 16, y / 16, cz / 16);
        pose.mulPose(Axis.YP.rotationDegrees(-(-135F + burner * (270F / KettleProcess.BURNER_STEPS))));
        TextureAtlasSprite sheet = RenderBits.kettleSheet();
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -1.0, 0, -1.0, 1.0, 1.0, 1.0, 32, 32, 40, 48, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.5, 1.0, -1.0, 0.5, 1.5, 0.0, 40, 32, 48, 40, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        pose.popPose();
    }

    /** Flame tongues scaled in count (2..5) and height with burner heat band. */
    private static void drawFlame(PoseStack pose, MultiBufferSource buffers, int burner, float flame, long time, float partialTick, double motion, float yaw) {
        if (flame < 0.03F || burner <= 0) return;
        flame = Mth.clamp(flame, 0, 1);
        int band = Math.min(4, (burner + 1) / 2);
        int count = Math.min(5, Math.max(2, 1 + band));
        float t = (time + partialTick) * 0.22F;
        for (int i = 0; i < count; i++) {
            float x = 8.0F + (i - (count - 1) * 0.5F) * 1.1F;
            float flicker = 1 + (float) motion * (.065F * Mth.sin(t + i * 1.9F) + .025F * Mth.sin(t * 1.7F + i));
            float height = (.85F + flame * 2.65F) * (i % 2 == 0 ? .92F : 1F) * flicker;
            pose.pushPose();
            pose.translate(x / 16F, 2.65F / 16F, 1.7F / 16F);
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            RenderBits.uprightPlane(pose, buffers, "flame", (1.2F + flame * .3F) / 16F, height / 16F,
                    BrewingPalette.WHITE, BrewingPalette.FULL_BRIGHT);
            pose.popPose();
        }
    }

    /** The spout's carriage fallback (when rig unavailable). */
    private static void drawCarriage(PoseStack pose, MultiBufferSource buffers, float x, int light) {
        TextureAtlasSprite sheet = RenderBits.kettleSheet();
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, x - 1.0, 8.8, 0.5, x + 1.0, 10.4, 2.5, 16, 32, 24, 48, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, x - 0.5, 9.2, -1.5, x + 0.5, 10.2, 0.5, 16, 36, 24, 48, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, x - 0.5, WorkshopParts.SPOUT_OUTLET_Y, -1.6, x + 0.5, 9.5, -0.6, 24, 32, 32, 48, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
    }

    /** Fallback 3D stepped copper lid when the GeckoLib rig is unavailable (seated on top or leaning behind). */
    private static void drawLidFallback(PoseStack pose, MultiBufferSource buffers, boolean covered, int light) {
        TextureAtlasSprite sheet = RenderBits.kettleSheet();
        pose.pushPose();
        if (covered) {
            pose.translate(0, 0, -11.0 / 16);
        } else {
            pose.translate(7.0 / 16, 12.0 / 16, 15.0 / 16);
            pose.mulPose(Axis.XP.rotationDegrees(-80));
            pose.translate(-7.0 / 16, -12.0 / 16, -15.0 / 16);
        }
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 2.5, 12.0, 15.5, 11.5, 13.0, 24.5, 0, 32, 9, 41, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 3.5, 12.0, 14.5, 10.5, 13.0, 15.5, 1, 32, 8, 33, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 3.5, 12.0, 24.5, 10.5, 13.0, 25.5, 1, 46, 8, 47, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 3.5, 13.0, 16.0, 10.5, 14.0, 24.0, 1, 33, 8, 41, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 5.0, 14.0, 19.5, 6.0, 15.0, 20.5, 80, 0, 81, 1, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 8.0, 14.0, 19.5, 9.0, 15.0, 20.5, 80, 0, 81, 1, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 5.0, 15.0, 19.5, 9.0, 16.0, 20.5, 64, 8, 68, 9, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        pose.popPose();
    }

    /** Woven linen seal sash and raised 3D crimson wax medallion draped over the seated copper lid. */
    private static void drawLidSeal(PoseStack pose, MultiBufferSource buffers, boolean recovery, int light) {
        TextureAtlasSprite sheet = RenderBits.kettleSheet();
        int tint = recovery ? BrewingPalette.EMBER_0 : BrewingPalette.WHITE;
        // Linen sash segments threading cleanly under the brass/walnut handle arch (x=6.1..7.9)
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 6.1, 10.8, 2.9, 7.9, 13.12, 3.55, 112, 8, 124, 16, SHEET_W, SHEET_H, tint, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 6.1, 13.0, 3.5, 7.9, 13.14, 5.05, 112, 8, 124, 16, SHEET_W, SHEET_H, tint, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 6.1, 13.0, 4.92, 7.9, 14.14, 5.08, 112, 8, 124, 16, SHEET_W, SHEET_H, tint, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 6.1, 14.0, 4.92, 7.9, 14.14, 13.08, 112, 8, 124, 16, SHEET_W, SHEET_H, tint, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 6.1, 13.0, 12.92, 7.9, 14.14, 13.08, 112, 8, 124, 16, SHEET_W, SHEET_H, tint, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 6.1, 13.0, 12.95, 7.9, 13.14, 14.5, 112, 8, 124, 16, SHEET_W, SHEET_H, tint, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 6.1, 10.8, 14.45, 7.9, 13.12, 15.1, 112, 8, 124, 16, SHEET_W, SHEET_H, tint, light);
        // Raised 3D crimson wax medallion on the front lid shelf & front rim clasp
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 6.35, 13.12, 3.85, 7.65, 13.40, 4.85, 124, 8, 128, 12, SHEET_W, SHEET_H, tint, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 6.45, 11.4, 2.82, 7.55, 12.5, 3.05, 124, 8, 128, 12, SHEET_W, SHEET_H, tint, light);
    }

    // ---- the recipe page (handoff 6.2: the batch a tipped bottle starts, in icons first and words on hover) ----

    private static void drawBook(PoseStack pose, MultiBufferSource buffers, Level level, WorkshopTargets.View view, int light, long time, boolean far) {
        pose.pushPose();
        pose.translate(0, 0, 0.5 / 16F);
        pose.translate(14 / 16F, 8.5 / 16F, 13.5 / 16F);
        pose.mulPose(Axis.XP.rotationDegrees(-22.5F));
        pose.translate(-14 / 16F, -8.5 / 16F, -13.5 / 16F);
        if (far) {
            pose.popPose();
            return;
        }
        double top = 9.02;
        ItemStack output = view.state() == null ? WorkshopTargets.pageOutput(view) : WorkshopTargets.jobOutput(view);
        CompoundTag page = view.setup();
        if (!output.isEmpty()) {
            WorkshopRenderBits.item(pose, buffers, level, output, 13.25, top, 14.1, 0.085F, 0, 90, light, 150);
            int servings = view.state() == null ? page.getByte("servings") : view.kettle().getByteArray("portions").length;
            ApparatusBits.text(pose, buffers, Component.literal("×" + servings), 13.25, top + 0.02, 12.9, 0.55F, BrewingPalette.WALNUT_0, true, light);
            boolean ready = view.state() != null || page.getBoolean("ready");
            ApparatusBits.text(pose, buffers, Component.literal(ready ? "✔" : "✘"), 13.25, top + 0.02, 12.25, 0.5F,
                    ready ? BrewingPalette.PATINA_0 : BrewingPalette.EMBER_0, true, light);
        } else if (view.state() == null) {
            ApparatusBits.text(pose, buffers, Component.literal("?"), 13.25, top + 0.02, 13.6, 1.2F, BrewingPalette.WALNUT_2, true, light);
        }
        // Quality reward pips (1..5 brass pips) on completion while finished bottles wait
        if (view.state() == null && view.be() instanceof BrewersKettleBlockEntity kettle && kettle.lastResult() != null) {
            boolean anyRackFinished = false;
            for (int s = 0; s < BrewersKettleBlockEntity.RACK_SIZE; s++) {
                if (kettle.finishedAt(BrewersKettleBlockEntity.RACK + s)) {
                    anyRackFinished = true;
                    break;
                }
            }
            if (anyRackFinished) {
                int q = kettle.lastResult().quality();
                int pips = q >= 90 ? 5 : q >= 75 ? 4 : q >= 60 ? 3 : q >= 40 ? 2 : 1;
                TextureAtlasSprite sheet = RenderBits.kettleSheet();
                for (int p = 0; p < pips; p++) {
                    double px = 12.6 + p * 0.48;
                    WorkshopRenderBits.sheetBox(pose, buffers, sheet, px, top + 0.01, 11.75, px + 0.34, top + 0.14, 12.1,
                            96, 32, 104, 40, SHEET_W, SHEET_H, BrewingPalette.WHITE, BrewingPalette.FULL_BRIGHT);
                }
            }
        }
        ListTag ids = view.state() == null ? page.getList("steps", Tag.TAG_STRING) : view.snapshot().getList("doseItems", Tag.TAG_STRING);
        byte[] counts = page.getByteArray("counts");
        int done = view.state() == null ? -1 : view.kettle().contains("doses") ? view.kettle().getByte("doses") : view.finishing().getByte("doses");
        int rows = Math.min(3, ids.size());
        int first = done < 0 ? 0 : Math.min(Math.max(0, done - 1), Math.max(0, ids.size() - rows));
        for (int row = 0; row < rows; row++) {
            int i = first + row;
            ResourceLocation id = ResourceLocation.tryParse(ids.getString(i));
            var item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
            if (item == null) continue;
            double z = 14.8 - row * 0.9;
            WorkshopRenderBits.item(pose, buffers, level, new ItemStack(item), 15.0, top, z, 0.0625F, 0, 90, light, 160 + i);
            String note = done >= 0 ? (i < done ? "✔" : i == done ? "▶" : "") : "×" + (i < counts.length ? counts[i] : 1);
            ApparatusBits.text(pose, buffers, Component.literal(note), 14.3, top + 0.02, z - 0.15, 0.58F, BrewingPalette.WALNUT_0, true, light);
        }
        if (view.state() == null && page.contains("fuel") && page.getShort("fuel") > 0) {
            WorkshopRenderBits.item(pose, buffers, level, new ItemStack(Items.BLAZE_POWDER), 15.0, top, 11.85 + 0.3, 0.035F, 0, 90, light, 170);
            ApparatusBits.text(pose, buffers, Component.literal(String.valueOf(page.getShort("fuel"))), 14.45, top + 0.02, 12.0, 0.4F,
                    page.getShort("fuelHave") >= page.getShort("fuel") ? BrewingPalette.WALNUT_0 : BrewingPalette.EMBER_0, true, light);
        }
        int pages = page.getByte("pages");
        if (view.state() == null && pages > 1) {
            ApparatusBits.text(pose, buffers, Component.literal((page.getByte("page") + 1) + "/" + pages), 14.0, top + 0.02, 11.55, 0.4F,
                    BrewingPalette.WALNUT_1, true, light);
        }
        pose.popPose();
    }

    // ---- what moves: transfers ----

    private static void drawTransfers(BrewersKettleBlockEntity be, WorkshopTargets.View view, PoseStack pose, MultiBufferSource buffers, Level level,
                                      KettleSurface surface, float surfaceY, int light, double motion) {
        var pos = be.getBlockPos();
        WorkshopTransfers.Transfer local = WorkshopTransfers.local();
        for (WorkshopTransfers.Transfer t : WorkshopTransfers.at(pos)) {
            if (t == local && t.pos.equals(pos)) WorkshopTransfers.followLocal(t, ClientWorkshop.carryX(), ClientWorkshop.carryZ(), 0);
            else WorkshopTransfers.pose(t);
            switch (t.kind) {
                case POUR -> drawPour(be, view, t, pose, buffers, level, surface, surfaceY, light);
                case DOSE -> drawDose(view, t, pose, buffers, level, surface, surfaceY, light);
                case FILL -> drawFill(be, view, t, pose, buffers, surfaceY, light);
                case PLACE -> drawPlace(be, t, pose, buffers, level, light);
            }
        }
    }

    private static void drawPour(BrewersKettleBlockEntity be, WorkshopTargets.View view, WorkshopTransfers.Transfer t, PoseStack pose, MultiBufferSource buffers,
                                 Level level, KettleSurface surface, float surfaceY, int light) {
        int slot = t.part - WorkshopParts.K_RACK;
        CompoundTag k = view.kettle();
        int portion = WorkshopTargets.portionAt(k, slot);
        ItemStack stack = portion >= 0 ? WorkshopTargets.portionItem(view, portion) : be.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + slot);
        if (stack.isEmpty()) stack = PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.WATER);
        float fill = t.committed ? 1 - t.flow() : 1;
        boolean emptied = t.committed && (t.phase == WorkshopTransfers.Phase.RETURN || t.phase == WorkshopTransfers.Phase.SETTLE);
        ItemStack shown = emptied ? new ItemStack(Items.GLASS_BOTTLE) : stack;
        double shadowY = t.z > 2.5 ? 12.0 : WorkshopParts.RAIL_TOP;
        WorkshopRenderBits.contactShadow(pose, buffers, t.x, shadowY, t.z, t.y - shadowY, 1.0, light);
        ApparatusBits.bottle(pose, buffers, level, shown, t.x, t.y, t.z, emptied ? 0 : fill, !emptied && t.phase.ordinal() < WorkshopTransfers.Phase.TIP.ordinal(),
                t.tilt, 0, light);
        if (t.phase == WorkshopTransfers.Phase.FLOW && t.committed) {
            Vec3 neck = neck(t, 4.0);
            surface.impact((float) neck.x, (float) neck.z + 0.4F);
            int color = PotionContentsService.colorRgb(stack);
            WorkshopRenderBits.stream(pose, buffers, neck.x, neck.y, neck.z, surface.impactX(), surfaceY + 0.05, surface.impactZ(),
                    BrewingPalette.withAlpha(color, 216), light);
            if (!t.spawned) {
                t.spawned = true;
                surface.impulse(surface.impactX(), surface.impactZ(), 0.22F, 1.2F);
            }
        }
        if (WorkshopTransfers.showsHand(t, view)) {
            UUID holder = t.local ? (Minecraft.getInstance().player == null ? null : Minecraft.getInstance().player.getUUID()) : t.holder;
            if (holder != null) ApparatusBits.arm(pose, buffers, holder, objectPoint(t, 1.5, -0.9, 0.8), ARM_TOWARD, light);
        }
    }

    private static void drawDose(WorkshopTargets.View view, WorkshopTransfers.Transfer t, PoseStack pose, MultiBufferSource buffers, Level level,
                                 KettleSurface surface, float surfaceY, int light) {
        int step = t.part - WorkshopParts.K_CUP;
        ItemStack dose = WorkshopTargets.doseItem(view, step);
        boolean emptied = t.committed && t.phase.ordinal() >= WorkshopTransfers.Phase.FLOW.ordinal();
        double shadowY = t.x < 12.0 ? Math.max(surfaceY, 12.0) : 4.4;
        WorkshopRenderBits.contactShadow(pose, buffers, t.x, shadowY, t.z, t.y - shadowY, 0.95, light);
        pose.pushPose();
        pose.translate(t.x / 16F, t.y / 16F, t.z / 16F);
        if (t.tilt != 0) {
            pose.translate(0, 0, 0.7F / 16F);
            pose.mulPose(Axis.XP.rotationDegrees(t.tilt));
            pose.translate(0, 0, -0.7F / 16F);
        }
        drawCup(pose, buffers, level, emptied ? ItemStack.EMPTY : dose, 0, 0, 0, true, light);
        pose.popPose();
        if (t.phase == WorkshopTransfers.Phase.FLOW && t.committed) {
            PresentationProfiles.Profile profile = PresentationProfiles.forStation(view.be().getBlockPos());
            PresentationProfiles.Reagent reagent = PresentationProfiles.reagent(dose);
            if (reagent.material() == PresentationProfiles.Arrival.GENERIC && profile != null && profile.material() != PresentationProfiles.Arrival.GENERIC) {
                reagent = new PresentationProfiles.Reagent(profile.material(), reagent.color(), reagent.size());
            }
            Vec3 lip = objectPoint(t, 1.0, 0.7, 0.7);
            surface.impact((float) lip.x, (float) lip.z + 0.5F);
            if (!t.spawned) {
                t.spawned = true;
                int count = switch (reagent.material()) {
                    case CRYSTAL -> 6;
                    case FIBROUS, GENERIC -> 3;
                    case PASTE -> 2;
                    case LIQUID -> 1;
                    case PARTICULATE -> 4;
                };
                if (profile != null && profile.fragments() > 0) count = Math.min(KettleSurface.MAX_FRAGMENTS, profile.fragments() * count / 3);
                surface.addDose(profile != null && profile.fragmentItem() != null ? new ItemStack(profile.fragmentItem()) : dose, reagent, count,
                        profile == null ? 1 : profile.fragmentScale());
            }
            float f = t.flow();
            if (reagent.material() == PresentationProfiles.Arrival.LIQUID) {
                WorkshopRenderBits.stream(pose, buffers, lip.x, lip.y, lip.z, surface.impactX(), surfaceY + 0.05, surface.impactZ(),
                        BrewingPalette.withAlpha(reagent.color(), 208), light);
            } else {
                TextureAtlasSprite sheet = RenderBits.kettleSheet();
                int doseTint = BrewingPalette.withAlpha(reagent.color(), 255);
                for (int i = 0; i < 4; i++) {
                    float p = (f * 2 + i * 0.25F) % 1F;
                    double y = Mth.lerp(p * p, (float) lip.y, surfaceY);
                    double x = Mth.lerp(p, (float) lip.x, surface.impactX()), z = Mth.lerp(p, (float) lip.z, surface.impactZ());
                    WorkshopRenderBits.sheetBox(pose, buffers, sheet, x - 0.14, y, z - 0.14, x + 0.14, y + 0.18, z + 0.14,
                            80, 32, 88, 40, SHEET_W, SHEET_H, doseTint, light);
                }
            }
        }
        if (WorkshopTransfers.showsHand(t, view)) {
            UUID holder = t.local ? (Minecraft.getInstance().player == null ? null : Minecraft.getInstance().player.getUUID()) : t.holder;
            if (holder != null) ApparatusBits.arm(pose, buffers, holder, objectPoint(t, 0.8, -0.6, 0.7), ARM_TOWARD, light);
        }
    }

    private static void drawFill(BrewersKettleBlockEntity be, WorkshopTargets.View view, WorkshopTransfers.Transfer t, PoseStack pose, MultiBufferSource buffers,
                                 float surfaceY, int light) {
        if (t.phase != WorkshopTransfers.Phase.FLOW || !t.committed) return;
        float x = WorkshopTransfers.carriageX(be.getBlockPos());
        int[] colors = view.snapshot().getIntArray("stageColors");
        ItemStack inSlot = be.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + t.part - WorkshopParts.K_RACK);
        int color = !inSlot.isEmpty() && inSlot.getItem() instanceof net.minecraft.world.item.PotionItem ? PotionContentsService.colorRgb(inSlot)
                : colors.length == 0 ? 0x385DC6 : colors[colors.length - 1];
        double mouth = WorkshopParts.RAIL_TOP + 4.25 + 0.6;
        WorkshopRenderBits.stream(pose, buffers, x, WorkshopParts.SPOUT_OUTLET_Y, WorkshopParts.RAIL_Z, x, mouth, WorkshopParts.RAIL_Z,
                BrewingPalette.withAlpha(color, 224), light);
    }

    private static void drawPlace(BrewersKettleBlockEntity be, WorkshopTransfers.Transfer t, PoseStack pose, MultiBufferSource buffers, Level level, int light) {
        int part = t.part;
        if (part >= WorkshopParts.K_RACK && part < WorkshopParts.K_RACK + 6) {
            ItemStack s = be.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + part - WorkshopParts.K_RACK);
            WorkshopRenderBits.contactShadow(pose, buffers, t.x, WorkshopParts.RAIL_TOP, t.z, t.y - WorkshopParts.RAIL_TOP, 0.95, light);
            ApparatusBits.bottle(pose, buffers, level, s, t.x, t.y, t.z, s.is(Items.GLASS_BOTTLE) ? 0 : 1, !s.is(Items.GLASS_BOTTLE), 0, 0, light);
        } else if (part >= WorkshopParts.K_TRAY && part < WorkshopParts.K_TRAY + BrewersKettleBlockEntity.TRAY_SIZE) {
            ItemStack s = be.inventory().getStackInSlot(BrewersKettleBlockEntity.TRAY + part - WorkshopParts.K_TRAY);
            WorkshopRenderBits.contactShadow(pose, buffers, t.x, 4.5, t.z, t.y - 4.5, 0.75, light);
            WorkshopRenderBits.item(pose, buffers, level, s, t.x, t.y + 0.15, t.z, 0.13F, 0, 90, light, 100);
        } else if (part == WorkshopParts.K_FUEL) {
            WorkshopRenderBits.item(pose, buffers, level, be.inventory().getStackInSlot(BrewersKettleBlockEntity.FUEL), 2.8, t.y + 1, 1.9, 0.1F, 0, 90, light, 140);
        }
    }

    /** A point on a tipped object's upright axis (its neck or lip), after the tilt, in model pixels. */
    private static Vec3 neck(WorkshopTransfers.Transfer t, double height) {
        return objectPoint(t, height, 0, 0.8);
    }

    private static Vec3 objectPoint(WorkshopTransfers.Transfer t, double height, double z, double pivot) {
        double a = Math.toRadians(t.tilt);
        double dy = height * Math.cos(a) - (z - pivot) * Math.sin(a);
        double dz = pivot + height * Math.sin(a) + (z - pivot) * Math.cos(a);
        return new Vec3(t.x, t.y + dy, t.z + dz);
    }

    private static Vec3 lean(Vec3 shaft, ToolMotion motion) {
        double ax = Math.toRadians(motion.leanX), az = Math.toRadians(motion.leanZ);
        Vec3 v = shaft.xRot((float) ax).zRot((float) az);
        return v.normalize();
    }

    private static Vec3 slerp(Vec3 a, Vec3 b, float t) {
        return a.scale(1 - t).add(b.scale(t)).normalize();
    }

    // ---- the legacy presentation (batches started before the hands-on overhaul) ----

    private void renderLegacy(BrewersKettleBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        ItemStack sample = ItemStack.EMPTY;
        for (int i = 0; i < BrewersKettleBlockEntity.RACK_SIZE; i++) {
            ItemStack s = be.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + i);
            if (s.isEmpty()) continue;
            if (sample.isEmpty()) sample = s;
            ApparatusBits.bottle(pose, buffers, be.getLevel(), s, WorkshopParts.railX(i), WorkshopParts.RAIL_TOP, WorkshopParts.RAIL_Z, 1, true, 0, 0, light);
        }
        StationVisual authoritative = be.visual();
        StationVisual visual = StationVisualCache.sample(be.getLevel().dimension().location().toString(), be.getBlockPos().asLong(),
                be.getLevel().getGameTime(), partialTick, authoritative, PresentationPolicy.current().decorativeMotion());
        boolean active = visual.active();
        JobState state = be.view().state();
        int servings = state != null ? Math.max(1, be.view().servings()) : 0;
        if (servings > 0) {
            ItemStack shown = !be.view().output().isEmpty() ? be.view().output() : sample;
            int color = visual.kettle().currentColor() != 0 ? visual.kettle().currentColor() : (shown.isEmpty() ? 0x385DC6 : PotionContentsService.colorRgb(shown));
            if (!active) color = RenderBits.darken(color, 0.7F);
            float level = Math.min(StationAnchors.KETTLE_BOWL.maxY(), StationAnchors.KETTLE_BOWL.minY() + servings * .045F);
            RenderBits.surface(pose, buffers, RenderBits.brewStill(), StationAnchors.KETTLE_BOWL.minX(), StationAnchors.KETTLE_BOWL.minZ(), StationAnchors.KETTLE_BOWL.maxX(),
                    StationAnchors.KETTLE_BOWL.maxZ(), level, BrewingPalette.withAlpha(color, 192), light);
            long additionAge = StationSoundManager.acknowledgementAge(be, StationEffectEvent.Kind.ADDITION);
            if (PresentationPolicy.current().animate() && additionAge >= 0 && additionAge < 250) {
                float radius = .025F + (additionAge / 250F) * .12F;
                float cx = WorkshopParts.KETTLE_CX / 16F, cz = WorkshopParts.KETTLE_CZ / 16F;
                RenderBits.decal(pose, buffers, "ripple", cx - radius, cz - radius, cx + radius, cz + radius, level + .004F,
                        BrewingPalette.withAlpha(BrewingPalette.WHITE, 160), light);
            }
            if (state == JobState.SEALED || state == JobState.RECOVERY) {
                drawLidFallback(pose, buffers, true, light);
                drawLidSeal(pose, buffers, state == JobState.RECOVERY, light);
            }
        }
        ItemStack paddle = be.inventory().getStackInSlot(BrewersKettleBlockEntity.PADDLE);
        if (!paddle.isEmpty()) drawPaddle(pose, buffers, be.getLevel(), paddle, REST_TIP, REST_SHAFT, light);
    }

    @Override
    public boolean shouldRenderOffScreen(BrewersKettleBlockEntity be) {
        // Culled on the apparatus's real extent instead (the block entity's render box covers the rail and the paddle).
        return false;
    }

    /** The apparatus's real extent for culling: the bottle rail reaches toward the player, the paddle rises above. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox(BrewersKettleBlockEntity be) {
        BlockPos pos = be.getBlockPos();
        return new net.minecraft.world.phys.AABB(pos.getX() - 0.25, pos.getY(), pos.getZ() - 0.25,
                pos.getX() + 1.25, pos.getY() + 1.25, pos.getZ() + 1.25);
    }

    @Override
    public int getViewDistance() {
        return 48;
    }
}
