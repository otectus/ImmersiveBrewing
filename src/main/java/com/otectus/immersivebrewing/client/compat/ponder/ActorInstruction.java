package com.otectus.immersivebrewing.client.compat.ponder;

import net.createmod.ponder.foundation.instruction.FadeIntoSceneInstruction;
import net.minecraft.core.Direction;

/** Brings a demonstrating brewer into a scene (faded in, as Ponder brings in its own figures). */
final class ActorInstruction extends FadeIntoSceneInstruction<BrewerActor> {
    ActorInstruction(int ticks, Direction from, BrewerActor actor) {
        super(ticks, from, actor);
    }

    @Override
    protected Class<BrewerActor> getElementClass() {
        return BrewerActor.class;
    }
}
