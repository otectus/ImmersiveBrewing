package com.otectus.immersivebrewing.advancement;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registers the milestone trigger and awards milestones from committed outcomes. */
public final class ModAdvancements {
    public static final DeferredRegister<CriterionTrigger<?>> TRIGGERS =
            DeferredRegister.create(Registries.TRIGGER_TYPE, ImmersiveBrewing.MOD_ID);

    public static final DeferredHolder<CriterionTrigger<?>, MilestoneTrigger> MILESTONE =
            TRIGGERS.register("milestone", MilestoneTrigger::new);

    public static void milestone(ServerPlayer player, Milestone milestone) {
        if (player instanceof FakePlayer) return;
        MILESTONE.get().trigger(player, milestone);
    }

    private ModAdvancements() {}
}
