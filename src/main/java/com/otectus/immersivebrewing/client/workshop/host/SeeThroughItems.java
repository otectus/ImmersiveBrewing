package com.otectus.immersivebrewing.client.workshop.host;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.pockyl.diegesis.api.client.DiegesisClient;
import net.minecraft.client.renderer.MultiBufferSource;
import org.jetbrains.annotations.Nullable;

/**
 * Buffers that draw any item see-through, for the hints that show a missing supply where it goes. Diegesis's public helper knows
 * what an item can ask for: an icon, a block's cutout or solid sheet, an entity model with a texture of its own (a skull, a
 * shield; since 1.0.0-beta.14) and the enchantment glint in its own buffer, none of which one fixed see-through type can stand
 * in for. Drawing only: it has nothing to do with a station session, and both hosts and the demonstrations use it.
 */
public final class SeeThroughItems {
    private static boolean failed;

    /** {@code buffers} with everything drawn through them at {@code alpha} (0..1), or null when the library could not provide them. */
    @Nullable
    public static MultiBufferSource faded(MultiBufferSource buffers, float alpha) {
        if (failed) return null;
        try {
            return DiegesisClient.tinted(buffers, Math.round(Math.max(0, Math.min(1, alpha)) * 255) << 24 | 0xFFFFFF);
        } catch (RuntimeException | LinkageError e) {
            failed = true;
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: see-through items are not available; missing supplies are named in words only", e);
            return null;
        }
    }

    private SeeThroughItems() {}
}
