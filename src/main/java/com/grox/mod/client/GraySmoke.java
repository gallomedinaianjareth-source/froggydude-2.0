package com.grox.mod.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

// Humo gris propio de Froggydude (no es el humo de Minecraft)
public class GraySmoke extends TextureSheetParticle {
    private final float startSize;

    GraySmoke(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites) {
        super(level, x, y, z, dx, dy, dz);
        this.xd = dx + (random.nextDouble() - 0.5) * 0.02;
        this.yd = dy + 0.01;
        this.zd = dz + (random.nextDouble() - 0.5) * 0.02;
        this.lifetime = 16 + random.nextInt(10);
        this.startSize = 0.18F + random.nextFloat() * 0.14F;
        this.quadSize = startSize;
        this.gravity = 0F;
        float v = 0.55F + random.nextFloat() * 0.15F;
        this.rCol = this.gCol = this.bCol = v;
        pickSprite(sprites);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public void tick() {
        super.tick();
        float f = (float) age / lifetime;
        this.alpha = 0.8F * (1F - f);
        this.quadSize = startSize * (1F + f * 1.8F);
        this.xd *= 0.92;
        this.zd *= 0.92;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) { this.sprites = sprites; }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double dx, double dy, double dz) {
            return new GraySmoke(level, x, y, z, dx, dy, dz, sprites);
        }
    }
}
