package com.otectus.immersivebrewing.client.compat.ponder;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * A driver's script for one stretch of a demonstration: changes at given scene ticks, and how many process steps each scene
 * tick advances (1 is real time; more is a shortened wait, which the captions say). Pure data: the same script gives the
 * same frames on every replay.
 */
final class Timeline<T> {
    private record Event<T>(int tick, Consumer<T> change) {}

    private record Speed(int from, int to, int steps) {}

    private final List<Event<T>> events = new ArrayList<>();
    private final List<Speed> speeds = new ArrayList<>();

    Timeline<T> at(int tick, Consumer<T> change) {
        events.add(new Event<>(tick, change));
        return this;
    }

    /** Scene ticks {@code from} (inclusive) to {@code to} (exclusive) advance {@code steps} process steps each. */
    Timeline<T> fast(int from, int to, int steps) {
        speeds.add(new Speed(from, to, steps));
        return this;
    }

    /** The per-tick function for {@link SceneKit#drive}: this tick's changes, then the steps. */
    BiConsumer<T, Integer> run(Consumer<T> step) {
        return (driver, tick) -> {
            for (Event<T> e : events) if (e.tick() == tick) e.change().accept(driver);
            int n = 1;
            for (Speed s : speeds) if (tick >= s.from() && tick < s.to()) n = s.steps();
            for (int i = 0; i < n; i++) step.accept(driver);
        };
    }
}
