package com.grox.mod;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class FroggyManager {
    // quien estrella -> la pareja. Vale para jugadores, FroggyDoom, el Froggydude de la IA y el mono
    public static final Map<UUID, Slam> SLAMS = new ConcurrentHashMap<>();
    private static final UUID SPEED_ID = UUID.fromString("5b0e7f0a-6c2f-4b1d-9d1b-6f0f6f0a7e11");

    public static final String NAME = "FroggyDudeMC";
    private static final float SPEED_BONUS = 0.5F;   // +50 % de velocidad
    private static final int FREE_HITS = 5;          // golpes para soltarte de un estrellón
    private static final int AI_RELEASE = 200;       // la IA te suelta sola tras ~10 segundos

    // En la pelea contra FroggyDoom los estrellones pegan mucho más
    public static boolean fightMode;

    private static final Set<UUID> MOUTH = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Tongue> TONGUES = new HashMap<>();
    private static final Map<UUID, Integer> HITS = new HashMap<>();     // heridas acumuladas
    private static final Map<UUID, Integer> CHEW = new HashMap<>();     // masticando (boca abierta)
    private static final Map<UUID, Integer> BLOOD = new HashMap<>();    // nivel de sangre 0-3

    public static class Slam {
        private final LivingEntity slammer;
        private final LivingEntity victim;
        int t, hits, swing;
        long lastClick = -100;
        boolean wasNoAi;
        Slam(LivingEntity slammer, LivingEntity victim) { this.slammer = slammer; this.victim = victim; }
        public LivingEntity victim() { return victim; }
    }

    private static class Tongue {
        final ServerPlayer owner;
        LivingEntity target;   // null = lengua al aire
        boolean pulling;
        int time;
        Tongue(ServerPlayer owner, LivingEntity target) { this.owner = owner; this.target = target; }
    }

    // /convertirse en froggydude
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("convertirse")
                .then(Commands.literal("en")
                        .then(Commands.literal("froggydude")
                                .executes(c -> toggle(c.getSource().getPlayerOrException())))));
    }

    private static int toggle(ServerPlayer p) {
        boolean now = !p.getPersistentData().getBoolean("Froggy");
        setConverted(p, now);
        p.sendSystemMessage(Component.literal(now ? "§2Ahora eres " + NAME + "." : "§7Ya no eres " + NAME + "."));
        return 1;
    }

    public static void setConverted(ServerPlayer p, boolean on) {
        p.getPersistentData().putBoolean("Froggy", on);
        if (!on) {
            endSlam(p);
            TONGUES.remove(p.getUUID());
            MOUTH.remove(p.getUUID());
            clearBlood(p);
        }
        refresh(p);
    }

    private static void refresh(ServerPlayer p) {
        AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(SPEED_ID);
            if (Froggy.converted(p)) {
                speed.addTransientModifier(new AttributeModifier(SPEED_ID, "froggy_speed", SPEED_BONUS,
                        AttributeModifier.Operation.MULTIPLY_BASE));
            }
        }
        p.refreshDimensions();
        p.refreshDisplayName();
        p.refreshTabListName();
        Network.sendFroggy(p);
    }

    public static void title(ServerPlayer p, String title, String subtitle) {
        p.connection.send(new ClientboundSetTitlesAnimationPacket(5, 50, 15));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(subtitle)));
        p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(title)));
    }

    // ---------- Sangre ----------

    public static void clearBlood(LivingEntity e) {
        HITS.remove(e.getUUID());
        if (BLOOD.remove(e.getUUID()) != null) Network.sendBlood(e, 0);
    }

    public static void clearAllBlood() {
        HITS.clear();
        BLOOD.clear();
    }

    // victim: acumula heridas (niveles 1-9). Quien golpea solo se mancha la cara (nivel 1)
    private static void wound(LivingEntity e, boolean victim) {
        int level;
        if (victim) {
            int n = HITS.merge(e.getUUID(), 1, Integer::sum);
            level = Math.min(9, 1 + n / 2);        // 9 niveles de heridas
        } else {
            level = Math.max(1, BLOOD.getOrDefault(e.getUUID(), 0));
        }
        if (BLOOD.getOrDefault(e.getUUID(), 0) != level) {
            BLOOD.put(e.getUUID(), level);
            Network.sendBlood(e, level);
        }
    }

    // ---------- Boca y lengua ----------

    public static boolean mouthOpen(ServerPlayer p) { return MOUTH.contains(p.getUUID()); }

    public static int tongueTarget(ServerPlayer p) {
        Tongue t = TONGUES.get(p.getUUID());
        return t == null ? -1 : t.target == null ? -2 : t.target.getId();
    }

    public static void toggleMouth(ServerPlayer p) {
        if (!Froggy.converted(p)) return;
        if (!MOUTH.remove(p.getUUID())) MOUTH.add(p.getUUID());
        Network.sendFroggy(p);
    }

    // Clic derecho: la primera vez lanza la lengua; si atrapó a alguien, la segunda lo jala y lo estrella
    public static void tonguePress(ServerPlayer p) {
        if (!Froggy.converted(p) || SLAMS.containsKey(p.getUUID())) return;
        Tongue t = TONGUES.get(p.getUUID());
        if (t != null && t.target != null && t.target.isAlive()) {
            t.pulling = true;
            t.time = 0;
            return;
        }
        LivingEntity hit = rayTarget(p, 16);
        Tongue nt = new Tongue(p, hit);
        TONGUES.put(p.getUUID(), nt);
        MOUTH.add(p.getUUID());
        Network.sendFroggy(p);
    }

    private static LivingEntity rayTarget(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        Vec3 end = eye.add(look.scale(range));
        AABB box = p.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        EntityHitResult r = ProjectileUtil.getEntityHitResult(p.level(), p, eye, end, box,
                e -> e instanceof LivingEntity && e != p && !e.isSpectator() && e.isPickable()
                        && !(e instanceof Player pl && pl.isCreative()));
        if (r == null || !(r.getEntity() instanceof LivingEntity le)) return null;
        BlockHitResult b = p.level().clip(new ClipContext(eye, r.getLocation(), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        if (b.getType() != HitResult.Type.MISS) return null;     // hay una pared en medio
        return le;
    }

    private static void tickTongues() {
        if (TONGUES.isEmpty()) return;
        for (var it = new ArrayList<>(TONGUES.entrySet()).iterator(); it.hasNext(); ) {
            var en = it.next();
            Tongue t = en.getValue();
            ServerPlayer p = t.owner;
            if (p.isRemoved() || !p.isAlive() || !Froggy.converted(p)) {
                TONGUES.remove(en.getKey());
                continue;
            }
            t.time++;
            boolean end = false;
            if (t.target == null) {
                end = t.time > 14;                                   // lengua al aire: se recoge
            } else if (!t.target.isAlive() || t.target.level() != p.level() || t.target.distanceTo(p) > 24
                    || t.time > (t.pulling ? 50 : 160)) {
                end = true;
            } else if (t.pulling) {
                Vec3 want = p.position().add(Vec3.directionFromRotation(0, p.getYRot()).scale(0.9));
                Vec3 to = want.subtract(t.target.position());
                if (to.length() < 1.4) {
                    TONGUES.remove(en.getKey());
                    Network.sendFroggy(p);
                    startSlam(p, t.target);
                    continue;
                }
                Vec3 v = to.normalize().scale(0.9);
                t.target.setDeltaMovement(v.x, Math.max(v.y, 0.1), v.z);
                t.target.hurtMarked = true;
                t.target.fallDistance = 0;
            }
            if (end) {
                TONGUES.remove(en.getKey());
                Network.sendFroggy(p);
            }
        }
    }

    // Al comerse una parte: boca abierta, masticando, con sangre en la cara
    public static void chew(ServerPlayer p) {
        MOUTH.add(p.getUUID());
        CHEW.put(p.getUUID(), 40);
        wound(p, false);
        Network.sendFroggy(p);
    }

    private static void tickChew() {
        if (CHEW.isEmpty()) return;
        for (UUID id : new ArrayList<>(CHEW.keySet())) {
            int left = CHEW.get(id) - 1;
            if (left > 0) {
                CHEW.put(id, left);
                continue;
            }
            CHEW.remove(id);
            MOUTH.remove(id);
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            ServerPlayer sp = server == null ? null : server.getPlayerList().getPlayer(id);
            if (sp != null) Network.sendFroggy(sp);
        }
    }

    // ---------- Puertas y vidrios que se destruyen ----------

    public static void smashDoors(LivingEntity e) {
        if (e.level().isClientSide || e.tickCount % 2 != 0) return;
        double dx = e.getX() - e.xo, dz = e.getZ() - e.zo;
        if (Math.hypot(dx, dz) < 0.04) return;
        Vec3 dir = new Vec3(dx, 0, dz).normalize();
        for (double d : new double[]{0.5, 0.9}) {
            for (int dy = 0; dy < 2; dy++) {
                BlockPos pos = BlockPos.containing(e.getX() + dir.x * d, e.getY() + dy, e.getZ() + dir.z * d);
                BlockState st = e.level().getBlockState(pos);
                if (st.getBlock() instanceof DoorBlock || st.getBlock() instanceof FenceGateBlock
                        || st.is(Tags.Blocks.GLASS) || st.is(Tags.Blocks.GLASS_PANES)) {
                    e.level().destroyBlock(pos, false);     // suena como una puerta rompiéndose
                }
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || e.player.level().isClientSide) return;
        if (e.player instanceof ServerPlayer p && Froggy.converted(p)) {
            smashDoors(p);
            stomp(p);
            p.setAirSupply(p.getMaxAirSupply());      // respira bajo el agua
        }
    }

    // ---------- Eventos ----------

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) refresh(p);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            clearBlood(p);
            refresh(p);
        }
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) refresh(p);
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone e) {
        CompoundTag old = e.getOriginal().getPersistentData();
        if (old.getBoolean("Froggy")) e.getEntity().getPersistentData().putBoolean("Froggy", true);
    }

    // Quien empieza a verte, recibe tu estado
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking e) {
        if (!(e.getEntity() instanceof ServerPlayer watcher)) return;
        if (e.getTarget() instanceof ServerPlayer target) Network.sendFroggyTo(watcher, target);
        int lvl = BLOOD.getOrDefault(e.getTarget().getUUID(), 0);
        if (lvl > 0) Network.sendBloodTo(watcher, e.getTarget(), lvl);
    }

    // Tu nombre pasa a ser FroggyDudeMC (chat, lista de jugadores y sobre la cabeza)
    @SubscribeEvent
    public static void onName(PlayerEvent.NameFormat e) {
        if (Froggy.converted(e.getEntity())) e.setDisplayname(Component.literal(NAME));
    }

    @SubscribeEvent
    public static void onTabName(PlayerEvent.TabListNameFormat e) {
        if (Froggy.converted(e.getEntity())) e.setDisplayName(Component.literal(NAME));
    }

    // Cuerpo bajo y largo (cuatro patas), o de rodillas mientras estrella
    @SubscribeEvent
    public static void onSize(EntityEvent.Size e) {
        if (!(e.getEntity() instanceof Player p) || p.level() == null) return;
        if (e.getPose() != Pose.STANDING && e.getPose() != Pose.CROUCHING) return;
        if (!Froggy.converted(p)) return;
        if (Froggy.slamming(p)) {
            e.setNewSize(EntityDimensions.scalable(0.6F, 1.2F));
            e.setNewEyeHeight(1.0F);
        } else {
            e.setNewSize(EntityDimensions.scalable(0.6F, 0.95F));
            e.setNewEyeHeight(0.75F);
        }
    }

    // ---------- Derribar y estrellar ----------

    // Clic izquierdo: lo derriba al suelo y lo estrella, sin esperas
    @SubscribeEvent
    public static void onAttack(AttackEntityEvent e) {
        if (e.getEntity().level().isClientSide || !(e.getEntity() instanceof ServerPlayer p) || !Froggy.converted(p)) return;
        if (!(e.getTarget() instanceof LivingEntity victim)) return;
        Slam current = SLAMS.get(p.getUUID());
        if (current != null) {
            e.setCanceled(true);                       // ya lo tiene agarrado
            if (current.victim == victim) return;
            endSlam(p);                                // clic a otro: lo suelta y agarra al nuevo
        }
        if (startSlam(p, victim)) e.setCanceled(true);
    }

    public static boolean startSlam(LivingEntity slammer, LivingEntity victim) {
        if (slammer == victim || SLAMS.containsKey(slammer.getUUID())) return false;
        if (victim instanceof Player vp && (vp.isCreative() || vp.isSpectator())) return false;
        for (Slam other : SLAMS.values()) if (other.victim == victim) return false;   // ya lo tienen agarrado
        if (SLAMS.containsKey(victim.getUUID())) endSlam(victim);                      // el derribado deja de estrellar
        TONGUES.remove(victim.getUUID());
        TONGUES.remove(slammer.getUUID());

        Slam s = new Slam(slammer, victim);
        if (victim instanceof Mob mob) {
            s.wasNoAi = mob.isNoAi();
            mob.setNoAi(true);
        }
        if (slammer instanceof DoomEntity d) {
            double dx = victim.getX() - d.getX(), dz = victim.getZ() - d.getZ();
            float yaw = (float) (Mth.atan2(dz, dx) * 180 / Math.PI) - 90F;
            d.setYRot(yaw);
            d.yBodyRot = yaw;
            d.yHeadRot = yaw;
            d.getNavigation().stop();
            d.setNoAi(true);
            d.setVictim(victim.getId());
            if (victim instanceof ServerPlayer vp) {
                vp.sendSystemMessage(Component.literal("§c¡Golpéalo para soltarte! (o espera a que te suelte)"));
            }
        }
        SLAMS.put(slammer.getUUID(), s);
        wound(slammer, false);                      // le salpica sangre en la cara
        if (slammer instanceof ServerPlayer p) {
            p.refreshDimensions();
            Network.sendFroggy(p);
        }
        if (victim instanceof ServerPlayer vp) Network.sendFroggy(vp);
        return true;
    }

    private static void endSlam(LivingEntity slammer) {
        Slam s = SLAMS.remove(slammer.getUUID());
        if (s == null) return;
        if (s.victim instanceof Mob mob) mob.setNoAi(s.wasNoAi);
        if (s.victim instanceof DoomEntity vd) vd.grabCooldown = 80;
        if (slammer instanceof DoomEntity d) {
            d.setNoAi(false);
            d.setVictim(-1);
            d.grabCooldown = 100;       // tras soltarte tienes unos segundos para huir
        }
        if (slammer instanceof ServerPlayer p) {
            p.refreshDimensions();
            Network.sendFroggy(p);
        }
        if (s.victim instanceof ServerPlayer vp) Network.sendFroggy(vp);
    }

    // Quien golpea a quien estrella, lo va soltando
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent e) {
        Slam s = SLAMS.get(e.getEntity().getUUID());
        if (s != null && e.getSource().getEntity() != null && e.getSource().getEntity() != e.getEntity()) s.hits++;
    }

    private static float damageOf(LivingEntity slammer, LivingEntity victim) {
        if (slammer instanceof Player) return 2F;        // estrellón del jugador
        // presas de 20-40 de vida aguantan unos segundos (3 por estrellón); a quien tiene 500 corazones o es jefe le quitan 4 corazones
        return victim.getMaxHealth() > 100F ? 8F : 3F;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        tickTongues();
        tickBites(e.getServer());
        tickChew();
        if (SLAMS.isEmpty()) return;
        for (Slam s : new ArrayList<>(SLAMS.values())) {
            LivingEntity me = s.slammer, v = s.victim;

            // Se acaba si muere alguno, se alejan, te sueltan a golpes, la IA te suelta o (jugador) te agachas
            boolean stop = !me.isAlive() || !v.isAlive() || v.level() != me.level() || v.distanceTo(me) > 10
                    || s.hits >= FREE_HITS || (me instanceof DoomEntity && s.t > AI_RELEASE);
            if (me instanceof ServerPlayer p && (!Froggy.converted(p) || p.isShiftKeyDown())) stop = true;
            if (stop) {
                endSlam(me);
                continue;
            }
            s.t++;
            // estrella solo, cada medio segundo
            if (s.swing == 0 && s.t % 10 == 0) {
                s.swing = 6;
                if (me instanceof ServerPlayer sp) sp.swing(InteractionHand.MAIN_HAND, true);
                else me.swing(InteractionHand.MAIN_HAND);
            }
            boolean hit = false;
            double h = 0;
            if (s.swing > 0) {
                s.swing--;
                int k = 6 - s.swing;                       // 1..6
                h = k <= 3 ? 0.27 * k : 0.27 * (6 - k);    // lo levanta y lo baja de golpe
                hit = s.swing == 0;
            }
            Vec3 ahead = Vec3.directionFromRotation(0, me.getYRot()).scale(0.8);
            double x = me.getX() + ahead.x, y = me.getY() + h, z = me.getZ() + ahead.z;

            AABB box = v.getDimensions(v.getPose()).makeBoundingBox(x, y, z);
            if (me.level().noCollision(v, box)) {
                if (v instanceof ServerPlayer vp) vp.connection.teleport(x, y, z, vp.getYRot(), vp.getXRot());
                else v.moveTo(x, y, z, v.getYRot(), v.getXRot());
            }
            v.setDeltaMovement(Vec3.ZERO);
            v.fallDistance = 0;
            if (hit) {
                var src = me instanceof Player pl ? me.level().damageSources().playerAttack(pl)
                        : me.level().damageSources().mobAttack(me);
                v.hurt(src, damageOf(me, v));
                wound(v, true);
                me.level().playSound(null, v.getX(), v.getY(), v.getZ(), GroxMod.TUN.get(), SoundSource.PLAYERS, 1.6F, 1F);
            }
        }
    }

    // ---------- Arrancar, morder, saltar ----------

    private static final Map<UUID, Integer> BITE_CLOSE = new HashMap<>();
    private static final Map<UUID, Float> FALL = new HashMap<>();

    // Tecla B: morder a quien tienes agarrado (le muerdes la cara)
    public static void bite(ServerPlayer p) {
        Slam s = SLAMS.get(p.getUUID());
        if (s == null || !Froggy.converted(p)) return;
        s.victim.hurt(p.level().damageSources().playerAttack(p), 1.5F);
        wound(s.victim, true);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FOX_BITE, SoundSource.PLAYERS, 1F, 0.7F);
        if (MOUTH.add(p.getUUID())) Network.sendFroggy(p);
        BITE_CLOSE.put(p.getUUID(), 6);
    }

    private static void tickBites(MinecraftServer server) {
        if (BITE_CLOSE.isEmpty()) return;
        for (var en : new ArrayList<>(BITE_CLOSE.entrySet())) {
            int left = en.getValue() - 1;
            if (left > 0) {
                BITE_CLOSE.put(en.getKey(), left);
                continue;
            }
            BITE_CLOSE.remove(en.getKey());
            ServerPlayer p = server.getPlayerList().getPlayer(en.getKey());
            if (p != null && MOUTH.remove(p.getUUID())) Network.sendFroggy(p);
        }
    }

    // Aterrizar sobre alguien después de un salto alto lo aplasta
    private static void stomp(ServerPlayer p) {
        float prev = FALL.getOrDefault(p.getUUID(), 0F);
        FALL.put(p.getUUID(), p.fallDistance);
        if (!p.onGround() || prev < 2.5F) return;
        for (LivingEntity t : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(1.5, 0.6, 1.5),
                en -> en != p && en.isAlive() && !(en instanceof Player pl && (pl.isCreative() || pl.isSpectator())))) {
            t.hurt(p.level().damageSources().playerAttack(p), Math.min(30F, 3F + prev * 1.5F));
            wound(t, true);
        }
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.8F, 0.8F);
    }

    // Quien muere a manos de Froggydude (o de una IA con sus poderes) se desmiembra
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent e) {
        LivingEntity dead = e.getEntity();
        if (dead.level().isClientSide) return;
        Entity killer = e.getSource().getEntity();
        boolean byFroggy = (killer instanceof ServerPlayer p && p != dead && Froggy.converted(p)) || killer instanceof DoomEntity;
        if (byFroggy && !GameManager.handlesDeath(dead)) PartEntity.dismember(dead, false);
        SLAMS.remove(dead.getUUID());
        TONGUES.remove(dead.getUUID());
        clearBlood(dead);
    }
}
