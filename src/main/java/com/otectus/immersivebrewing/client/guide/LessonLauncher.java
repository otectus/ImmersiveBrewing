package com.otectus.immersivebrewing.client.guide;

import java.util.function.Consumer;

/**
 * Opens a demonstration. Library-free: the Ponder integration installs the real launcher at client setup when Ponder runs;
 * otherwise lessons are unavailable and Watch buttons say why. A demonstration plays in Ponder's own level: it never opens a
 * station, claims a part, sends an intent, moves an item, records history or awards anything.
 */
public final class LessonLauncher {
    private static volatile Consumer<Lessons> launcher;

    public static void install(Consumer<Lessons> value) {
        launcher = value;
    }

    public static boolean available() {
        return launcher != null;
    }

    /** Opens {@code lesson}; false when demonstrations are unavailable. */
    public static boolean open(Lessons lesson) {
        Consumer<Lessons> current = launcher;
        if (current == null) return false;
        current.accept(lesson);
        return true;
    }

    private LessonLauncher() {}
}
