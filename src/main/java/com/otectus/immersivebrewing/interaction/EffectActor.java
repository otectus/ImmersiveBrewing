package com.otectus.immersivebrewing.interaction;

import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Who caused the accepted effects emitted while one validated player action runs (protocol 7). The server sets it around
 * the station call of an intent or an ordinary block use; {@code StationBlockEntity.effect} stamps it on each
 * {@code StationEffectEvent}, so watchers can pose the right brewer's body for an accepted pour, press or seal. Effects of
 * the station's own tick (a paced pour continuing, a completion) carry no actor. Server thread only; never persisted; a
 * client never supplies it.
 */
public final class EffectActor {
    public static final UUID NONE = new UUID(0, 0);
    private static final ThreadLocal<UUID> CURRENT = new ThreadLocal<>();

    /** Runs {@code body} with {@code actor} as the cause of its effects, restoring the previous actor afterwards. */
    public static <T> T as(@Nullable UUID actor, Supplier<T> body) {
        UUID previous = CURRENT.get();
        CURRENT.set(actor);
        try {
            return body.get();
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }

    /** The current actor, or {@link #NONE}. */
    public static UUID current() {
        UUID actor = CURRENT.get();
        return actor == null ? NONE : actor;
    }

    private EffectActor() {}
}
