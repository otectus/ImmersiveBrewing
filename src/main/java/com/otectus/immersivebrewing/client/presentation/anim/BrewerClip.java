package com.otectus.immersivebrewing.client.presentation.anim;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;

/**
 * The brewer's body clips ({@code assets/immersive_brewing/player_animation/<id>.json} and their {@code _reduced} twins,
 * generated from {@code art/brewing_poses.py}; {@code PoseResourcesTest} holds this enum and the files together). A looping
 * clip is a held working pose; the others are one-shot responses to an accepted action. Library-free: the pose rules and the
 * tests use it without playerAnimator.
 */
public enum BrewerClip {
    MORTAR_READY(24, true),
    MORTAR_GRIND(20, true),
    MORTAR_PRESS(10, false),
    MORTAR_SCRAPE(16, true),
    MORTAR_COLLECT(16, false),
    KETTLE_READY(24, true),
    KETTLE_STIR(24, true),
    KETTLE_STIR_DEEP(28, true),
    BURNER_TURN(14, false),
    CARRY_HOLD(20, true),
    POUR_BOTTLE(18, false),
    DOSE_TIP(14, false),
    FILL_TAKE(16, false),
    PADDLE_TAKE(12, false),
    ALEMBIC_READY(24, true),
    ALEMBIC_CLAMP(16, false),
    ALEMBIC_FITTING(14, false),
    ALEMBIC_VALVE(18, false),
    ALEMBIC_DIVERTER(14, false),
    ALEMBIC_BURNER(14, false),
    ALEMBIC_CHARGE(18, false),
    RACK_PLACE(12, false),
    RACK_COLLECT(12, false),
    RACK_GROUP(20, false),
    RACK_PACK(18, false),
    SEAL_CLOSE(16, false),
    UNSEAL_OPEN(16, false),
    STATION_PLACE(12, false);

    public final int length;
    public final boolean loop;

    BrewerClip(int length, boolean loop) {
        this.length = length;
        this.loop = loop;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public ResourceLocation id(boolean reduced) {
        return ImmersiveBrewing.id(reduced ? id() + "_reduced" : id());
    }
}
