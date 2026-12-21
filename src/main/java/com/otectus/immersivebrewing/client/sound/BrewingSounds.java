package com.otectus.immersivebrewing.client.sound;

import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

/**
 * Shared gain routing (§5.2) and screen-side apparatus sounds for local practice.
 *
 * <p>All production and practice sound paths compute layer volume through {@link #gain(Layer)}:
 * {@code LOOP = apparatusVolume * loopVolume}, {@code CONTACT = apparatusVolume},
 * {@code WARNING = cueVolume * warningVolume}, {@code COMPLETE = cueVolume}.
 */
public final class BrewingSounds {
    public enum Layer { LOOP, CONTACT, WARNING, COMPLETE }

    @Nullable
    private static Loop simmer;
    @Nullable
    private static Loop boil;
    @Nullable
    private static Loop swirl;
    private static int grindCooldown;
    private static int dripCooldown;

    /** Shared §5.2 gain helper used by StationSoundManager, BrewingSounds, and PracticeBench. */
    public static float gain(Layer layer) {
        return gain(layer,
                ClientConfig.get(ClientConfig.APPARATUS_VOLUME),
                ClientConfig.get(ClientConfig.LOOP_VOLUME),
                ClientConfig.get(ClientConfig.CUE_VOLUME),
                ClientConfig.get(ClientConfig.WARNING_VOLUME));
    }

    /** Pure overload for unit testing exact layer combinations. */
    public static float gain(Layer layer, double apparatusVolume, double loopVolume, double cueVolume, double warningVolume) {
        double app = Mth.clamp(apparatusVolume, 0.0, 1.0);
        double loop = Mth.clamp(loopVolume, 0.0, 1.0);
        double cue = Mth.clamp(cueVolume, 0.0, 1.0);
        double warn = Mth.clamp(warningVolume, 0.0, 1.0);
        return (float) switch (layer) {
            case LOOP -> app * loop;
            case CONTACT -> app;
            case WARNING -> cue * warn;
            case COMPLETE -> cue;
        };
    }

    /** Kettle loops for the current predicted state. */
    public static void kettle(double heat, double circulation, double foam, boolean countingIn) {
        if (!localPractice()) return;
        float loopGain = gain(Layer.LOOP);
        float contactGain = gain(Layer.CONTACT);
        simmer = ensure(simmer, ModSounds.KETTLE_SIMMER.get());
        boil = ensure(boil, ModSounds.KETTLE_BOIL.get());
        swirl = ensure(swirl, ModSounds.PADDLE_SWIRL.get());
        simmer.target((float) (loopGain * Math.max(0, Math.min(1, (heat - 0.3) * 3)) * 0.6), 1.0F);
        boil.target((float) (loopGain * Math.max(0, Math.min(1, (heat - 0.66) * 4)) * 0.7), 1.0F);
        double v = Math.abs(circulation);
        swirl.target((float) (loopGain * Math.min(1, v * 1.4) * 0.5), (float) (0.8 + v * 0.6));
        if (foam > 0.60 && grindCooldown-- <= 0) {
            play(ModSounds.FOAM_HISS.get(), contactGain * 0.4F, 1.0F);
            grindCooldown = 30;
        }
    }

    /** Fades the kettle loops out while the game is paused; the next state brings them back. */
    public static void quiet() {
        if (simmer != null) simmer.target(0F, 1.0F);
        if (boil != null) boil.target(0F, 1.0F);
        if (swirl != null) swirl.target(0F, 1.0F);
    }

    /** Mortar: a crunch, grind or mash per stroke of real work, scaled by how much was processed. */
    public static void mortar(double work, int texture, boolean lifted) {
        if (!localPractice()) return;
        float a = gain(Layer.CONTACT);
        if (lifted) {
            play(ModSounds.PESTLE_LIFT.get(), a * 0.6F, 1.0F);
            return;
        }
        if (work <= 0.0005 || grindCooldown-- > 0) return;
        grindCooldown = 4;
        SoundEvent event = texture <= 1 ? ModSounds.MORTAR_CRUSH.get() : texture == 2 ? ModSounds.MORTAR_GRIND.get() : ModSounds.MORTAR_MASH.get();
        play(event, (float) Math.min(1.0, work * 60) * a * 0.7F, 0.9F + texture * 0.08F);
    }

    /** Alembic: drips follow the condensation rate. */
    public static void alembic(double condensed) {
        if (!localPractice()) return;
        if (condensed <= 0 || dripCooldown-- > 0) return;
        dripCooldown = (int) Math.max(3, 20 - condensed * 4000);
        play(ModSounds.CONDENSATE_DROP.get(), gain(Layer.CONTACT) * 0.5F, 0.9F + (float) Math.random() * 0.2F);
    }

    public static void valve() {
        if (!localPractice()) return;
        play(ModSounds.VALVE_TURN.get(), gain(Layer.CONTACT) * 0.6F, 1.0F);
    }

    public static void receiver() {
        if (!localPractice()) return;
        play(ModSounds.RECEIVER_SWITCH.get(), gain(Layer.CONTACT) * 0.7F, 1.0F);
    }

    public static void cue(boolean warning) {
        float vol = gain(warning ? Layer.WARNING : Layer.COMPLETE);
        play(warning ? ModSounds.CUE_WARNING.get() : ModSounds.CUE_READY.get(), vol * 0.8F, 1.0F);
    }

    public static void complete() {
        play(ModSounds.BREW_COMPLETE.get(), gain(Layer.COMPLETE) * 0.8F, 1.0F);
    }

    private static void play(SoundEvent event, float volume, float pitch) {
        if (volume <= 0.001F) return;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event, pitch, volume));
    }

    public static void stop() {
        if (simmer != null) simmer.finish();
        if (boil != null) boil.finish();
        if (swirl != null) swirl.finish();
        simmer = boil = swirl = null;
    }

    private static Loop ensure(@Nullable Loop loop, SoundEvent event) {
        if (loop != null && !loop.isStopped()) return loop;
        Loop fresh = new Loop(event);
        Minecraft.getInstance().getSoundManager().play(fresh);
        return fresh;
    }

    /** A UI-relative loop easing toward a target volume and pitch. */
    private static final class Loop extends AbstractTickableSoundInstance {
        private float targetVolume;
        private float targetPitch = 1.0F;

        Loop(SoundEvent event) {
            super(event, SoundSource.BLOCKS, RandomSource.create());
            this.looping = true;
            this.delay = 0;
            this.volume = 0.0001F;
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
        }

        void target(float volume, float pitch) {
            this.targetVolume = volume;
            this.targetPitch = pitch;
        }

        void finish() {
            stop();
        }

        @Override
        public void tick() {
            volume += (targetVolume - volume) * 0.2F;
            pitch += (targetPitch - pitch) * 0.2F;
            if (volume < 0.0001F) volume = 0.0001F;
        }
    }

    private static boolean localPractice() {
        var session = com.otectus.immersivebrewing.client.ClientSession.active();
        return session != null && session.practice;
    }

    private BrewingSounds() {}
}
