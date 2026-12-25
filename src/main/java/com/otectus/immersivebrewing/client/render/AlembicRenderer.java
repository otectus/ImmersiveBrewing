package com.otectus.immersivebrewing.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.batch.Operation;
import com.otectus.immersivebrewing.block.StationBlock;
import com.otectus.immersivebrewing.blockentity.AlembicBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationVisual;
import com.otectus.immersivebrewing.client.presentation.BrewingPalette;
import com.otectus.immersivebrewing.client.presentation.PresentationPolicy;
import com.otectus.immersivebrewing.client.presentation.PresentationScope;
import com.otectus.immersivebrewing.client.presentation.StationAnchors;
import com.otectus.immersivebrewing.client.presentation.geo.BrewingRigs;
import com.otectus.immersivebrewing.client.workshop.WorkshopTargets;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.workshop.AlembicProcess;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import com.otectus.immersivebrewing.batch.LedgerCodec;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * World renderer for the overhauled Alembic (sections 6.3 & 7.4): vertical cucurbit sight strip with charge fill &
 * boiling bubbles, firebox embers & flames, crossed-plane helical copper condenser coil in translucent coolant, Section 7.4
 * fraction clarity drops (cloudy heads, clear bright-glinted heart, hazy tails) + pooled blocked drop, reclamation salt
 * sieve/crust, contact shadows, 1..5 brass reward pips, and sheet-sampled fallback hardware when rigs are off.
 */
public class AlembicRenderer implements BlockEntityRenderer<AlembicBlockEntity> {
    private static final int SHEET_W = 128;
    private static final int SHEET_H = 64;
    private static final float PX = 1F / 16F;

    /** Drop diameter (px) and period (ticks) per Condensate stage: NONE, CLOUDY, CLEARING, CLEAR, HAZE_RISING, HAZY. */
    private static final double[] DROP_SIZE = {0, 0.36, 0.28, 0.20, 0.25, 0.24};
    private static final double[] DROP_PERIOD = {1, 16, 11, 7, 10, 13};

    public AlembicRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(AlembicBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level scope = PresentationScope.enter(be.getLevel());
        try {
            renderScoped(be, partialTick, pose, buffers, light, overlay);
        } finally {
            PresentationScope.exit(scope);
        }
    }

