package com.grox.mod;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.EnumSet;
import java.util.UUID;

// Jugador controlado por IA (o Grox, o una novia): huye de Froggydude.
// Skins: 0 = Grox, 1-9 = jugadores, 10-19 = novias.
public class PreyEntity extends PathfinderMob {
    private static final EntityDataAccessor<Integer> SKIN =
            SynchedEntityData.defineId(PreyEntity.class, EntityDataSerializers.INT);

    public int alertCooldown;
    public UUID owner;            // a quién sigue (su novio, o el jugador si es su novia)
    public String loverName = ""; // nombre de su pareja
    public String baseName = "";  // nombre sin la etiqueta de novia

    public PreyEntity(EntityType<? extends PreyEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setCustomNameVisible(true);
        getNavigation().setCanFloat(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20)
                .add(Attributes.MOVEMENT_SPEED, 0.30)
                .add(Attributes.FOLLOW_RANGE, 40);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(SKIN, 1);
    }

    public int getSkin() { return entityData.get(SKIN); }

    public void setSkin(int skin) { entityData.set(SKIN, skin); }

    public boolean isGirl() { return getSkin() >= 10; }

    public LivingEntity ownerEntity() {
        if (owner == null || !(level() instanceof ServerLevel sl)) return null;
        Entity e = sl.getEntity(owner);
        return e instanceof LivingEntity le && le.isAlive() ? le : null;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.4));
        goalSelector.addGoal(2, new AvoidEntityGoal<>(this, Player.class, 28F, 1.0, 1.2,
                e -> e instanceof Player p && Froggy.converted(p) && !p.getUUID().equals(owner)));
        goalSelector.addGoal(2, new AvoidEntityGoal<>(this, DoomEntity.class, 24F, 1.0, 1.2));
        goalSelector.addGoal(3, new FollowGoal());
        goalSelector.addGoal(4, new RandomStrollGoal(this, 0.8));
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 12F));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Skin", getSkin());
        tag.putString("Lover", loverName);
        if (owner != null) tag.putUUID("Owner", owner);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setSkin(tag.getInt("Skin"));
        loverName = tag.getString("Lover");
        if (tag.hasUUID("Owner")) owner = tag.getUUID("Owner");
    }

    // Se queda cerca de su pareja
    private class FollowGoal extends Goal {
        FollowGoal() { setFlags(EnumSet.of(Flag.MOVE)); }

        @Override
        public boolean canUse() {
            LivingEntity o = ownerEntity();
            return o != null && distanceToSqr(o) > 25;
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity o = ownerEntity();
            return o != null && distanceToSqr(o) > 9;
        }

        @Override
        public void tick() {
            LivingEntity o = ownerEntity();
            if (o == null) return;
            if (distanceToSqr(o) > 28 * 28) {
                moveTo(o.getX() + 1.5, o.getY(), o.getZ() + 1.5, getYRot(), 0F);
                getNavigation().stop();
            } else if (tickCount % 10 == 0) {
                getNavigation().moveTo(o, 1.15);
            }
        }
    }
}
