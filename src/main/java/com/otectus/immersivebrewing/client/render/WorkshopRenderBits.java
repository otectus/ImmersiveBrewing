package com.otectus.immersivebrewing.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.otectus.immersivebrewing.client.presentation.BrewingPalette;
import com.otectus.immersivebrewing.client.workshop.ClientWorkshop;
import com.otectus.immersivebrewing.client.workshop.WorkshopTargets;
import com.otectus.immersivebrewing.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.UUID;

/**
 * Drawing helpers for the hands-on apparatus, in model pixels of a north-facing station (the pose is already turned by
 * {@link RenderBits#face}). Shared by the idle, focused and spectator views: there is one apparatus, drawn from the
 * synced state, with only the local player's own held tool taken from their hand.
 */
public final class WorkshopRenderBits {
    public static final float PX = 1F / 16F;

    /** An item standing at a model-pixel point. */
    public static void item(PoseStack pose, MultiBufferSource buffers, @Nullable Level level, ItemStack stack, double x, double y, double z,
                            float scale, float yaw, float pitch, int light, int seed) {
        if (stack.isEmpty()) return;
        pose.pushPose();
        pose.translate(x * PX, y * PX, z * PX);
        if (yaw != 0) pose.mulPose(Axis.YP.rotationDegrees(yaw));
        if (pitch != 0) pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.scale(scale, scale, scale);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, level, seed);
        pose.popPose();
    }

    /** An opaque box between two model-pixel corners. */
    public static void box(PoseStack pose, MultiBufferSource buffers, double x0, double y0, double z0, double x1, double y1, double z1, int argb, int light) {
        RenderBits.prism(pose, buffers, (float) x0 * PX, (float) y0 * PX, (float) z0 * PX, (float) x1 * PX, (float) y1 * PX, (float) z1 * PX, argb, light);
    }

    public static void material(PoseStack pose, MultiBufferSource buffers, RenderBits.MaterialKind material,
                                double x0,double y0,double z0,double x1,double y1,double z1,int light) {
        RenderBits.prism(pose,buffers,material,(float)x0*PX,(float)y0*PX,(float)z0*PX,(float)x1*PX,(float)y1*PX,(float)z1*PX,BrewingPalette.WHITE,light);
    }

    /** An opaque box sampling an explicit pixel region (u0..u1, v0..v1) from an authored sprite sheet. */
    public static void sheetBox(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite,
                                double x0, double y0, double z0, double x1, double y1, double z1,
                                float u0, float v0, float u1, float v1, int sheetW, int sheetH, int argb, int light) {
        RenderBits.uvPrism(pose, buffers, RenderBits.opaque(), sprite,
                (float) x0 * PX, (float) y0 * PX, (float) z0 * PX,
                (float) x1 * PX, (float) y1 * PX, (float) z1 * PX,
                u0, v0, u1, v1, sheetW, sheetH, argb, light);
    }

    /** A translucent box sampling an explicit pixel region (u0..u1, v0..v1) from an authored sprite sheet. */
    public static void translucentSheetBox(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite,
                                           double x0, double y0, double z0, double x1, double y1, double z1,
                                           float u0, float v0, float u1, float v1, int sheetW, int sheetH, int argb, int light) {
        RenderBits.uvPrism(pose, buffers, RenderBits.translucent(), sprite,
                (float) x0 * PX, (float) y0 * PX, (float) z0 * PX,
                (float) x1 * PX, (float) y1 * PX, (float) z1 * PX,
                u0, v0, u1, v1, sheetW, sheetH, argb, light);
    }

    /** A translucent horizontal quad sampling an explicit pixel region from an authored sprite sheet (model pixels). */
    public static void translucentSheetTop(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite,
                                           double x0, double z0, double x1, double z1, double y,
                                           float u0, float v0, float u1, float v1, int sheetW, int sheetH, int argb, int light) {
        RenderBits.uvTop(pose, buffers, RenderBits.translucent(), sprite,
                (float) x0 * PX, (float) z0 * PX, (float) x1 * PX, (float) z1 * PX, (float) y * PX,
                u0, v0, u1, v1, sheetW, sheetH, argb, light);
    }

    public static void decal(PoseStack pose, MultiBufferSource buffers, String kind,double x,double y,double z,double radius,int argb,int light) {
        RenderBits.decal(pose,buffers,kind,(float)(x-radius)*PX,(float)(z-radius)*PX,(float)(x+radius)*PX,(float)(z+radius)*PX,(float)y*PX,argb,light);
    }

    /** A box whose x extent follows the left-handed presentation (mirrored and kept ordered). */
    public static void boxM(PoseStack pose, MultiBufferSource buffers, double x0, double y0, double z0, double x1, double y1, double z1, int argb, int light) {
        double a = mirror(x0), b = mirror(x1);
        box(pose, buffers, Math.min(a, b), y0, z0, Math.max(a, b), y1, z1, argb, light);
    }

    /** A horizontal translucent surface at a model-pixel height. */
    public static void surface(PoseStack pose, MultiBufferSource buffers, double x0, double z0, double x1, double z1, double y, int argb, int light) {
        RenderBits.surface(pose, buffers, (float) x0 * PX, (float) z0 * PX, (float) x1 * PX, (float) z1 * PX, (float) y * PX, argb, light);
    }

    /** A falling stream between two model-pixel points: a tapered two-plane flow ribbon (1 px lip -> 2 px drop) plus landing ripple. */
    public static void stream(PoseStack pose, MultiBufferSource buffers, double fx, double fy, double fz, double tx, double ty, double tz, int argb, int light) {
        VertexConsumer vc = buffers.getBuffer(RenderBits.translucent());
        TextureAtlasSprite sprite = RenderBits.brewFlow();
        Matrix4f m = pose.last().pose();
        float a = (argb >>> 24) / 255F, r = (argb >> 16 & 0xFF) / 255F, g = (argb >> 8 & 0xFF) / 255F, b = (argb & 0xFF) / 255F;
        float topW = 0.45F * PX;
        float botW = 0.90F * PX;
        for (int axis = 0; axis < 2; axis++) {
            float oxTop = axis == 0 ? topW : 0, ozTop = axis == 1 ? topW : 0;
            float oxBot = axis == 0 ? botW : 0, ozBot = axis == 1 ? botW : 0;
            float[][] quad = {
                    {(float) fx * PX - oxTop, (float) fy * PX, (float) fz * PX - ozTop},
                    {(float) tx * PX - oxBot, (float) ty * PX, (float) tz * PX - ozBot},
                    {(float) tx * PX + oxBot, (float) ty * PX, (float) tz * PX + ozBot},
                    {(float) fx * PX + oxTop, (float) fy * PX, (float) fz * PX + ozTop}};
            for (int pass = 0; pass < 2; pass++) for (int n = 0; n < 4; n++) {
                int i = pass == 0 ? n : 3 - n;
                float[] c = quad[i];
                vc.vertex(m, c[0], c[1], c[2]).color(r, g, b, a)
                        .uv(sprite.getU(i < 2 ? 0 : 16), sprite.getV(i == 0 || i == 3 ? 0 : 16))
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(pose.last().normal(), axis == 1 ? 1 : 0, 0, axis == 0 ? 1 : 0).endVertex();
            }
        }
        int rippleColor = BrewingPalette.withAlpha(argb, Math.min(220, ((argb >>> 24) & 0xFF) * 3 / 4));
        RenderBits.decal(pose, buffers, "ripple", (float) (tx - 1.1) * PX, (float) (tz - 1.1) * PX,
                (float) (tx + 1.1) * PX, (float) (tz + 1.1) * PX, (float) (ty + 0.03) * PX, rippleColor, light);
    }

    /** Soft round contact shadow projected below a lifted or carried object, fading with height above surface. */
    public static void contactShadow(PoseStack pose, MultiBufferSource buffers, double x, double surfaceY, double z,
                                     double heightAbove, double baseRadius, int light) {
        if (heightAbove < -0.5 || heightAbove > 6.5) return;
        float falloff = (float) Math.max(0.0, 1.0 - Math.max(0.0, heightAbove) / 6.5);
        int alpha = Math.round(falloff * 145F);
        if (alpha <= 6) return;
        double radius = baseRadius * (1.0 - 0.25 * (1.0 - falloff));
        RenderBits.decal(pose, buffers, "shadow",
                (float) (x - radius) * PX, (float) (z - radius) * PX,
                (float) (x + radius) * PX, (float) (z + radius) * PX,
                (float) (surfaceY + 0.025) * PX, BrewingPalette.withAlpha(BrewingPalette.LINE, alpha), light);
    }

    /**
     * The pose of a tool as everyone should see it: the local player's own hand when they hold it, else the holder's
     * synced pose, else null (resting). Returns {u, v, contact, deep} in normalised work-plane coordinates.
     */
    @Nullable
    public static double[] toolPose(BlockPos pos, CompoundTag snapshot, int part) {
        var player = Minecraft.getInstance().player;
        if (pos.equals(com.otectus.immersivebrewing.client.presentation.PresentationScope.localFocus()) && ClientWorkshop.tool() == part) {
            return new double[] {ClientWorkshop.shownU(), ClientWorkshop.shownV(), ClientWorkshop.contact() ? 1 : 0, ClientWorkshop.deep() ? 1 : 0};
        }
        WorkshopTargets.View view = new WorkshopTargets.View(null, null, snapshot);
        CompoundTag held = view.pose(part);
        if (held == null) return null;
        UUID holder = held.hasUUID("id") ? held.getUUID("id") : null;
        // Our own lease without our local hand (we just put it down): draw it resting.
        if (player != null && holder != null && holder.equals(player.getUUID()) && pos.equals(com.otectus.immersivebrewing.client.presentation.PresentationScope.localFocus())) return null;
        if (held.getBoolean("carry")) return null; // a carried bottle or cup, not a tool
        return new double[] {held.getFloat("x"), held.getFloat("z"), held.getBoolean("contact") ? 1 : 0, held.getBoolean("deep") ? 1 : 0};
    }

    /** Mirrors an x coordinate for the left-handed presentation (the parts acted on do not move). */
    public static double mirror(double x) {
        return ClientConfig.get(ClientConfig.MIRROR_TOOLS) ? 16 - x : x;
    }

    /** Linear colour mix of two RGB values. */
    public static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) ((a >> 16 & 0xFF) * (1 - t) + (b >> 16 & 0xFF) * t);
        int g = (int) ((a >> 8 & 0xFF) * (1 - t) + (b >> 8 & 0xFF) * t);
        int bl = (int) ((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return r << 16 | g << 8 | bl;
    }

    private WorkshopRenderBits() {}
}