    private void renderScoped(AlembicBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        RenderBits.face(pose, be.getBlockState().getValue(StationBlock.FACING));
        Level level = be.getLevel();
        long time = level == null ? 0 : level.getGameTime();
        double now = time + partialTick;
        WorkshopTargets.View view = WorkshopTargets.view(be, WorkshopKind.ALEMBIC);
        boolean active = view.state() == JobState.RUNNING && be.visual().active();
        double motion = active ? PresentationPolicy.current().decorativeMotion() : 0;
        boolean animate = motion > 0;
        CompoundTag a = view.alembic();
        CompoundTag snap = view.snapshot();
        TextureAtlasSprite sheet = RenderBits.alembicSheet();

        // Bottles staged on the oiled walnut input tray (front right) with soft contact shadows.
        for (int i = 0; i < AlembicBlockEntity.INPUT_SIZE; i++) {
            ItemStack s = be.inventory().getStackInSlot(AlembicBlockEntity.INPUT + i);
            if (s.isEmpty()) continue;
            double bx = 1.6 + (i % 3) * 2.0;
            double bz = 1.6 + (i / 3) * 2.0;
            WorkshopRenderBits.contactShadow(pose, buffers, bx, 3.01, bz, 0.0, 0.95, light);
            ApparatusBits.bottleScaled(pose, buffers, level, s, bx, 3.0, bz, 0.85F, light);
        }

        // Burner firebox embers & flames inside the front hearth arch (x=3..7, y=2.1..3.2, z=4.3..5.1).
        int burner = a.getByte("burner");
        boolean clamped = a.getBoolean("clamped");
        if (burner > 0 && (clamped || view.state() == JobState.RUNNING)) {
            drawFirebox(pose, buffers, burner, time, partialTick, motion);
        }

        // Boiler charge read through the vertical 1 px front sight strip (x=4.6..5.4, y=5.05..8.5, z=4.35..5.05).
        ItemStack charge = snap.contains("charge") ? LedgerCodec.loadStack(snap.getCompound("charge")) : ItemStack.EMPTY;
        boolean purifying = view.operation() == Operation.PURIFY && !charge.isEmpty();
        boolean reclaiming = view.operation() == Operation.RECLAIM;
        boolean activeReclaim = reclaiming && active;
        double temp = a.getByte("temp") / 100.0;
        if (purifying || reclaiming) {
            int baseRgb = charge.isEmpty() ? BrewingPalette.COPPER_2 : PotionContentsService.colorRgb(charge);
            int darkened = RenderBits.darken(baseRgb, (float) (0.72 + temp * 0.28));
            double fraction = a.getByte("fraction") / 100.0;
            float fillTarget = Mth.clamp((float) ((0.28 + Math.min(0.72, snap.getInt("chargeCount") * 0.14)) * (1.0 - fraction * 0.65)), 0.08F, 1.0F);
            float fill = ApparatusBits.smoothFill(be, fillTarget, now);
            int fillColor = BrewingPalette.withAlpha(darkened, 218);
            double topY = 5.05 + fill * 3.45;
            WorkshopRenderBits.translucentSheetBox(pose, buffers, RenderBits.brewStill(),
                    4.6, 5.05, 4.35, 5.4, topY, 5.05,
                    0, 0, 16, 16, 16, 16, fillColor, light);
            if (temp > 0.45 || activeReclaim) {
                int bubbles = activeReclaim ? 2 : (int) Math.round((temp - 0.45) * 6);
                for (int i = 0; i < bubbles; i++) {
                    double phase = animate ? ((time + partialTick) * 0.06 * motion + i * 0.37) % 1.0 : 0.5;
                    double by = 5.2 + phase * Math.max(0.4, (topY - 5.2));
                    RenderBits.upright(pose, buffers, "bubble", 5.0F * PX, (float) by * PX, 4.30F * PX,
                            0.65F * PX, 0.65F * PX, BrewingPalette.withAlpha(BrewingPalette.GLASS_GLINT, 175), light);
                }
            }
            // Vapour wisp rising inside neck into swan bend while boiling.
            if (purifying && temp > 0.55) {
                for (int i = 0; i < 3; i++) {
                    double phase = animate ? ((time + partialTick) * 0.045 * motion + i / 3.0) % 1.0 : (i + 0.5) / 3.0;
                    double vx = 6.2 + phase * 4.8;
                    double vy = 14.5 - phase * 1.4;
                    int alpha = Math.round((float) ((1.0 - phase) * 95.0));
                    ApparatusBits.liquidFill(pose, buffers, vx - 0.25, vy - 0.2, 8.2, vx + 0.25, vy + 0.2, 8.8,
                            1.0F, BrewingPalette.withAlpha(BrewingPalette.GLASS_BODY_RGB, alpha), light);
                }
            }
        } else if (view.state() != null) {
            renderLegacyCharge(be, pose, buffers, light);
        }

        // GeckoLib rig (reworked clamp, mode fitting/pointer, dial knob, plumbed handwheel, diverter, drip).
        boolean reclaimMode = view.state() == null ? snap.getBoolean("reclaimMode") : reclaiming;
        boolean receiver = a.getBoolean("receiver");
        int condensate = Math.max(0, Math.min(AlembicProcess.Condensate.values().length - 1, a.getByte("condensate")));
        boolean hasFlow = a.contains("flow") ? a.getByte("flow") > 0 : be.visual().alembic().condensedRate() > 0;
        boolean flowing = purifying && clamped && burner > 0 && a.getByte("valve") > 0 && condensate > 0
                && a.getByte("fraction") < 100 && hasFlow;
        boolean blocked = flowing && receiver && a.getByte("toReceiver") >= 99;
        boolean rigged = BrewingRigs.alembic(be, pose, buffers, light, clamped, reclaimMode, burner,
                AlembicProcess.BURNER_STEPS, a.getByte("valve"), receiver, flowing);
        if (!rigged) {
            drawFallbackControls(pose, buffers, sheet, clamped, reclaimMode, a.getByte("valve"), receiver, light);
        }
        // Open clamp vents vapor at the head while warm (§5.1).
        if (!clamped && (temp > 0.25 || activeReclaim)) {
            Vec3 vent = StationAnchors.ALEMBIC_VAPOR;
            double vPhase = animate ? ((time + partialTick) * 0.05 * motion) % 1.0 : 0.4;
            int ventAlpha = Math.round((float) ((1.0 - vPhase) * 110.0));
            ApparatusBits.liquidFill(pose, buffers, vent.x * 16 - 0.35, vent.y * 16 + vPhase * 1.4, vent.z * 16 - 0.35,
                    vent.x * 16 + 0.35, vent.y * 16 + vPhase * 1.4 + 0.45, vent.z * 16 + 0.35,
                    1.0F, BrewingPalette.withAlpha(BrewingPalette.GLASS_BODY_RGB, ventAlpha), light);
        }

        // Reclamation sieve in the copper charge funnel + salt crust buildup in funnel and receiver/waste area.
        if (reclaimMode) {
            WorkshopRenderBits.sheetBox(pose, buffers, sheet, 4.35, 14.2, 7.65, 6.05, 14.6, 9.35,
                    96, 0, 104, 8, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
            if (reclaiming) {
                double grown = snap.getByte("reclaimProgress") / 100.0;
                for (int i = 0; i < 4; i++) {
                    double sx = 4.65 + (i % 2) * 0.75;
                    double sz = 7.95 + (i / 2) * 0.75;
                    double h = 0.2 + grown * 0.55;
                    WorkshopRenderBits.sheetBox(pose, buffers, sheet, sx - 0.18, 14.6, sz - 0.18, sx + 0.18, 14.6 + h, sz + 0.18,
                            96, 16, 104, 24, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
                }
                if (grown > 0.15) {
                    double crustH = 0.15 + grown * 0.55;
                    WorkshopRenderBits.sheetBox(pose, buffers, sheet, 9.3, 2.5, 7.0, 10.3, 2.5 + crustH, 8.2,
                            96, 16, 104, 24, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
                }
                if (activeReclaim) renderReclaimFlakes(pose, buffers, grown, time, partialTick, motion, light);
            }
        }

        // Burner dial ticks (with guidance highlight at GUIDED/DETAILED) and fallback dial knob.
        drawDial(pose, buffers, sheet, 8.5, 3.02, 2.0, burner, AlembicProcess.BURNER_STEPS, purifying, light, !rigged);

        // Helical copper condenser coil (2 crossed UV-mapped planes) + bead advancing only while condensate flows + coolant jacket.
        RenderBits.crossedSheetPlanes(pose, buffers, sheet,
                10.8F * PX, 7.9F * PX, 10.6F * PX,
                13.6F * PX, 11.7F * PX, 13.8F * PX,
                0, 32, 8, 40, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        if (flowing && !blocked) {
            double beadPhase = animate ? ((time + partialTick) * 0.065 * motion) % 1.0 : 0.45;
            double ang = beadPhase * Math.PI * 6.0;
            double bx = 12.2 + Math.cos(ang) * 0.9;
            double bz = 12.2 + Math.sin(ang) * 0.9;
            double by = 11.5 - beadPhase * 3.4;
            int beadCol = condensateColor(condensate, charge);
            WorkshopRenderBits.translucentSheetBox(pose, buffers, ApparatusBits.common(),
                    bx - 0.16, by - 0.16, bz - 0.16, bx + 0.16, by + 0.16, bz + 0.16,
                    0, 16, 8, 24, 32, 32, beadCol,
                    condensate == AlembicProcess.Condensate.CLEAR.ordinal() ? BrewingPalette.FULL_BRIGHT : light);
        }
        int capacity = Math.max(1, snap.getInt("coolantCapacity"));
        float waterTarget = Mth.clamp((float) (snap.getInt("coolantMb") / (double) capacity), 0F, 1F);
        if (waterTarget > 0.01F) {
            ApparatusBits.liquidFill(pose, buffers, 10.55, 7.85, 10.15, 13.85, 11.75, 14.25,
                    waterTarget, BrewingPalette.withAlpha(BrewingPalette.GLASS_EDGE, 104), light);
        }

        // Section 5.1 / 7.4 condensate droplets (opacity + glint + rhythm) and stationary fraction shape cues.
        if (flowing) {
            int dropArgb = condensateColor(condensate, charge);
            boolean clearHeart = condensate == AlembicProcess.Condensate.CLEAR.ordinal();
            Vec3 outlet = receiver ? StationAnchors.ALEMBIC_OUTPUT : StationAnchors.ALEMBIC_WASTE;
            double fromX = outlet.x * 16.0;
            double fromY = receiver ? outlet.y * 16.0 - 0.3 : 6.2;
            double fromZ = outlet.z * 16.0;
            drawClarityShapeCue(pose, buffers, condensate, fromX, fromY + 0.45, fromZ, light);
            if (blocked) {
                double swell = 0.28 + 0.08 * Math.sin((time + partialTick) * 0.22 * motion);
                RenderBits.upright(pose, buffers, "droplet", (float) fromX * PX, (float) (fromY - swell) * PX, (float) fromZ * PX,
                        (float) (swell * 3.0) * PX, (float) (swell * 3.0) * PX, dropArgb, light);
            } else {
                double period = DROP_PERIOD[condensate];
                boolean haze = condensate >= AlembicProcess.Condensate.HAZE_RISING.ordinal();
                double jitter = haze ? Math.sin(time * 1.7 * motion) * 3.0 : 0.0;
                double phase = animate ? ((((time + partialTick) * motion + jitter) % period) + period) % period / period : 0.5;
                double size = DROP_SIZE[condensate];
                double toY = receiver ? 3.2 + a.getByte("toReceiver") / 100.0 * 2.2 : 2.6 + a.getByte("toWaste") / 100.0 * 1.8;
                double y = fromY - (fromY - toY) * phase * phase;
                RenderBits.upright(pose, buffers, "shard", (float) fromX * PX, (float) (y - size * 1.3) * PX, (float) fromZ * PX,
                        (float) (size * 3.2) * PX, (float) (size * 4.2) * PX,
                        dropArgb, clearHeart ? BrewingPalette.FULL_BRIGHT : light);
                if (clearHeart) {
                    RenderBits.upright(pose, buffers, "spark", (float) fromX * PX, (float) y * PX, (float) (fromZ - size) * PX,
                            0.65F * PX, 0.65F * PX, BrewingPalette.WHITE, BrewingPalette.FULL_BRIGHT);
                }
            }
        }

        // Collected liquid in receiver flask (smooth fill, blended fraction look) & waste crock.
        float toReceiver = a.getByte("toReceiver") / 100F;
        if (toReceiver > 0.01F) {
            var b = StationAnchors.ALEMBIC_RECEIVER_FILL;
            int baseRgb = charge.isEmpty() ? BrewingPalette.GLASS_BODY_RGB
                    : BrewingPalette.mix(PotionContentsService.colorRgb(charge), BrewingPalette.GLASS_GLINT, 0.35F);
            int rColor = condensate >= AlembicProcess.Condensate.HAZE_RISING.ordinal()
                    ? BrewingPalette.mix(baseRgb, BrewingPalette.PAPER_1, 0.15F) : baseRgb;
            ApparatusBits.liquidFill(pose, buffers, b.minX() * 16, b.minY() * 16, b.minZ() * 16,
                    b.maxX() * 16, b.maxY() * 16, b.maxZ() * 16, toReceiver,
                    BrewingPalette.withAlpha(rColor, 218), light);
        }
        float toWaste = a.getByte("toWaste") / 100F;
        if (toWaste > 0.01F) {
            ApparatusBits.liquidFill(pose, buffers, 9.3, 2.5, 6.9, 10.3, 4.9, 8.3,
                    toWaste, BrewingPalette.withAlpha(BrewingPalette.SLATE_1, 195), light);
        }

        // Finished output waiting on receiver stand / waste crock, plus 1..5 brass quality reward pips.
        int shown = 0;
        boolean anyOutputWaiting = false;
        for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE && shown < 4; i++) {
            ItemStack s = be.inventory().getStackInSlot(AlembicBlockEntity.OUTPUT + i);
            if (s.isEmpty()) continue;
            anyOutputWaiting = true;
            if (s.is(ModItems.SPENT_ALCHEMICAL_SALT.get())) {
                WorkshopRenderBits.contactShadow(pose, buffers, 9.8, 3.02, 10.4, 0.0, 0.9, light);
                WorkshopRenderBits.item(pose, buffers, level, s, 9.8, 3.05, 10.4, 0.14F, 0, 90, light, 30 + i);
            } else {
                double ox = 12.6 + (shown % 2) * 1.8;
                double oz = 8.4 + (shown / 2) * 1.9;
                WorkshopRenderBits.contactShadow(pose, buffers, ox, 3.0, oz, 0.0, 0.8, light);
                ApparatusBits.bottleScaled(pose, buffers, level, s, ox, 3.1, oz, 0.7F, light);
            }
            shown++;
        }
        if (view.state() == null && anyOutputWaiting && be.lastResult() != null) {
            int q = be.lastResult().quality();
            int pips = q >= 90 ? 5 : q >= 75 ? 4 : q >= 60 ? 3 : q >= 40 ? 2 : 1;
            for (int p = 0; p < pips; p++) {
                double px0 = 11.75 + p * 0.55;
                WorkshopRenderBits.sheetBox(pose, buffers, sheet, px0, 3.01, 3.65, px0 + 0.38, 3.15, 4.02,
                        120, 0, 124, 4, SHEET_W, SHEET_H, BrewingPalette.WHITE, BrewingPalette.FULL_BRIGHT);
            }
        }
        pose.popPose();
    }

    /** Section 5.1 stationary clarity glyphs (color-independent): cloudy flecks, clearing ticks, clear diamond, haze strokes, dull crossbar. */
    private static void drawClarityShapeCue(PoseStack pose, MultiBufferSource buffers, int condensate,
                                            double cx, double cy, double cz, int light) {
        TextureAtlasSprite white = ApparatusBits.common();
        double z = cz - 0.55;
        switch (AlembicProcess.Condensate.values()[condensate]) {
            case CLOUDY -> {
                int col = BrewingPalette.withAlpha(BrewingPalette.PAPER_3, 210);
                WorkshopRenderBits.translucentSheetBox(pose, buffers, white, cx - 0.45, cy, z - 0.06, cx - 0.22, cy + 0.2, z + 0.06, 0, 16, 8, 24, 32, 32, col, light);
                WorkshopRenderBits.translucentSheetBox(pose, buffers, white, cx + 0.18, cy - 0.15, z - 0.06, cx + 0.42, cy + 0.08, z + 0.06, 0, 16, 8, 24, 32, 32, col, light);
            }
            case CLEARING -> {
                int col = BrewingPalette.withAlpha(BrewingPalette.GLASS_BODY_RGB, 215);
                WorkshopRenderBits.translucentSheetBox(pose, buffers, white, cx - 0.3, cy - 0.12, z - 0.05, cx - 0.14, cy + 0.22, z + 0.05, 0, 16, 8, 24, 32, 32, col, light);
                WorkshopRenderBits.translucentSheetBox(pose, buffers, white, cx + 0.14, cy - 0.12, z - 0.05, cx + 0.3, cy + 0.22, z + 0.05, 0, 16, 8, 24, 32, 32, col, light);
            }
            case CLEAR -> {
                pose.pushPose();
                pose.translate(cx * PX, cy * PX, z * PX);
                pose.mulPose(Axis.ZP.rotationDegrees(45F));
                WorkshopRenderBits.translucentSheetBox(pose, buffers, white, -0.22, -0.22, -0.05, 0.22, 0.22, 0.05,
                        0, 16, 8, 24, 32, 32, BrewingPalette.withAlpha(BrewingPalette.GLASS_GLINT, 235), BrewingPalette.FULL_BRIGHT);
                pose.popPose();
            }
            case HAZE_RISING -> {
                int col = BrewingPalette.withAlpha(BrewingPalette.PAPER_1, 200);
                for (int i = -1; i <= 1; i++) {
                    double ox = i * 0.28;
                    WorkshopRenderBits.translucentSheetBox(pose, buffers, white, cx + ox - 0.06, cy - 0.14, z - 0.05, cx + ox + 0.06, cy + 0.16, z + 0.05,
                            0, 16, 8, 24, 32, 32, col, light);
                }
            }
            case HAZY -> {
                int col = BrewingPalette.withAlpha(BrewingPalette.SLATE_2, 205);
                WorkshopRenderBits.translucentSheetBox(pose, buffers, white, cx - 0.45, cy - 0.08, z - 0.05, cx + 0.45, cy + 0.08, z + 0.05,
                        0, 16, 8, 24, 32, 32, col, light);
            }
            default -> { }
        }
    }

    /** Section 7.4 fraction appearance: 90% cloudy heads, 55% clear heart, 75% yellow-grey shifted hazy tails. */
    private static int condensateColor(int condensate, ItemStack charge) {
        int base = charge.isEmpty() ? BrewingPalette.GLASS_BODY_RGB : PotionContentsService.colorRgb(charge);
        return switch (AlembicProcess.Condensate.values()[condensate]) {
            case CLOUDY -> BrewingPalette.withAlpha(BrewingPalette.mix(base, BrewingPalette.PAPER_3, 0.55F), 230);
            case CLEARING -> BrewingPalette.withAlpha(BrewingPalette.mix(base, BrewingPalette.GLASS_BODY_RGB, 0.4F), 195);
            case CLEAR -> BrewingPalette.withAlpha(BrewingPalette.mix(base, BrewingPalette.GLASS_GLINT, 0.35F), 140);
            case HAZE_RISING -> BrewingPalette.withAlpha(BrewingPalette.mix(base, BrewingPalette.PAPER_1, 0.12F), 178);
            case HAZY -> BrewingPalette.withAlpha(BrewingPalette.mix(base, BrewingPalette.PAPER_1, 0.15F), 192);
            default -> BrewingPalette.withAlpha(base, 0);
        };
    }

    /** Animated firebox ember bed & flame tongues in the arched cucurbit hearth opening. */
    private static void drawFirebox(PoseStack pose, MultiBufferSource buffers, int burner, long time, float partialTick, double motion) {
        float brightness = 0.45F + 0.55F * (Mth.clamp(burner, 1, AlembicProcess.BURNER_STEPS) / (float) AlembicProcess.BURNER_STEPS);
        int emberTint = BrewingPalette.withAlpha(BrewingPalette.darken(BrewingPalette.WHITE, brightness), 255);
        WorkshopRenderBits.sheetBox(pose, buffers, RenderBits.emberBed(), 3.1, 2.1, 4.35, 6.9, 3.2, 4.48,
                0, 0, 16, 16, 16, 16, emberTint, BrewingPalette.FULL_BRIGHT);
        int count = Math.min(4, Math.max(1, burner));
        float t = (time + partialTick) * 0.22F;
        for (int i = 0; i < count; i++) {
            float x = 5.0F + (i - (count - 1) * 0.5F) * 0.85F;
            float flicker = 1F + (float) motion * (0.06F * Mth.sin(t + i * 1.8F));
            float h = (0.75F + burner * 0.34F) * flicker;
            pose.pushPose();
            pose.translate(x * PX, 2.25F * PX, 4.22F * PX);
            RenderBits.uprightPlane(pose, buffers, "flame", 0.9F * PX, h * PX, BrewingPalette.WHITE, BrewingPalette.FULL_BRIGHT);
            pose.popPose();
        }
    }

    /** Sparse reclaimed salt flakes falling into the sieve and waste crock. */
    private static void renderReclaimFlakes(PoseStack pose, MultiBufferSource buffers, double progress, long time, float partialTick,
                                            double motion, int light) {
        int flakes = 1 + (int) Math.floor(Math.min(1, progress) * 2);
        for (int i = 0; i < flakes; i++) {
            double phase = motion > 0 ? ((time + partialTick) * 0.045 * motion + i / (double) flakes) % 1 : (i + 0.5) / flakes;
            double x = 4.65 + i * 0.45;
            double y = 15.15 - phase * 0.55;
            double z = 8.0 + (i % 2) * 0.65;
            RenderBits.upright(pose, buffers, "flake", (float) x * PX, (float) y * PX, (float) z * PX,
                    0.45F * PX, 0.35F * PX, BrewingPalette.withAlpha(BrewingPalette.PAPER_3, 215), light);
        }
        double wastePhase = motion > 0 ? ((time + partialTick) * 0.035 * motion) % 1 : Math.min(0.85, 0.2 + progress * 0.65);
        double wasteY = 6.15 - wastePhase * 2.15;
        RenderBits.upright(pose, buffers, "flake", 9.8F * PX, (float) wasteY * PX, 7.6F * PX,
                0.55F * PX, 0.42F * PX, BrewingPalette.withAlpha(BrewingPalette.CERAMIC_2, 200), light);
    }

    /** Burner dial ticks (with guidance notch at GUIDED/DETAILED) and sheet-sampled fallback knob. */
    private static void drawDial(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sheet,
                                 double x, double y, double z, int setting, int steps, boolean highlightSuggested, int light, boolean knob) {
        boolean showGuide = highlightSuggested && ClientConfig.guidance() != ClientConfig.Guidance.MINIMAL;
        for (int s = 0; s <= steps; s++) {
            double ang = Math.toRadians(-135 + s * (270.0 / steps));
            double mx = x + Math.sin(ang) * 1.15;
            double mz = z - Math.cos(ang) * 1.15;
            boolean ideal = showGuide && (s == 2 || s == 3);
            WorkshopRenderBits.sheetBox(pose, buffers, sheet, mx - 0.08, y, mz - 0.08, mx + 0.08, y + 0.06, mz + 0.08,
                    ideal ? 124 : 32, 0, ideal ? 128 : 36, 4, SHEET_W, SHEET_H, BrewingPalette.WHITE,
                    ideal ? BrewingPalette.FULL_BRIGHT : light);
        }
        if (!knob) return;
        pose.pushPose();
        pose.translate(x * PX, y * PX, z * PX);
        pose.mulPose(Axis.YP.rotationDegrees(-(-135F + setting * (270F / steps))));
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.8, 0, -0.8, 0.8, 1.0, 0.8,
                112, 0, 120, 8, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.25, 1.0, -0.9, 0.25, 1.25, 0.1,
                124, 0, 128, 4, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        pose.popPose();
    }

    /** Fallback geometry drawn from station_alembic.png if the GeckoLib rig is temporarily unavailable. */
    private static void drawFallbackControls(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sheet,
                                             boolean clamped, boolean reclaimMode, int valve, boolean receiver, int light) {
        pose.pushPose();
        pose.translate(2.2 * PX, 10.0 * PX, 8.3 * PX);
        pose.mulPose(Axis.ZP.rotationDegrees(clamped ? 0 : 52));
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.6, -0.4, -1.2, 0.4, 2.4, 1.2,
                32, 32, 40, 40, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.9, 2.0, -0.6, 0.3, 3.0, 0.6,
                40, 32, 48, 40, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        pose.popPose();

        pose.pushPose();
        pose.translate(7.8 * PX, 11.6 * PX, 8.4 * PX);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.4, -1.0, -1.0, 0.6, 1.0, 1.0,
                72, 0, 80, 8, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        pose.mulPose(Axis.XP.rotationDegrees(reclaimMode ? -180 : 0));
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, 0.1, -0.4, -0.5, 1.1, 1.0, 0.5,
                56, 32, 64, 40, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        pose.popPose();

        pose.pushPose();
        pose.translate(15.2 * PX, 8.7 * PX, 12.2 * PX);
        pose.mulPose(Axis.XP.rotationDegrees(valve * 70F));
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -1.0, -0.5, -0.5, 0.75, 0.5, 0.5,
                32, 0, 34, 2, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.2, 1.0, -1.0, 0.8, 2.0, 1.0,
                64, 0, 66, 2, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.2, -2.0, -1.0, 0.8, -1.0, 1.0,
                64, 0, 66, 2, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.2, -1.0, -2.0, 0.8, 1.0, -1.0,
                64, 0, 66, 2, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.2, -1.0, 1.0, 0.8, 1.0, 2.0,
                64, 0, 66, 2, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.3, -1.0, -0.5, 0.7, 1.0, 0.5,
                112, 0, 114, 2, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.4, -0.5, -1.0, 0.6, 0.5, 1.0,
                112, 0, 114, 2, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        pose.popPose();

        pose.pushPose();
        pose.translate(12.2 * PX, 7.0 * PX, 8.0 * PX);
        pose.mulPose(Axis.YP.rotationDegrees(receiver ? -180 : -270));
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.5, -0.4, -0.5, 0.5, 0.6, 0.5,
                48, 32, 56, 40, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        WorkshopRenderBits.sheetBox(pose, buffers, sheet, -0.5, -0.8, 0.0, 0.5, 0.2, 2.0,
                56, 32, 64, 40, SHEET_W, SHEET_H, BrewingPalette.WHITE, light);
        pose.popPose();
    }

    /** Legacy purification or passive reclamation fallback for unmigrated batches. */
    private static void renderLegacyCharge(AlembicBlockEntity be, PoseStack pose, MultiBufferSource buffers, int light) {
        if (be.view().state() == null || be.view().material().isEmpty()) return;
        for (int i = 0; i < Math.min(AlembicBlockEntity.INPUT_SIZE, be.view().servings()); i++) {
            ApparatusBits.bottle(pose, buffers, be.getLevel(), be.view().material(), 1.6 + (i % 3) * 2.0, 3.0, 1.6 + (i / 3) * 2.0, 1, true, 0, 0, light);
        }
        StationVisual visual = be.visual();
        if (visual.alembic().collectedFraction() > 0) {
            var b = StationAnchors.ALEMBIC_RECEIVER_FILL;
            ApparatusBits.liquidFill(pose, buffers, b.minX() * 16, b.minY() * 16, b.minZ() * 16,
                    b.maxX() * 16, b.maxY() * 16, b.maxZ() * 16,
                    visual.alembic().collectedFraction(), BrewingPalette.withAlpha(BrewingPalette.GLASS_BODY_RGB, 175), light);
        }
    }

    @Override
    public boolean shouldRenderOffScreen(AlembicBlockEntity be) {
        return false;
    }
}
