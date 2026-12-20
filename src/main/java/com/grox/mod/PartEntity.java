package com.grox.mod;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;
import org.joml.Vector3f;

// Una parte del cuerpo de quien murió (cabeza, torso, brazos, piernas). Se come con clic derecho.
public class PartEntity extends Entity {
    private static final EntityDataAccessor<Integer> PART =
            SynchedEntityData.defineId(PartEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> TEX =
            SynchedEntityData.defineId(PartEntity.class, EntityDataSerializers.STRING);

    public boolean quest;      // parte de una misión (hay que comérsela)
    private int age;

    public PartEntity(EntityType<? extends PartEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(PART, 0);
        entityData.define(TEX, "t:meat");
    }

    public int part() { return entityData.get(PART); }

    public void setPart(int p) { entityData.set(PART, p); }

    public String tex() { return entityData.get(TEX); }

    public void setTex(String t) { entityData.set(TEX, t); }

    @Override
    public boolean isPickable() { return true; }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(getDeltaMovement().add(0, -0.04, 0));
        move(MoverType.SELF, getDeltaMovement());
        double f = onGround() ? 0.55 : 0.98;
        setDeltaMovement(getDeltaMovement().multiply(f, 0.98, f));
        if (!level().isClientSide && !quest && ++age > 20 * 60 * 5) discard();
    }

    // Clic derecho: te comes la parte
    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (part() >= 6) player.getFoodData().eat(3, 0.4F); else player.getFoodData().eat(6, 0.8F);
        player.heal(2F);
        if (player instanceof ServerPlayer sp && Froggy.converted(sp)) FroggyManager.chew(sp);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 1F,
                0.8F + random.nextFloat() * 0.4F);
        discard();
        return InteractionResult.CONSUME;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        setPart(tag.getInt("Part"));
        setTex(tag.getString("Tex"));
        quest = tag.getBoolean("Quest");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Part", part());
        tag.putString("Tex", tex());
        tag.putBoolean("Quest", quest);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    // textura con la que se dibuja cada parte: la skin de quien murió
    public static String texOf(LivingEntity e) {
        if (e instanceof ServerPlayer p) return Froggy.converted(p) ? "t:froggydude" : "p:" + p.getUUID();
        if (e instanceof PreyEntity pr) return pr.getSkin() >= 10 ? "t:girl_" + (pr.getSkin() - 10) : "t:prey_" + pr.getSkin();
        if (e instanceof DoomEntity d) return d.variant() == 0 ? "t:froggydoom" : d.variant() == 1 ? "t:froggydude" : "t:monkey";
        return "t:meat";
    }

    // Una sola parte (por ejemplo un brazo arrancado)
    public static void spawnOne(LivingEntity src, int part) {
        if (!(src.level() instanceof ServerLevel level)) return;
        PartEntity pe = GroxMod.PART.get().create(level);
        if (pe == null) return;
        pe.setPart(part);
        pe.setTex(texOf(src));
        pe.moveTo(src.getX(), src.getY() + 0.8, src.getZ(), level.random.nextFloat() * 360F, 0F);
        pe.setDeltaMovement((level.random.nextDouble() - 0.5) * 0.5, 0.35, (level.random.nextDouble() - 0.5) * 0.5);
        level.addFreshEntity(pe);
        level.sendParticles(new DustParticleOptions(new Vector3f(0.6F, 0.0F, 0.0F), 1.4F),
                src.getX(), src.getY() + 1.0, src.getZ(), 25, 0.2, 0.3, 0.2, 0.1);
    }

    // Explota en pedacitos: muchos trozos chicos con la skin de quien murió (part 6-11 = trozo)
    public static final int PIECES = 14;

    public static void dismember(LivingEntity dead, boolean quest) {
        if (!(dead.level() instanceof ServerLevel level)) return;
        String tex = texOf(dead);
        for (int i = 0; i < PIECES; i++) {
            PartEntity pe = GroxMod.PART.get().create(level);
            if (pe == null) continue;
            pe.setPart(6 + i % 6);
            pe.setTex(tex);
            pe.quest = quest;
            pe.moveTo(dead.getX(), dead.getY() + 0.6 + level.random.nextDouble() * 0.6, dead.getZ(),
                    level.random.nextFloat() * 360F, 0F);
            pe.setDeltaMovement((level.random.nextDouble() - 0.5) * 1.0, 0.3 + level.random.nextDouble() * 0.5,
                    (level.random.nextDouble() - 0.5) * 1.0);
            level.addFreshEntity(pe);
        }
        level.sendParticles(ParticleTypes.EXPLOSION, dead.getX(), dead.getY() + 0.9, dead.getZ(), 2, 0.2, 0.2, 0.2, 0);
        level.sendParticles(new DustParticleOptions(new Vector3f(0.7F, 0.0F, 0.0F), 2.0F),
                dead.getX(), dead.getY() + 0.9, dead.getZ(), 80, 0.4, 0.6, 0.4, 0.2);
        level.playSound(null, dead.getX(), dead.getY(), dead.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 0.7F, 1.4F);
        level.playSound(null, dead.getX(), dead.getY(), dead.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1F, 0.6F);
    }
}
