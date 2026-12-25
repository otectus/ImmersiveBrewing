package com.otectus.immersivebrewing.registry;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The original sound palette (spec 24.4), synthesised by {@code art/brewing_audio.py}. Every sound has a subtitle; every
 * cue sound is redundant with a visual and written cue.
 */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ImmersiveBrewing.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> MORTAR_CRUSH = register("mortar.crush");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORTAR_GRIND = register("mortar.grind");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORTAR_MASH = register("mortar.mash");
    public static final DeferredHolder<SoundEvent, SoundEvent> PESTLE_LIFT = register("mortar.lift");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORTAR_SCRAPE = register("mortar.scrape");
    public static final DeferredHolder<SoundEvent, SoundEvent> KETTLE_SIMMER = register("kettle.simmer");
    public static final DeferredHolder<SoundEvent, SoundEvent> KETTLE_BOIL = register("kettle.boil");
    public static final DeferredHolder<SoundEvent, SoundEvent> KETTLE_POUR = register("kettle.pour");
    public static final DeferredHolder<SoundEvent, SoundEvent> KETTLE_SETTLE = register("kettle.settle");
    public static final DeferredHolder<SoundEvent, SoundEvent> BOTTLE_FILL = register("bottle.fill");
    public static final DeferredHolder<SoundEvent, SoundEvent> FOAM_HISS = register("kettle.foam");
    public static final DeferredHolder<SoundEvent, SoundEvent> PADDLE_SWIRL = register("kettle.swirl");
    public static final DeferredHolder<SoundEvent, SoundEvent> INGREDIENT_ADD = register("kettle.add");
    public static final DeferredHolder<SoundEvent, SoundEvent> CONDENSATE_DROP = register("alembic.drop");
    public static final DeferredHolder<SoundEvent, SoundEvent> VALVE_TURN = register("alembic.valve");
    public static final DeferredHolder<SoundEvent, SoundEvent> RECEIVER_SWITCH = register("alembic.receiver");
    public static final DeferredHolder<SoundEvent, SoundEvent> BOTTLE_CLINK = register("bottle.clink");
    public static final DeferredHolder<SoundEvent, SoundEvent> BREW_COMPLETE = register("brew.complete");
    public static final DeferredHolder<SoundEvent, SoundEvent> CUE_READY = register("cue.ready");
    public static final DeferredHolder<SoundEvent, SoundEvent> CUE_WARNING = register("cue.warning");

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ImmersiveBrewing.id(name)));
    }

    private ModSounds() {}
}
