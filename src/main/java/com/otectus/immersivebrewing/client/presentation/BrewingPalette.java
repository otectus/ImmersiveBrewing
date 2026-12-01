package com.otectus.immersivebrewing.client.presentation;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;

/**
 * Binding colour ramps and shared tint constants for the 1.5.0 visual overhaul (spec section 5.1).
 * Renderers sample station textures or read these named constants rather than embedding colour literals.
 */
public final class BrewingPalette {
    // Copper (vessels, pipes, still head, spout)
    public static final int COPPER_0 = 0xFF5A2A22;
    public static final int COPPER_1 = 0xFF8A4530;
    public static final int COPPER_2 = 0xFFB8683F;
    public static final int COPPER_3 = 0xFFD98F5A;
    public static final int COPPER_4 = 0xFFF2BE8A;

    // Patina (seams and recesses of copper only)
    public static final int PATINA_0 = 0xFF2F6B5E;
    public static final int PATINA_1 = 0xFF4E9A82;
    public static final int PATINA_2 = 0xFF86C7A6;

    // Wrought iron (fireboxes, stands, cradles, clamps, hooks, hinges)
    public static final int IRON_0 = 0xFF1E1F26;
    public static final int IRON_1 = 0xFF30323B;
    public static final int IRON_2 = 0xFF474A55;
    public static final int IRON_3 = 0xFF666A75;
    public static final int IRON_4 = 0xFF8E929B;

    // Slate (shared base slab under every station)
    public static final int SLATE_0 = 0xFF33313A;
    public static final int SLATE_1 = 0xFF4A4852;
    public static final int SLATE_2 = 0xFF65636B;
    public static final int SLATE_3 = 0xFF84828A;
    public static final int SLATE_4 = 0xFFA7A5A8;

    // Granite (mortar bowl)
    public static final int GRANITE_0 = 0xFF5E5A57;
    public static final int GRANITE_1 = 0xFF7D7872;
    public static final int GRANITE_2 = 0xFF9C968D;
    public static final int GRANITE_3 = 0xFFBDB6AA;
    public static final int GRANITE_4 = 0xFFDAD4C6;

    // Walnut (rack, rails, trays, shelves, handles, stand)
    public static final int WALNUT_0 = 0xFF2E1C16;
    public static final int WALNUT_1 = 0xFF4A2E20;
    public static final int WALNUT_2 = 0xFF6B4630;
    public static final int WALNUT_3 = 0xFF8C6242;
    public static final int WALNUT_4 = 0xFFAD8459;

    // Brass (operable parts only: dials, valve wheels, taps, latches, diverter, pointer)
    public static final int BRASS_0 = 0xFF6A4A1C;
    public static final int BRASS_1 = 0xFF9A7226;
    public static final int BRASS_2 = 0xFFC99A35;
    public static final int BRASS_3 = 0xFFE8C55A;
    public static final int BRASS_4 = 0xFFFBE9A0;

    // Ceramic (dose cups, pestle head, dial faces)
    public static final int CERAMIC_0 = 0xFF8C8474;
    public static final int CERAMIC_1 = 0xFFB8B09E;
    public static final int CERAMIC_2 = 0xFFDCD5C3;
    public static final int CERAMIC_3 = 0xFFF1ECDD;
    public static final int CERAMIC_4 = 0xFFFFFDF2;

    // Paper and linen (recipe page, tags, bowl cover, twine)
    public static final int PAPER_0 = 0xFFA8946A;
    public static final int PAPER_1 = 0xFFCDBB90;
    public static final int PAPER_2 = 0xFFE8DBB8;
    public static final int PAPER_3 = 0xFFF6EFD8;

    // Ember (coals, flame, hot glow)
    public static final int EMBER_0 = 0xFF7A1E12;
    public static final int EMBER_1 = 0xFFC8401A;
    public static final int EMBER_2 = 0xFFF07A1E;
    public static final int EMBER_3 = 0xFFFFB534;
    public static final int EMBER_4 = 0xFFFFE98A;

    // Glass & highlights
    public static final int GLASS_BODY_RGB = 0xFFCFE6E6;
    public static final int GLASS_BODY = 0x4DCFE6E6;
    public static final int GLASS_EDGE = 0xFF7FA6A8;
    public static final int GLASS_GLINT = 0xFFFFFFFF;

    // Linework & neutral
    public static final int LINE = 0xFF17131A;
    public static final int WHITE = 0xFFFFFFFF;

    /** Standard full-bright packed light coordinate for emissive and ghost geometry. */
    public static final int FULL_BRIGHT = LightTexture.FULL_BRIGHT;

    /** Returns {@code argbOrRgb} with its alpha byte replaced by {@code alpha} (0..255). */
    public static int withAlpha(int argbOrRgb, int alpha) {
        int clamped = Mth.clamp(alpha, 0, 255);
        return (clamped << 24) | (argbOrRgb & 0x00FFFFFF);
    }

    /** Returns {@code argbOrRgb} with its alpha replaced by normalised {@code alpha} (0..1). */
    public static int withAlpha(int argbOrRgb, float alpha) {
        return withAlpha(argbOrRgb, Math.round(Mth.clamp(alpha, 0F, 1F) * 255F));
    }

    /** Linearly interpolates RGB channels between {@code rgbA} and {@code rgbB}, preserving full opacity. */
    public static int mix(int rgbA, int rgbB, float t) {
        float clamped = Mth.clamp(t, 0F, 1F);
        int r = Math.round(((rgbA >> 16) & 0xFF) * (1F - clamped) + ((rgbB >> 16) & 0xFF) * clamped);
        int g = Math.round(((rgbA >> 8) & 0xFF) * (1F - clamped) + ((rgbB >> 8) & 0xFF) * clamped);
        int b = Math.round((rgbA & 0xFF) * (1F - clamped) + (rgbB & 0xFF) * clamped);
        return (0xFF << 24) | (r << 16) | (g << 8) | b;
    }

    /** Scales RGB channels toward black by {@code factor}, preserving the original alpha byte. */
    public static int darken(int argb, float factor) {
        float f = Mth.clamp(factor, 0F, 1F);
        int a = (argb >>> 24) & 0xFF;
        int r = Math.round(((argb >> 16) & 0xFF) * f);
        int g = Math.round(((argb >> 8) & 0xFF) * f);
        int b = Math.round((argb & 0xFF) * f);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private BrewingPalette() {}
}
