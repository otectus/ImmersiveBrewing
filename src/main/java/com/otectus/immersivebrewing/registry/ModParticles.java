package com.otectus.immersivebrewing.registry;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Authoritative particle type registrations for 1.5.0 workshop process cues (spec section 7.5). */
public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, ImmersiveBrewing.MOD_ID);

    public static final RegistryObject<SimpleParticleType> STEAM = PARTICLES.register("steam", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> BUBBLE = PARTICLES.register("bubble", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> DROPLET = PARTICLES.register("droplet", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> DUST = PARTICLES.register("dust", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> CHIP = PARTICLES.register("chip", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> EMBER = PARTICLES.register("ember", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> GLINT = PARTICLES.register("glint", () -> new SimpleParticleType(false));

    private ModParticles() {}
}
