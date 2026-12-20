package com.grox.mod;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

// FroggyDoom (variante 0), el Froggydude de la IA (1) y el mono (2): mismas capacidades que el jugador
public class DoomEntity extends PathfinderMob {
    private static final EntityDataAccessor<Integer> VARIANT =
            SynchedEntityData.defineId(DoomEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> VICTIM =
            SynchedEntityData.defineId(DoomEntity.class, EntityDataSerializers.INT);

    private static final EntityDataAccessor<Integer> TONGUE =
            SynchedEntityData.defineId(DoomEntity.class, EntityDataSerializers.INT);

    public int grabCooldown;
    private int tongueTime;
    private LivingEntity hooked;
    private int stare, stareCooldown = 100, leapCooldown;

    public DoomEntity(EntityType<? extends DoomEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setCustomNameVisible(true);
        getNavigation().setCanFloat(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 300)
                .add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.FOLLOW_RANGE, 64);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(VARIANT, 0);
        entityData.define(VICTIM, -1);
        entityData.define(TONGUE, -1);
    }

    public int variant() { return entityData.get(VARIANT); }

    public void setVariant(int v) { entityData.set(VARIANT, v); }

    // id de a quién está estrellando (-1 = nadie); lo ven todos los clientes
    public int victimId() { return entityData.get(VICTIM); }

    public void setVictim(int id) { entityData.set(VICTIM, id); }

    // id de a quién le lanzó la lengua (-1 = nadie); solo FroggyDoom la usa
    public int tongueId() { return entityData.get(TONGUE); }

    private void tickTongue() {
        if (variant() != 0) return;
        if (hooked == null) {
            LivingEntity t = getTarget();
            if (t != null && grabCooldown <= 0 && !FroggyManager.SLAMS.containsKey(getUUID())
                    && distanceToSqr(t) > 25 && distanceToSqr(t) < 14 * 14 && hasLineOfSight(t) && random.nextInt(50) == 0) {
                hooked = t;
                tongueTime = 0;
                entityData.set(TONGUE, t.getId());
                getNavigation().stop();
            }
            return;
        }
        tongueTime++;
        if (!hooked.isAlive() || tongueTime > 50 || FroggyManager.SLAMS.containsKey(getUUID())) {
            hooked = null;
            entityData.set(TONGUE, -1);
            return;
        }
        getLookControl().setLookAt(hooked, 60F, 60F);
        Vec3 to = position().add(Vec3.directionFromRotation(0, getYRot()).scale(0.9)).subtract(hooked.position());
        if (tongueTime > 8) {                                   // primero la lanza, luego jala
            if (to.length() < 1.4) {
                LivingEntity t = hooked;
                hooked = null;
                entityData.set(TONGUE, -1);
                FroggyManager.startSlam(this, t);
                return;
            }
            Vec3 v = to.normalize().scale(0.9);
            hooked.setDeltaMovement(v.x, Math.max(v.y, 0.1), v.z);
            hooked.hurtMarked = true;
            hooked.fallDistance = 0;
        }
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new StalkGoal());
        goalSelector.addGoal(2, new SlamGoal());
        goalSelector.addGoal(2, new LookAtPlayerGoal(this, Player.class, 24F));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, false, false,
                e -> (e instanceof Player p && !p.isCreative() && !p.isSpectator()) || e instanceof PreyEntity));
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!level().isClientSide) {
            if (grabCooldown > 0) grabCooldown--;
            FroggyManager.smashDoors(this);
            tickTongue();
            if (stareCooldown > 0) stareCooldown--;
            if (leapCooldown > 0) leapCooldown--;
            // salta hacia su presa cuando está cerca
            LivingEntity t = getTarget();
            if (t != null && leapCooldown <= 0 && onGround() && stare <= 0 && !FroggyManager.SLAMS.containsKey(getUUID())
                    && distanceToSqr(t) > 16 && distanceToSqr(t) < 100 && hasLineOfSight(t)) {
                Vec3 dir = new Vec3(t.getX() - getX(), 0, t.getZ() - getZ()).normalize();
                setDeltaMovement(dir.x * 0.9, 0.5, dir.z * 0.9);
                leapCooldown = 60;
            }
        }
    }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Variant", variant());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setVariant(tag.getInt("Variant"));
    }

    // Corre hacia su objetivo y, al alcanzarlo, lo derriba y lo estrella como Froggydude
    private class SlamGoal extends MeleeAttackGoal {
        SlamGoal() { super(DoomEntity.this, 1.2, true); }

        @Override
        protected void checkAndPerformAttack(LivingEntity target, double distSqr) {
            if (distSqr <= getAttackReachSqr(target) && grabCooldown <= 0
                    && !FroggyManager.SLAMS.containsKey(getUUID())) {
                FroggyManager.startSlam(DoomEntity.this, target);
            }
        }
    }

    // Se queda parado a lo lejos, mirándote, y luego te ataca
    private class StalkGoal extends Goal {
        StalkGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override
        public boolean canUse() {
            LivingEntity t = getTarget();
            return t != null && stareCooldown <= 0 && distanceToSqr(t) > 24 * 24 && !FroggyManager.SLAMS.containsKey(getUUID());
        }

        @Override
        public void start() {
            stare = 80 + random.nextInt(60);
            getNavigation().stop();
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity t = getTarget();
            return stare > 0 && t != null && t.isAlive() && distanceToSqr(t) > 12 * 12;
        }

        @Override
        public void tick() {
            stare--;
            getNavigation().stop();
            LivingEntity t = getTarget();
            if (t != null) getLookControl().setLookAt(t, 30F, 30F);
        }

        @Override
        public void stop() {
            stare = 0;
            stareCooldown = 600;
        }
    }
}
