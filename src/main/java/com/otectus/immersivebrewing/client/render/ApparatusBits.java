package com.otectus.immersivebrewing.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.otectus.immersivebrewing.client.presentation.BrewingPalette;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Drawing pieces for the close-up apparatus (handoff 4, 7, 8.5), in model pixels of a north-facing station: a readable
 * glass bottle with its real fill level and stopper, translucent glass and liquid boxes, ghosts for missing supplies,
 * the player's own arm gripping a tool or vessel, and small text laid on a page. Shared by the idle, focused and
 * observer views, so there is one apparatus for every viewer.
 */
public final class ApparatusBits {
    public static final float PX = 1F / 16F;
    private static final int COMMON_SHEET = 32;
    private static final float LIQUID_FILL_TICKS = 4F;
    /** Lift (model pixels) of a surface quad over the face it lies on, enough to keep it clear of depth fighting. */
    private static final double MENISCUS_LIFT = 0.02;
    private static final ResourceLocation COMMON = ResourceLocation.fromNamespaceAndPath("immersive_brewing", "block/apparatus_common");
    private static final ResourceLocation GLASS = ResourceLocation.fromNamespaceAndPath("immersive_brewing", "block/alembic_glass");
    private static final ResourceLocation PLAIN = ResourceLocation.fromNamespaceAndPath("immersive_brewing", "block/apparatus_neutral");

    private static final class FillTrack {
        float value;
        float from;
        double changed = Double.NEGATIVE_INFINITY;
    }

    private static final Map<Object, FillTrack> FILL_TRACKS = new WeakHashMap<>();

    public static TextureAtlasSprite common() {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(COMMON);
    }

    public static TextureAtlasSprite glass() {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(GLASS);
    }

    public static TextureAtlasSprite plain() {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(PLAIN);
    }

    /** A translucent box between two model-pixel corners (glass, liquid, foam), every face, sorted with the world's translucency. */
    public static void clearBox(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite, double x0, double y0, double z0, double x1, double y1,
                                double z1, int argb, int light) {
        RenderBits.translucentPrism(pose,buffers,sprite,(float)x0*PX,(float)y0*PX,(float)z0*PX,(float)x1*PX,(float)y1*PX,(float)z1*PX,argb,light);
    }

    /** Interpolates container fill changes smoothly over 4 ticks for observers and focus views. */
    public static float smoothFill(@Nullable Object key, float target, double now) {
        float clamped = Mth.clamp(target, 0F, 1F);
        if (key == null) return clamped;
        FillTrack track = FILL_TRACKS.get(key);
        if (track == null) {
            track = new FillTrack();
            track.value = clamped;
            track.from = clamped;
            FILL_TRACKS.put(key, track);
            return clamped;
        }
        if (Math.abs(track.value - clamped) > 0.002F) {
            track.from = shownFill(track, now);
            track.value = clamped;
            track.changed = now;
        }
        return shownFill(track, now);
    }

    private static float shownFill(FillTrack track, double now) {
        double dt = now - track.changed;
        if (dt >= LIQUID_FILL_TICKS || dt < 0) return track.value;
        float p = (float) (dt / LIQUID_FILL_TICKS);
        float ease = p * p * (3F - 2F * p);
        return Mth.lerp(ease, track.from, track.value);
    }

    /**
     * Draws translucent container contents using the solid tintable patch on {@code apparatus_common.png}, with a lighter
     * meniscus band at the top surface. Coordinates are model pixels inside the vessel.
     */
    public static void liquidFill(PoseStack pose, MultiBufferSource buffers, double x0, double y0, double z0, double x1, double y1,
                                  double z1, float fill, int argb, int light) {
        float clamped = Mth.clamp(fill, 0F, 1F);
        if (clamped <= 0.01F || y1 <= y0) return;
        double topY = y0 + (y1 - y0) * clamped;
        TextureAtlasSprite sprite = common();
        WorkshopRenderBits.translucentSheetBox(pose, buffers, sprite, x0, y0, z0, x1, topY, z1,
                0, 16, 8, 24, COMMON_SHEET, COMMON_SHEET, argb, light);
        // The meniscus is a single lighter quad just over the surface: a second box sharing the liquid's side planes
        // would z-fight with it as a flickering band.
        int meniscusColor = BrewingPalette.withAlpha(BrewingPalette.mix(argb, BrewingPalette.WHITE, 0.28F),
                Math.min(255, ((argb >>> 24) & 0xFF) + 32));
        WorkshopRenderBits.translucentSheetTop(pose, buffers, sprite, x0, z0, x1, z1, topY + MENISCUS_LIFT,
                0, 16, 8, 24, COMMON_SHEET, COMMON_SHEET, meniscusColor, light);
    }

