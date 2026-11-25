package com.otectus.immersivebrewing.client.presentation;

import net.minecraftforge.fml.ModList;

/**
 * The optional client libraries: Ponder (with the Flywheel it needs) for the demonstrations, playerAnimator for the brewer's
 * body poses. This class names neither, so it loads with or without them; every path into {@code client/compat/ponder} and
 * {@code client/presentation/anim}'s library classes asks it first, so a missing library's classes are never loaded.
 *
 * <p>Without Ponder the Notebook's Watch buttons are disabled with a tooltip saying why, and the in-game practice stays the way
 * to try the controls. Without playerAnimator nobody's body is posed at the stations (the apparatus, tools and arms still show
 * what each player does). Nothing else changes: work, items, rigs and the Notebook do not depend on either.</p>
 */
public final class OptionalLibraries {
    private static final boolean PONDER = ModList.get() != null && ModList.get().isLoaded("ponder");
    private static final boolean PLAYER_ANIMATOR = ModList.get() != null && ModList.get().isLoaded("playeranimator");

    /** Whether Ponder runs: the demonstrations exist. */
    public static boolean ponder() {
        return PONDER;
    }

    /** Whether playerAnimator runs: the brewer's body poses exist. */
    public static boolean bodyPoses() {
        return PLAYER_ANIMATOR;
    }

    private OptionalLibraries() {}
}
