package com.otectus.immersivebrewing.client.particle;

import com.otectus.immersivebrewing.client.presentation.BrewingPalette;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * Custom process particles for workshop feedback (spec section 7.5): steam, bubble, droplet, dust, chip, ember, glint.
 * Supports smooth sprite-set progression, height/gravity tuning, optional full-bright rendering, and per-instance tinting.
 */
public final class BrewingParticle extends TextureSheetParticle {
    public enum Kind {
        STEAM(28, -0.008F, 0.09F, 0.14F, 0.82F, 0F, false, false),
        BUBBLE(14, -0.004F, 0.06F, 0.07F, 0.90F, 0.4F, false, false),
        DROPLET(14, 0.035F, 0.05F, 0.04F, 0.92F, 0F, false, true),
        DUST(20, 0.002F, 0.07F, 0.06F, 0.85F, 0F, false, false),
        CHIP(16, 0.045F, 0.05F, 0.045F, 0.95F, 0F, false, true),
        EMBER(18, -0.006F, 0.055F, 0.025F, 0.95F, 0F, true, false),
        GLINT(15, 0F, 0.085F, 0.085F, 0.92F, 0F, true, false);

        final int maxAge;
        final float accelY;
        final float startSize;
        final float endSize;
        final float startAlpha;
        final float popThreshold;
        final boolean fullBright;
        final boolean physics;

        Kind(int maxAge, float accelY, float startSize, float endSize, float startAlpha, float popThreshold,
             boolean fullBright, boolean physics) {
            this.maxAge = maxAge;
            this.accelY = accelY;
            this.startSize = startSize;
            this.endSize = endSize;
            this.startAlpha = startAlpha;
            this.popThreshold = popThreshold;
            this.fullBright = fullBright;
            this.physics = physics;
        }
    }

    private final SpriteSet sprites;
    private final Kind kind;

    private BrewingParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                            SpriteSet sprites, Kind kind) {
        super(level, x, y, z, vx, vy, vz);
        this.sprites = sprites;
        this.kind = kind;
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.lifetime = kind.maxAge;
        this.quadSize = kind.startSize;
        this.alpha = kind.startAlpha;
        this.hasPhysics = kind.physics;
        this.gravity = 0F;
        setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }
        float progress = (float) this.age / (float) Math.max(1, this.lifetime);
        this.yd -= kind.accelY;
        this.xd *= 0.96;
        this.zd *= 0.96;
        this.move(this.xd, this.yd, this.zd);
        if (this.hasPhysics && this.onGround) {
            this.xd *= 0.5;
            this.zd *= 0.5;
        }
        this.quadSize = Mth.lerp(progress, kind.startSize, kind.endSize);
        if (kind == Kind.STEAM || kind == Kind.DUST) {
            this.alpha = kind.startAlpha * (1F - progress * 0.85F);
        } else if (kind == Kind.EMBER || kind == Kind.GLINT) {
            this.alpha = kind.startAlpha * Mth.clamp(1F - Math.max(0F, progress - 0.5F) * 2F, 0F, 1F);
        }
        setSpriteFromAge(sprites);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    protected int getLightColor(float partialTick) {
        return kind.fullBright ? BrewingPalette.FULL_BRIGHT : super.getLightColor(partialTick);
    }

    public static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites, Kind kind) {
        return new Provider(sprites, kind);
    }

    private record Provider(SpriteSet sprites, Kind kind) implements ParticleProvider<SimpleParticleType> {
        @Nullable
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new BrewingParticle(level, x, y, z, vx, vy, vz, sprites, kind);
        }
    }
}
