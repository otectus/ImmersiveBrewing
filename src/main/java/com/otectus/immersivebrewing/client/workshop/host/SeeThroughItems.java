package com.otectus.immersivebrewing.client.workshop.host;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.integration.diegesis.DiegesisPresence;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Buffers that draw any item see-through, for the hints that show a missing supply where it goes. An item can ask for an icon,
 * a block's cutout or solid sheet, an entity model with a texture of its own (a skull, a shield) and the enchantment glint in
 * its own buffer, none of which one fixed see-through type can stand in for: each type it asks for is drawn through a
 * translucent twin with the same texture, at the asked alpha. Drawing only: it has nothing to do with a station session, and
 * both hosts and the demonstrations use it.
 *
 * <p>With Diegesis installed its public helper does this ({@code DiegesisClient.tinted}, since 1.0.0-beta.14, through
 * {@link LibraryTint}); Diegesis is optional, so without it, or if its helper fails, Brewing's own twin below does the same
 * (adapted from that helper, Copyright (c) 2026 Pocky, MIT License; the notice ships as
 * {@code META-INF/licenses/Diegesis-MIT.txt}). This class names no library type.</p>
 */
public final class SeeThroughItems {
    /** Opaque entity types (by their name in 1.20.1) whose texture an item's own model names. */
    private static final Set<String> OPAQUE_ENTITY = Set.of("entity_solid", "entity_cutout", "entity_cutout_no_cull",
            "entity_cutout_no_cull_z_offset", "entity_smooth_cutout");
    /** The texture in a composite type's printed state: {@code texture[Optional[<namespace>:<path>](blur=..)]}. */
    private static final Pattern TEXTURE = Pattern.compile("Optional\\[([a-z0-9_.-]+:[a-z0-9_/.-]+)]");
    /** Each opaque entity type's translucent twin, once worked out (render thread only). */
    private static final Map<RenderType, RenderType> TWINS = new HashMap<>();
    private static boolean libraryFailed;

    /** {@code buffers} with everything drawn through them see-through at {@code alpha} (0..1). */
    public static MultiBufferSource faded(MultiBufferSource buffers, float alpha) {
        float a = Mth.clamp(alpha, 0, 1);
        if (DiegesisPresence.loaded() && !libraryFailed) {
            try {
                return LibraryTint.tinted(buffers, Math.round(a * 255) << 24 | 0xFFFFFF);
            } catch (RuntimeException | LinkageError e) {
                libraryFailed = true;
                ImmersiveBrewing.LOGGER.error("Immersive Brewing: Diegesis's see-through items failed; Brewing draws the hints itself", e);
            }
        }
        if (a >= 1) return buffers;
        return type -> new Faded(buffers.getBuffer(seeThrough(type)), a);
    }

    /**
     * The type that draws what {@code type} draws, see-through, with the same texture and vertex format: the solid and cutout
     * block sheets become the translucent item sheet (the chunk layers, the translucent layer); an opaque entity type becomes the
     * translucent item-entity type over the same texture. Anything else is kept: it is translucent already, or it is the glint
     * (additive light, drawn as it is) or a type whose texture can not be read.
     */
    static RenderType seeThrough(RenderType type) {
        if (type == Sheets.solidBlockSheet() || type == Sheets.cutoutBlockSheet()) return Sheets.translucentItemSheet();
        if (type == RenderType.solid() || type == RenderType.cutout() || type == RenderType.cutoutMipped()) return RenderType.translucent();
        if (type.format() != DefaultVertexFormat.NEW_ENTITY) return type;
        return TWINS.computeIfAbsent(type, SeeThroughItems::translucentTwin);
    }

    /** An opaque entity type's translucent twin over the same texture, or the type itself when it is not one. */
    private static RenderType translucentTwin(RenderType type) {
        // A composite type prints as "RenderType[<name>:CompositeState[[texture[Optional[<texture>](blur=..)], ...]]]".
        String printed = type.toString();
        int open = printed.indexOf('['), colon = open < 0 ? -1 : printed.indexOf(':', open + 1);
        if (colon < 0 || !OPAQUE_ENTITY.contains(printed.substring(open + 1, colon))) return type;
        Matcher texture = TEXTURE.matcher(printed);
        return texture.find() ? RenderType.itemEntityTranslucentCull(new ResourceLocation(texture.group(1))) : type;
    }

    /** Scales the alpha of everything written through it. */
    private record Faded(VertexConsumer inner, float alpha) implements VertexConsumer {
        @Override public VertexConsumer vertex(double x, double y, double z) { inner.vertex(x, y, z); return this; }
        @Override public VertexConsumer color(int r, int g, int b, int a) { inner.color(r, g, b, Math.round(a * alpha)); return this; }
        @Override public VertexConsumer uv(float u, float v) { inner.uv(u, v); return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { inner.overlayCoords(u, v); return this; }
        @Override public VertexConsumer uv2(int u, int v) { inner.uv2(u, v); return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { inner.normal(x, y, z); return this; }
        @Override public void endVertex() { inner.endVertex(); }
        @Override public void defaultColor(int r, int g, int b, int a) { inner.defaultColor(r, g, b, Math.round(a * alpha)); }
        @Override public void unsetDefaultColor() { inner.unsetDefaultColor(); }
    }

    private SeeThroughItems() {}
}
