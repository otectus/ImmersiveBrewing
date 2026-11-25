package com.otectus.immersivebrewing.client.presentation;

import com.otectus.immersivebrewing.client.workshop.ClientWorkshop;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Which world the station being drawn belongs to (render thread): the world being played, or a demonstration's own level
 * (Ponder). The renderers enter the scope of their block entity's level; presentation caches that are keyed by position (the
 * Kettle's liquid surface, tool motion) then keep a demonstration's state apart from a real station that happens to stand at
 * the same coordinates, time a demonstration by its scene clock (pause stops it, seeking back resets it), and never treat the
 * local player's working view, carried objects, transfers or practice as part of a demonstration.
 */
public final class PresentationScope {
    @Nullable
    private static Level current;

    /** Enters the scope of {@code level}; returns the previous one for {@link #exit}. */
    @Nullable
    public static Level enter(@Nullable Level level) {
        Level previous = current;
        current = level;
        return previous;
    }

    public static void exit(@Nullable Level previous) {
        current = previous;
    }

    /** Whether the station being drawn is in a demonstration's level. */
    public static boolean preview() {
        return current != null && PresentationClock.isPreview(current);
    }

    /** The demonstration level being drawn, or null for the world. */
    @Nullable
    public static Level previewLevel() {
        return preview() ? current : null;
    }

    /** The local working view's station, never a demonstration's (nothing local belongs to a demonstration). */
    @Nullable
    public static BlockPos localFocus() {
        return preview() ? null : ClientWorkshop.focus();
    }

    /**
     * The time base for frame-to-frame smoothing, in nanoseconds: real time in the world, the scene clock in a demonstration
     * (so a paused demonstration is still, and a seek moves time backwards, which the caller treats as a reset).
     */
    public static long nanos() {
        Level level = previewLevel();
        return level == null ? Util.getNanos() : (long) (PresentationClock.now(level) * 50_000_000L);
    }

    private PresentationScope() {}
}