    /** Shared ceramic dose cup drawn from {@code apparatus_common.png}, with optional filled reagent/liquid layer. */
    public static void doseCup(PoseStack pose, MultiBufferSource buffers, double x, double y, double z, boolean filled, int fillRgb,
                               float fillFraction, int light) {
        TextureAtlasSprite sprite = common();
        // Outer ceramic cup body (u: 8..16, v: 0..8)
        WorkshopRenderBits.sheetBox(pose, buffers, sprite, x - 1.15, y, z - 1.15, x + 1.15, y + 1.35, z + 1.15,
                8, 0, 16, 8, COMMON_SHEET, COMMON_SHEET, BrewingPalette.WHITE, light);
        // Rim interior accent (u: 16..24, v: 0..8)
        WorkshopRenderBits.sheetBox(pose, buffers, sprite, x - 0.9, y + 1.25, z - 0.9, x + 0.9, y + 1.4, z + 0.9,
                16, 0, 24, 8, COMMON_SHEET, COMMON_SHEET, BrewingPalette.WHITE, light);
        if (filled && fillFraction > 0.01F) {
            // The cup is drawn solid, so its contents show as the surface inside the rim (a box inside the body would be
            // hidden by it); a fuller cup shows a wider surface.
            double r = 0.5 + 0.28 * Mth.clamp(fillFraction, 0F, 1F);
            int surface = BrewingPalette.withAlpha(fillRgb, 0.92F);
            WorkshopRenderBits.translucentSheetTop(pose, buffers, sprite, x - r, z - r, x + r, z + r, y + 1.4 + MENISCUS_LIFT,
                    0, 16, 8, 24, COMMON_SHEET, COMMON_SHEET, surface, light);
        }
    }

    // ---- bottles ----

    private static final int BOTTLE_DEFAULT_RGB = 0x9FC8E8;
    private static final int BOTTLE_SHELL_RGB = 0xC4DDE9;
    private static final int BOTTLE_NECK_RGB = 0x9EBFCF;
    private static final int BOTTLE_LIP_RGB = 0xBCD5DD;
    private static final int BOTTLE_GLINT_A_RGB = 0xDCF1EF;
    private static final int BOTTLE_GLINT_B_RGB = 0x8AA9B9;
    private static final int BOTTLE_CORK_RGB = 0xBC8252;

