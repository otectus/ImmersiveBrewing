package com.otectus.immersivebrewing.client.compat.ponder;

import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.instruction.TickingInstruction;

import java.util.function.Supplier;

/**
 * A stretch of demonstration time: for {@code ticks} scene ticks a fresh {@link Step} (made when the stretch starts, so a
 * replay or a seek, which Ponder runs from the scene's start, rebuilds exactly the same state) is applied once per tick. It
 * drives presentation fixtures in Ponder's own level only. Non-blocking: captions and idles run alongside it.
 */
final class FrameInstruction extends TickingInstruction {
    @FunctionalInterface
    interface Step {
        void tick(PonderScene scene, int tick);
    }

    private final Supplier<Step> factory;
    private Step step;
    private int done;

    FrameInstruction(int ticks, boolean blocking, Supplier<Step> factory) {
        super(blocking, ticks);
        this.factory = factory;
    }

    @Override
    public void reset(PonderScene scene) {
        super.reset(scene);
        step = null;
        done = 0;
    }

    @Override
    protected void firstTick(PonderScene scene) {
        step = factory.get();
        done = 0;
    }

    @Override
    public void tick(PonderScene scene) {
        super.tick(scene);
        if (step != null) step.tick(scene, done++);
    }
}
