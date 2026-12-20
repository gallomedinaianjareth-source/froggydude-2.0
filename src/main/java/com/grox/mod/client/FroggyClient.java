package com.grox.mod.client;

import com.grox.mod.DoomEntity;
import com.grox.mod.Froggy;
import com.grox.mod.GroxMod;
import com.grox.mod.Network;
import com.grox.mod.PartEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.Map;

@Mod.EventBusSubscriber(modid = GroxMod.ID, value = Dist.CLIENT)
public class FroggyClient {
    public static EntityRendererProvider.Context context;
    private static FroggyRenderer renderer;
    private static boolean rendering, failed, jumpWas;
    private static long lastJump = -100;

    // para las manos en primera persona
    public static float phase, speed;

    public static FroggyRenderer renderer() {
        if (renderer == null && context != null) renderer = new FroggyRenderer(context);
        return renderer;
    }

    public static void onSync(int id, boolean converted, boolean slamming, int victimId, boolean mouth, int tongue) {
        if (victimId >= 0) Froggy.C_VICTIM.put(id, victimId); else Froggy.C_VICTIM.remove(id);
        set(Froggy.C_CONVERTED, id, converted);
        set(Froggy.C_SLAMMING, id, slamming);
        set(Froggy.C_MOUTH, id, mouth);
        if (tongue != -1) Froggy.C_TONGUE.put(id, tongue); else Froggy.C_TONGUE.remove(id);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            Entity e = mc.level.getEntity(id);
            if (e != null) e.refreshDimensions();
            if (e instanceof Player p) p.refreshDisplayName();   // el nombre pasa a ser FroggyDudeMC
        }
    }

    public static void onBlood(int id, int level) {
        if (level > 0) Froggy.C_BLOOD.put(id, level); else Froggy.C_BLOOD.remove(id);
    }

    private static void set(java.util.Set<Integer> s, int id, boolean on) {
        if (on) s.add(id); else s.remove(id);
    }

    private static boolean touchingWall(Entity e) {
        return !e.level().noCollision(e, e.getBoundingBox().inflate(0.12, -0.1, 0.12));
    }

    private static void smoke(Minecraft mc, Entity e) {
        double dd = Math.hypot(e.getX() - e.xo, e.getZ() - e.zo);
        if (dd < 0.06 || !e.onGround()) return;
        Vec3 f = Vec3.directionFromRotation(0, e.getYRot());
        for (double off : new double[]{0.55, -0.55}) {          // manos delante, pies detrás
            for (double side : new double[]{-0.2, 0.2}) {
                if (mc.level.random.nextFloat() > 0.5F) continue;
                mc.level.addParticle(GroxMod.SMOKE.get(),
                        e.getX() + f.x * off - f.z * side, e.getY() + 0.08, e.getZ() + f.z * off + f.x * side,
                        0, 0.01, 0);
            }
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            Froggy.C_CONVERTED.clear(); Froggy.C_SLAMMING.clear(); Froggy.C_MOUTH.clear(); Froggy.C_CLIMB.clear(); Froggy.C_AIR.clear();
            Froggy.C_VICTIM.clear(); Froggy.C_TONGUE.clear(); Froggy.C_BLOOD.clear();
            return;
        }
        if (mc.isPaused()) return;
        LocalPlayer me = mc.player;

        double d = Math.hypot(me.getX() - me.xo, me.getZ() - me.zo);
        speed += ((float) Math.min(d * 5, 1) - speed) * 0.4F;
        phase += (float) d * 6F;

        // tecla K: abrir / cerrar la boca
        while (ClientSetup.MOUTH_KEY.consumeClick()) {
            if (Froggy.C_CONVERTED.contains(me.getId())) Network.sendInput(0);
        }

        // tecla B: morder (mantenida, una mordida cada 4 ticks)
        while (ClientSetup.BITE_KEY.consumeClick()) { }
        if (ClientSetup.BITE_KEY.isDown() && mc.level.getGameTime() % 4 == 0
                && Froggy.C_SLAMMING.contains(me.getId())) Network.sendInput(2);

        // doble toque de Espacio: salto muy alto
        boolean jd = mc.options.keyJump.isDown();
        if (jd && !jumpWas && Froggy.C_CONVERTED.contains(me.getId()) && !Froggy.isVictim(me.getId())) {
            long now = mc.level.getGameTime();
            if (now - lastJump <= 8 && !me.onGround()) {
                Vec3 m = me.getDeltaMovement();
                me.setDeltaMovement(m.x * 1.4, 1.15, m.z * 1.4);
                lastJump = -100;
            } else {
                lastJump = now;
            }
        }
        jumpWas = jd;

        // tecla U: lengua (otra vez: jala y estrella)
        while (ClientSetup.TONGUE_KEY.consumeClick()) {
            if (Froggy.C_CONVERTED.contains(me.getId())) Network.sendInput(1);
        }

        for (Player p : mc.level.players()) {
            int id = p.getId();
            if (!Froggy.C_CONVERTED.contains(id)) {
                Froggy.C_CLIMB.remove(id);
                continue;
            }
            boolean climb = !Froggy.C_SLAMMING.contains(id) && !Froggy.isVictim(id) && !p.onGround()
                    && p.getY() - p.yo > -0.01 && touchingWall(p);
            set(Froggy.C_CLIMB, id, climb);
            // en el aire (salto alto): de pie con los brazos arriba
            double dy = p.getY() - p.yo;
            boolean air = !p.onGround() && !climb && !p.isInWater() && !Froggy.C_SLAMMING.contains(id)
                    && (Froggy.C_AIR.contains(id) || dy > 0.25 || dy < -0.35);
            set(Froggy.C_AIR, id, air);
            if (!Froggy.C_SLAMMING.contains(id)) smoke(mc, p);
        }

        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof DoomEntity dm) {
                if (dm.victimId() >= 0) {
                    Froggy.C_VICTIM.put(dm.getId(), dm.victimId());
                    Froggy.C_SLAMMING.add(dm.getId());
                } else {
                    Froggy.C_VICTIM.remove(dm.getId());
                    Froggy.C_SLAMMING.remove(dm.getId());
                }
                if (dm.victimId() < 0) smoke(mc, dm);
                // FroggyDoom: lengua y boca abierta
                if (dm.tongueId() >= 0) {
                    Froggy.C_TONGUE.put(dm.getId(), dm.tongueId());
                    Froggy.C_MOUTH.add(dm.getId());
                } else if (Froggy.C_TONGUE.containsKey(dm.getId())) {
                    Froggy.C_TONGUE.remove(dm.getId());
                    Froggy.C_MOUTH.remove(dm.getId());
                }
            }
            // sin destello rojo al recibir daño: solo quedan las heridas
            if (e instanceof LivingEntity le && le.hurtTime > 0
                    && (Froggy.C_BLOOD.containsKey(e.getId()) || Froggy.isVictim(e.getId()) || e instanceof DoomEntity
                    || Froggy.C_CONVERTED.contains(e.getId()))) {
                le.hurtTime = 0;
            }
        }

        // Escalar paredes: contra una pared, adelante o salto sube; agacharse se queda pegado
        int myId = me.getId();
        if (Froggy.C_CONVERTED.contains(myId) && !Froggy.C_SLAMMING.contains(myId) && !me.isInWater() && touchingWall(me)) {
            Vec3 m = me.getDeltaMovement();
            if (mc.options.keyUp.isDown() || mc.options.keyJump.isDown()) {
                me.setDeltaMovement(m.x, 0.22, m.z);
                me.fallDistance = 0F;
            } else if (me.isShiftKeyDown() && !me.onGround()) {
                me.setDeltaMovement(m.x, 0.0, m.z);
                me.fallDistance = 0F;
            }
        }
    }

    // Derribado: no puedes caminar (antes te ibas a otro lado y te llegaba el daño allí)
    @SubscribeEvent
    public static void noMove(MovementInputUpdateEvent e) {
        if (e.getEntity() == Minecraft.getInstance().player && Froggy.isVictim(e.getEntity().getId())) {
            e.getInput().forwardImpulse = 0F;
            e.getInput().leftImpulse = 0F;
            e.getInput().jumping = false;
            e.getInput().up = e.getInput().down = e.getInput().left = e.getInput().right = false;
        }
    }

    // Derribado: ves el techo, como si estuvieras acostado
    @SubscribeEvent
    public static void cam(ViewportEvent.ComputeCameraAngles e) {
        LocalPlayerHolder.apply(e);
    }

    // Suena TUN (al estrellar) en lugar de los golpes y quejidos normales
    @SubscribeEvent
    public static void sound(PlaySoundEvent e) {
        SoundInstance s = e.getSound();
        if (s == null || (Froggy.C_CONVERTED.isEmpty() && Froggy.C_VICTIM.isEmpty())) return;
        String p = s.getLocation().getPath();
        if (p.startsWith("entity.player.attack") || p.endsWith(".hurt") || p.startsWith("entity.player.hurt")) {
            e.setSound(null);
        }
    }

    // Sin nombre sobre la cabeza mientras estrella o lo estrellan
    @SubscribeEvent
    public static void nameTag(RenderNameTagEvent e) {
        int id = e.getEntity().getId();
        if (Froggy.C_VICTIM.containsKey(id) || Froggy.isVictim(id)) e.setResult(Event.Result.DENY);
    }

    // Los jugadores convertidos (y los derribados) se dibujan con nuestro modelo;
    // el derribado se dibuja tumbado boca arriba en el suelo
    @SubscribeEvent
    public static void pre(RenderLivingEvent.Pre<?, ?> event) {
        if (rendering) return;
        int id = event.getEntity().getId();
        boolean victim = Froggy.isVictim(id);
        FroggyRenderer fr = context == null ? null : renderer();
        boolean custom = fr != null && event.getEntity() instanceof AbstractClientPlayer fp
                && (Froggy.C_CONVERTED.contains(fp.getId()) || victim);
        if (victim) lieDown(event);                    // se saca en Post (o aquí abajo)
        if (!custom) return;

        if (failed) {
            return;                                    // si algo falló una vez, se usa el dibujo normal
        }
        AbstractClientPlayer p = (AbstractClientPlayer) event.getEntity();
        // se dibuja en una copia de la pila de matrices: si falla, no deja nada desbalanceado
        PoseStack orig = event.getPoseStack();
        PoseStack ps = new PoseStack();
        ps.last().pose().set(orig.last().pose());
        ps.last().normal().set(orig.last().normal());
        boolean ok = false;
        rendering = true;
        try {
            fr.render(p, p.getYRot(), event.getPartialTick(), ps, event.getMultiBufferSource(), event.getPackedLight());
            ok = true;
        } catch (Throwable t) {
            failed = true;
            t.printStackTrace();
        } finally {
            rendering = false;
        }
        if (ok) {
            if (victim) orig.popPose();
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void post(RenderLivingEvent.Post<?, ?> event) {
        if (Froggy.isVictim(event.getEntity().getId())) event.getPoseStack().popPose();
    }

    private static void lieDown(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity victim = event.getEntity();
        Minecraft mc = Minecraft.getInstance();
        float yaw = 0F;
        for (Map.Entry<Integer, Integer> en : Froggy.C_VICTIM.entrySet()) {
            if (en.getValue() == victim.getId() && mc.level != null) {
                Entity f = mc.level.getEntity(en.getKey());
                if (f != null) yaw = Mth.rotLerp(event.getPartialTick(), f.yRotO, f.getYRot());
            }
        }
        float bodyYaw = Mth.rotLerp(event.getPartialTick(), victim.yBodyRotO, victim.yBodyRot);
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(0.0, 0.2, 0.0);
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.mulPose(Axis.XP.rotationDegrees(90F));
        pose.mulPose(Axis.YP.rotationDegrees(bodyYaw - 180F));   // anula su giro: queda boca arriba
        pose.translate(0.0, -victim.getBbHeight() / 2F, 0.0);
    }

    // Lengua larga
    @SubscribeEvent
    public static void tongues(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || Froggy.C_TONGUE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Camera cam = event.getCamera();
        Vec3 c = cam.getPosition();
        float pt = event.getPartialTick();
        Matrix4f m = event.getPoseStack().last().pose();
        MultiBufferSource.BufferSource bs = mc.renderBuffers().bufferSource();
        VertexConsumer vc = bs.getBuffer(RenderType.leash());
        for (Map.Entry<Integer, Integer> en : Froggy.C_TONGUE.entrySet()) {
            Entity f = mc.level.getEntity(en.getKey());
            if (!(f instanceof LivingEntity lf)) continue;
            Vec3 look = lf.getViewVector(pt);
            Vec3 start = lf.getEyePosition(pt).add(look.scale(0.35)).add(0, -0.2, 0);
            Vec3 end;
            if (en.getValue() == -2) {
                end = start.add(look.scale(6));
            } else {
                Entity t = mc.level.getEntity(en.getValue());
                if (t == null) continue;
                end = t.getPosition(pt).add(0, t.getBbHeight() / 2.0, 0);
            }
            ribbon(vc, m, start.subtract(c), end.subtract(c));
        }
        bs.endBatch(RenderType.leash());
    }

    private static void ribbon(VertexConsumer vc, Matrix4f m, Vec3 a, Vec3 b) {
        Vec3 dir = b.subtract(a);
        if (dir.lengthSqr() < 1e-4) return;
        dir = dir.normalize();
        Vec3 side = dir.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 1e-4) side = new Vec3(1, 0, 0);
        side = side.normalize().scale(0.05);
        Vec3 up = side.normalize().cross(dir).scale(0.05);
        int n = 12;
        for (int i = 0; i <= n; i++) {
            Vec3 p = a.add(b.subtract(a).scale(i / (double) n));
            vertex(vc, m, p.subtract(side));
            vertex(vc, m, p.add(side));
        }
        for (int i = n; i >= 0; i--) {
            Vec3 p = a.add(b.subtract(a).scale(i / (double) n));
            vertex(vc, m, p.subtract(up));
            vertex(vc, m, p.add(up));
        }
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, Vec3 p) {
        vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(0.85F, 0.25F, 0.35F, 1F)
                .uv2(LightTexture.FULL_BRIGHT).endVertex();
    }
}

class LocalPlayerHolder {
    static void apply(ViewportEvent.ComputeCameraAngles e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.options.getCameraType().isFirstPerson() && Froggy.isVictim(mc.player.getId())) {
            e.setPitch(-65F);
        }
    }
}