    /** How a bottle reads at a glance: its shape by container, its contents and fill, and whether it is stoppered. */
    public static void bottle(PoseStack pose, MultiBufferSource buffers, @Nullable Level level, ItemStack stack, double x, double y, double z, float fill,
                              boolean stopper, float tilt, float yaw, int light) {
        if (stack.isEmpty()) return;
        boolean potion = stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION);
        boolean glassBottle = stack.is(Items.GLASS_BOTTLE);
        if (!potion && !glassBottle) {
            // Anything that is not a bottle shows as its own item (a modded container keeps its identity).
            WorkshopRenderBits.item(pose, buffers, level, stack, x, y + 1.6, z, 0.26F, yaw, 0, light, 7);
            return;
        }
        boolean splash = stack.is(Items.SPLASH_POTION), lingering = stack.is(Items.LINGERING_POTION);
        int color = potion ? PotionContentsService.colorRgb(stack) : BOTTLE_DEFAULT_RGB;
        pose.pushPose();
        pose.translate(x * PX, y * PX, z * PX);
        if (yaw != 0) pose.mulPose(Axis.YP.rotationDegrees(yaw));
        if (tilt != 0) {
            // Tipped about the base's far edge (toward the station's back), so the neck swings out over the vessel.
            pose.translate(0, 0, 0.8F * PX);
            pose.mulPose(Axis.XP.rotationDegrees(tilt));
            pose.translate(0, 0, -0.8F * PX);
        }
        TextureAtlasSprite glass = plain();
        float w = lingering ? 1.10F : 1.00F, body = lingering ? 1.85F : 2.1F;
        float shoulder = body + .55F, mouth = 3.65F, neckOffset = splash ? .38F : 0;
        // One chamfered flask outline: joined walls have no internal top/bottom planes.
        int shell = BrewingPalette.withAlpha(BOTTLE_SHELL_RGB, 0x28);
        int shoulderColor = BrewingPalette.withAlpha(BOTTLE_NECK_RGB, 0x58);
        int neckColor = BrewingPalette.withAlpha(BOTTLE_NECK_RGB, 0x90);
        int lipColor = BrewingPalette.withAlpha(BOTTLE_LIP_RGB, 0xB0);
        vessel(pose,buffers,glass,0,.3F,w-.22F,w,0,0,true,false,shell,light);
        vessel(pose,buffers,glass,.3F,body,w,w,0,0,false,false,shell,light);
        vessel(pose,buffers,glass,body,shoulder,w,.34F,0,0,false,false,shoulderColor,light);
        vessel(pose,buffers,glass,shoulder,mouth,.34F,.34F,0,neckOffset,false,false,neckColor,light);
        vessel(pose,buffers,glass,mouth-.12F,mouth+.12F,.46F,.46F,neckOffset,neckOffset,false,false,lipColor,light);
        if (potion && fill > .01F) {
            float fillY=.24F+(body-.3F)*Math.max(0,Math.min(1,fill));
            float lowerY=Math.min(.36F,fillY),lowerRadius=w-.27F+(lowerY-.24F)/.12F*.13F;
            int liquid = BrewingPalette.withAlpha(color, 0xCE);
            vessel(pose,buffers,glass,.24F,lowerY,w-.27F,lowerRadius,0,0,true,fillY<=.36F,liquid,light);
            if(fillY>.36F) vessel(pose,buffers,glass,.36F,fillY,w-.14F,w-.14F,0,0,false,true,liquid,light);
        }
        RenderBits.glassHighlight(pose,buffers,glass,-w*.48F*PX,.6F*PX,-w*.28F*PX,1.5F*PX,(-w-.006F)*PX,
                BrewingPalette.withAlpha(BOTTLE_GLINT_A_RGB, 0xC0),light);
        RenderBits.glassHighlight(pose,buffers,glass,w*.32F*PX,.45F*PX,w*.48F*PX,.8F*PX,(-w-.006F)*PX,
                BrewingPalette.withAlpha(BOTTLE_GLINT_B_RGB, 0x70),light);
        if(stopper) WorkshopRenderBits.box(pose,buffers,neckOffset-.3,mouth-.12,-.3,neckOffset+.3,mouth+.52,.3,
                BrewingPalette.withAlpha(BOTTLE_CORK_RGB, 0xFF),light);
        pose.popPose();
    }

    private static void vessel(PoseStack pose,MultiBufferSource buffers,TextureAtlasSprite sprite,
                               float y0,float y1,float r0,float r1,float x0,float x1,boolean bottom,boolean top,int color,int light) {
        RenderBits.vesselSection(pose,buffers,sprite,y0*PX,y1*PX,r0*PX,r1*PX,x0*PX,x1*PX,bottom,top,color,light);
    }

    /** Same flask proportions in smaller apparatus racks; size changes without squeezing the silhouette. */
    public static void bottleScaled(PoseStack pose,MultiBufferSource buffers,@Nullable Level level,ItemStack stack,
                                    double x,double y,double z,float size,int light) {
        pose.pushPose();pose.translate(x*PX,y*PX,z*PX);pose.scale(size,size,size);
        bottle(pose,buffers,level,stack,0,0,0,stack.is(Items.GLASS_BOTTLE)?0:1,!stack.is(Items.GLASS_BOTTLE),0,0,light);
        pose.popPose();
    }

    // ---- ghosts (missing supplies shown where they belong) ----

    /** A faint, unlit item where a missing supply goes. Purely a hint: it can not be taken or counted. */
    public static void ghost(PoseStack pose, MultiBufferSource buffers, @Nullable Level level, ItemStack stack, double x, double y, double z, float scale,
                             float pitch, long time) {
        if (stack.isEmpty()) return;
        double motion = com.otectus.immersivebrewing.client.presentation.PresentationPolicy.current().decorativeMotion();
        float pulse = 0.35F + 0.1F * (float) (Math.sin(time * 0.12) * motion);
        MultiBufferSource faint = SeeThroughItems.faded(buffers, pulse);
        pose.pushPose();
        pose.translate(x * PX, y * PX, z * PX);
        if (pitch != 0) pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.scale(scale, scale, scale);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, BrewingPalette.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose, faint, level, 3);
        pose.popPose();
    }

    // ---- the player's arm at a grip (handoff 7.4) ----

    /**
     * Draws a vanilla-sized translucent player arm reaching a grip point from the player's side: their own skin and model (slim or
     * standard) and hand (main arm, or the left in the left-handed presentation). Nothing is drawn for an unknown or
     * invisible holder, or when the hand style is tools-only.
     *
     * @param grip   the grip point, model pixels
     * @param toward the direction the forearm extends from the hand (toward the player's body), model space
     */
    private static final java.util.Set<UUID> DRAWN_HANDS = new java.util.HashSet<>();
    public static void beginFrame() { DRAWN_HANDS.clear(); }
    public static void clearHands() { DRAWN_HANDS.clear(); FILL_TRACKS.clear(); WorkshopArmRenderer.clear(); }

    public static void arm(PoseStack pose, MultiBufferSource buffers, @Nullable UUID holder, Vec3 grip, Vec3 toward, int light) {
        if (holder == null || ClientConfig.get(ClientConfig.HANDS) == ClientConfig.HandStyle.TOOLS_ONLY) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getPlayerByUUID(holder) instanceof AbstractClientPlayer player)) return;
        if (player.isInvisible() || !DRAWN_HANDS.add(holder)) return;
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        if (ClientConfig.get(ClientConfig.MIRROR_TOOLS)) right = !right;
        // Every task and view uses the same arm. Only its rigid pose follows the grip; neither the camera's
        // viewport nor the distance to an off-screen point may resize the player's anatomy or stretch their skin.
        Vec3 direction = new Vec3(right ? -Math.abs(toward.x) : Math.abs(toward.x), toward.y, toward.z);
        PlayerSkin skin = player.getSkin();
        WorkshopArmRenderer.queue(pose, skin.texture(), skin.model() == PlayerSkin.Model.SLIM, right,
                player.isModelPartShown(right ? net.minecraft.world.entity.player.PlayerModelPart.RIGHT_SLEEVE
                        : net.minecraft.world.entity.player.PlayerModelPart.LEFT_SLEEVE),
                grip, direction, ClientConfig.get(ClientConfig.ARM_OPACITY).floatValue(), light);
    }

    // ---- page text ----

    /**
     * Text laid flat on the current pose's XZ plane facing up (+Y), starting at a model-pixel point; {@code size} is the
     * line height in model pixels. Used for the recipe page and rack labels.
     */
    public static void text(PoseStack pose, MultiBufferSource buffers, Component text, double x, double y, double z, float size, int argb,
                            boolean centred, int light) {
        var font = Minecraft.getInstance().font;
        float scale = size * PX / 9F;
        pose.pushPose();
        pose.translate(x * PX, y * PX, z * PX);
        // A sign's upright text (readable from +Z), turned to face a viewer on the station's near side, then laid back
        // flat: lines run toward the viewer, letters to the viewer's right.
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.scale(scale, -scale, scale);
        float dx = centred ? -font.width(text) / 2F : 0;
        font.drawInBatch(text, dx, 0, argb, false, pose.last().pose(), buffers, net.minecraft.client.gui.Font.DisplayMode.POLYGON_OFFSET, 0, light);
        pose.popPose();
    }

    private ApparatusBits() {}
}
