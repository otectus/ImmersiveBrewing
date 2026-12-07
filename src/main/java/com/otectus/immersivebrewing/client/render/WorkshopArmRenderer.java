package com.otectus.immersivebrewing.client.render;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.util.FastColor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Rigid vanilla arms, composited after the station's glass, liquid and effects. */
public final class WorkshopArmRenderer {
    private static final float PX = 1F / 16F;
    private static final List<Arm> PENDING = new ArrayList<>();
    // A private buffer avoids flushing or changing another renderer's translucent batches.
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(4096));
    private static ModelPart classic, slim;

    private record Arm(Matrix4f pose, Matrix3f normal, ResourceLocation skin, boolean slim, boolean right,
                       boolean sleeve, float opacity, int light) {}

    /** The hand centre is the anchor. Translation and rotation never change the 4x12x4 (3x12x4 slim) geometry. */
    private static void poseArm(PoseStack pose, Vec3 grip, Vec3 toward, boolean slim, boolean right) {
        Vec3 direction = toward.lengthSqr() < 1.0e-8 ? new Vec3(0, 0, -1) : toward.normalize();
        pose.translate(grip.x * PX, grip.y * PX, grip.z * PX);
        pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0),
                new Vector3f((float) -direction.x, (float) -direction.y, (float) -direction.z)));
        pose.translate((right ? 1 : -1) * (slim ? .5F : 1F) * PX, -10F * PX, 0);
    }

    public static void queue(PoseStack pose, ResourceLocation skin, boolean slim, boolean right, boolean sleeve,
                             Vec3 grip, Vec3 toward, float opacity, int light) {
        if (opacity <= 0) return;
        pose.pushPose();
        poseArm(pose, grip, toward, slim, right);
        PENDING.add(new Arm(new Matrix4f(pose.last().pose()), new Matrix3f(pose.last().normal()),
                skin, slim, right, sleeve, opacity, light));
        pose.popPose();
    }

    private static ModelPart model(boolean narrow) {
        ModelPart root = narrow ? slim : classic;
        if (root == null) {
            root = Minecraft.getInstance().getEntityModels().bakeLayer(narrow ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER);
            for (String name : List.of("right_arm", "left_arm", "right_sleeve", "left_sleeve")) {
                ModelPart part = root.getChild(name);
                part.setPos(0, 0, 0);
                part.setRotation(0, 0, 0);
            }
            if (narrow) slim = root; else classic = root;
        }
        return root;
    }

    private static void draw(PoseStack pose, MultiBufferSource buffers, ResourceLocation skin, boolean slim,
                             boolean right, boolean sleeve, float opacity, int light) {
        ModelPart root = model(slim);
        String side = right ? "right" : "left";
        // Cull back faces so a translucent box does not accumulate four overlapping skin layers.
        VertexConsumer vertices = buffers.getBuffer(RenderType.itemEntityTranslucentCull(skin));
        if (opacity < 1) vertices = new ShoulderFade(vertices, pose.last().pose());
        root.getChild(side + "_arm").render(pose, vertices, light, OverlayTexture.NO_OVERLAY, FastColor.ARGB32.colorFromFloat(opacity, 1, 1, 1));
        if (sleeve) root.getChild(side + "_sleeve").render(pose, vertices, light, OverlayTexture.NO_OVERLAY,
                FastColor.ARGB32.colorFromFloat(opacity * .55F, 1, 1, 1));
    }

    /** Feather the unattached shoulder into the view, without lengthening, tapering or cropping the vanilla mesh. */
    private static final class ShoulderFade implements VertexConsumer {
        private final VertexConsumer inner;
        private final Matrix4f inverse;
        private final Vector3f local = new Vector3f();
        private float fade;

        private ShoulderFade(VertexConsumer inner, Matrix4f transform) {
            this.inner = inner;
            inverse = new Matrix4f(transform).invert();
        }

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            inverse.transformPosition(local.set(x, y, z));
            fade = Math.max(0, Math.min(1, (local.y * 16 + 2) / 12));
            inner.addVertex(x, y, z);
            return this;
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { inner.setColor(r, g, b, Math.round(a * fade)); return this; }
        @Override public VertexConsumer setUv(float u, float v) { inner.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { inner.setUv1(u, v); return this; }
        @Override public VertexConsumer setUv2(int u, int v) { inner.setUv2(u, v); return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { inner.setNormal(x, y, z); return this; }
    }

    public static void renderStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
            PENDING.clear();
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES && !PENDING.isEmpty()) {
            // Depth testing still lets solid apparatus occlude the arm. Drawing after world translucency means the
            // arm's depth cannot erase the liquid or glass which the player needs to see through it. In Fabulous,
            // use the same item/entity target as those materials, before the final fullscreen composite writes depth.
            PoseStack pose = new PoseStack();
            try {
                for (Arm arm : PENDING) {
                    pose.last().pose().set(arm.pose);
                    pose.last().normal().set(arm.normal);
                    draw(pose, BUFFERS, arm.skin, arm.slim, arm.right, arm.sleeve, arm.opacity, arm.light);
                }
                BUFFERS.endBatch();
            } finally {
                PENDING.clear();
            }
        }
    }

    public static void clear() {
        PENDING.clear();
        classic = slim = null;
    }

    private WorkshopArmRenderer() {}
}
