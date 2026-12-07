package com.otectus.immersivebrewing.client.presentation.geo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

import java.util.function.Consumer;

/**
 * Draws one GeckoLib rig inside a renderer's own frame (the block entity renderer's stack, already turned to the station's
 * facing, in blocks; or a tool's own frame): no translation or facing of its own, so the rig lines up with the procedural
 * liquid, the pick volumes, the anchors and the arms in all four facings. The caller hands over the pose for this one draw
 * ({@link #draw}); nothing is remembered between draws, so one renderer serves every station and every Ponder preview with
 * their own per-instance animatables ({@link StationRig}).
 *
 * <p>A rig whose model is missing or fails (a broken resource pack) is reported once and {@link #draw} returns false; the
 * caller then draws its procedural parts, and the station keeps working. A resource reload tries again.</p>
 */
public final class RigRenderer extends GeoObjectRenderer<GeoAnimatable> {
    private final Model rig;
    private boolean failed;

    public RigRenderer(String name) {
        this(new Model(name, ImmersiveBrewing.id("textures/rig/" + name + ".png")));
    }

    public RigRenderer(String name, ResourceLocation texture) {
        this(new Model(name, texture));
    }

    private RigRenderer(Model model) {
        super(model);
        this.rig = model;
    }

    public ResourceLocation animations() {
        return rig.animations;
    }

    public ResourceLocation model() {
        return rig.model;
    }

    /**
     * Draws the rig at the pose stack's origin.
     *
     * @param pose sets the bones for this draw (after {@link RigClip#rest})
     * @return false when the rig can not be drawn (the caller draws its fallback)
     */
    public boolean draw(PoseStack stack, MultiBufferSource buffers, int light, GeoAnimatable owner, Consumer<BakedGeoModel> pose) {
        if (failed) return false;
        if (GeckoLibCache.getBakedModels().get(rig.model) == null) {
            failed = true;
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: the GeckoLib rig {} is missing; its parts are drawn the plain way, the work is unaffected",
                    rig.model);
            return false;
        }
        rig.pose = pose;
        stack.pushPose();
        try {
            defaultRender(stack, owner, buffers, null, null, 0F, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true), light);
            return true;
        } catch (RuntimeException e) {
            failed = true;
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: the GeckoLib rig {} could not be drawn and is replaced by plain parts", rig.model, e);
            return false;
        } finally {
            stack.popPose();
            rig.pose = null;
        }
    }

    /** No offset: the caller's frame is the rig's frame. */
    @Override
    public void preRender(PoseStack poseStack, GeoAnimatable animatable, BakedGeoModel model, MultiBufferSource bufferSource, VertexConsumer buffer,
                          boolean isReRender, float partialTick, int packedLight, int packedOverlay, int colour) {
        this.objectRenderTranslations = new org.joml.Matrix4f(poseStack.last().pose());
    }

    /** Whether this rig has drawn without failing so far. */
    public boolean working() {
        return !failed;
    }

    /** After a resource reload a rig that failed is tried again. */
    public void reset() {
        failed = false;
    }

    private static final class Model extends GeoModel<GeoAnimatable> {
        final ResourceLocation model;
        final ResourceLocation texture;
        final ResourceLocation animations;
        @Nullable
        Consumer<BakedGeoModel> pose;

        Model(String name, ResourceLocation texture) {
            this.model = ImmersiveBrewing.id("geo/" + name + ".geo.json");
            this.texture = texture;
            this.animations = ImmersiveBrewing.id("animations/" + name + ".animation.json");
        }

        @Override
        public ResourceLocation getModelResource(GeoAnimatable animatable) {
            return model;
        }

        @Override
        public ResourceLocation getTextureResource(GeoAnimatable animatable) {
            return texture;
        }

        @Override
        public ResourceLocation getAnimationResource(GeoAnimatable animatable) {
            return animations;
        }

        /** No controller pass (GeckoLib's clock is model-wide): the caller's pose is applied on every render. */
        @Override
        public void handleAnimations(GeoAnimatable animatable, long instanceId, AnimationState<GeoAnimatable> state, float partialTick) {
            Consumer<BakedGeoModel> current = pose;
            if (current != null) current.accept(getBakedModel(model));
        }
    }
}
