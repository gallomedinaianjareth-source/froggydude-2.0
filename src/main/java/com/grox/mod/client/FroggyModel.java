package com.grox.mod.client;

import com.grox.mod.DoomEntity;
import com.grox.mod.Froggy;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

// Modelo de Froggydude: cuatro patas, de rodillas al estrellar, escalando, y "brazos arriba" para quien está en el suelo.
// Con el cuerpo tumbado (ver FroggyRenderer.applyPose) un brazo con xRot = TILT queda vertical hacia el suelo,
// y menos xRot lo lleva hacia adelante.
public class FroggyModel<T extends LivingEntity> extends HumanoidModel<T> {
    private static final float TILT = -1.344F;   // cuerpo casi horizontal (-77°), el pecho un poco más alto que la cadera
    private static final float LEG_BACK = 0.6F;  // patas traseras dobladas hacia atrás

    public FroggyModel(ModelPart root) {
        super(root);
    }

    public ModelPart rightArm() { return rightArm; }

    public ModelPart leftArm() { return leftArm; }

    public static boolean froggy(LivingEntity e) {
        return e instanceof DoomEntity || Froggy.C_CONVERTED.contains(e.getId());
    }

    @Override
    public void setupAnim(T e, float ls, float lsa, float age, float yaw, float pitch) {
        super.setupAnim(e, ls, lsa, age, yaw, pitch);
        int id = e.getId();
        if (Froggy.isVictim(id)) {
            victim(this, age);
            hat.copyFrom(head);
            return;
        }
        if (!froggy(e)) return;
        rest();
        if (Froggy.C_SLAMMING.contains(id)) kneel(age, id, e instanceof DoomEntity);
        else if (Froggy.C_CLIMB.contains(id)) climb(age, e);
        else if (Froggy.C_AIR.contains(id)) air();
        else gallop(ls, lsa, yaw, pitch);
        hat.copyFrom(head);
    }

    // posiciones base del modelo (las otras poses las mueven)
    private void rest() {
        head.setPos(0F, 0F, 0F);
        body.setPos(0F, 0F, 0F);
        rightArm.setPos(-5F, 2F, 0F);
        leftArm.setPos(5F, 2F, 0F);
        rightLeg.setPos(-1.9F, 12F, 0.1F);
        leftLeg.setPos(1.9F, 12F, 0.1F);
        body.xRot = body.yRot = body.zRot = 0F;
    }

    // Galope de cebra: a saltos. Se estira en el aire (manos adelante, patas atrás) y se encoge al caer.
    // Devuelve {inclinación del cuerpo, ángulo de las manos, ángulo de las patas, altura, extensión}
    public static float[] gait(float ls, float lsa) {
        float amt = Math.min(1F, lsa * 1.6F);
        float g = ls * 0.63F;
        float eA = (1F + Mth.cos(g)) / 2F;            // 1 = manos estiradas, 0 = recogidas
        float eL = (1F + Mth.cos(g + 0.9F)) / 2F;     // las patas van un poco desfasadas
        float ext = (eA + eL) / 2F;
        float theta = Mth.lerp(amt, TILT, -1.5F + 0.55F * (1F - ext));
        float phiArm = Mth.lerp(amt, 0F, Mth.lerp(eA, 0.25F, 1.9F));
        float phiLeg = Mth.lerp(amt, -LEG_BACK, Mth.lerp(eL, 0.55F, -1.7F));
        float h = 0.68F + amt * (-0.13F + 0.35F * ext);
        return new float[]{theta, phiArm, phiLeg, h, ext};
    }

    private void gallop(float ls, float lsa, float yaw, float pitch) {
        float amt = Math.min(1F, lsa * 1.6F);
        float[] g = gait(ls, lsa);
        float t = g[0];
        rightArm.xRot = t - g[1];
        leftArm.xRot = t - g[1];
        rightLeg.xRot = t - g[2];
        leftLeg.xRot = t - g[2];
        rightArm.yRot = -0.12F;
        leftArm.yRot = 0.12F;
        rightLeg.yRot = -0.2F;
        leftLeg.yRot = 0.2F;
        rightArm.zRot = leftArm.zRot = rightLeg.zRot = leftLeg.zRot = 0F;
        head.xRot = t - (0.15F + 0.35F * (1F - g[4]) * amt) + pitch * ((float) Math.PI / 180F) * 0.6F;
        head.yRot = 0F;
        head.zRot = Mth.clamp(-yaw * ((float) Math.PI / 180F) * 0.8F, -0.9F, 0.9F);
    }

    // Al estrellar: de pie sobre el que está en el suelo, con las manos arriba; las baja de golpe para estrellarlo
    private void kneel(float age, int id, boolean ai) {
        // la IA sube y baja los brazos con el ritmo del estrellón; el jugador, con su golpe
        float a = ai ? (Mth.cos(age * Mth.PI / 5F) + 1F) / 2F : Mth.sin(attackTime * Mth.PI);
        float arms = -2.9F + 2.3F * (1F - a);            // a = 1: brazos en alto; a = 0: abajo (estrellón)
        rightArm.xRot = arms;
        leftArm.xRot = arms;
        rightArm.yRot = -0.2F;
        leftArm.yRot = 0.2F;
        rightArm.zRot = leftArm.zRot = 0F;
        rightLeg.xRot = -0.25F;
        leftLeg.xRot = 0.25F;
        rightLeg.yRot = leftLeg.yRot = rightLeg.zRot = leftLeg.zRot = 0F;
        head.xRot = Froggy.C_MOUTH.contains(id) ? 0.9F : 0.35F;     // con la boca abierta se agacha a morder
        head.yRot = head.zRot = 0F;
    }

    // En el aire tras un salto alto: de pie con los brazos arriba
    private void air() {
        rightArm.xRot = leftArm.xRot = -3.0F;
        rightArm.yRot = -0.3F;
        leftArm.yRot = 0.3F;
        rightArm.zRot = leftArm.zRot = 0F;
        rightLeg.xRot = 0.2F;
        leftLeg.xRot = -0.2F;
        rightLeg.yRot = leftLeg.yRot = rightLeg.zRot = leftLeg.zRot = 0F;
        head.xRot = -0.3F;
        head.yRot = head.zRot = 0F;
    }

    // Escalando: cuerpo vertical pegado a la pared, brazos arriba alternándose
    private void climb(float age, T e) {
        boolean moving = Math.abs(e.getY() - e.yo) > 0.01;
        float a = moving ? Mth.sin(age * 0.5F) : 0F;
        rightArm.xRot = -2.7F + 0.5F * a;
        leftArm.xRot = -2.7F - 0.5F * a;
        rightArm.yRot = -0.25F;
        leftArm.yRot = 0.25F;
        rightArm.zRot = leftArm.zRot = 0F;
        rightLeg.xRot = -0.5F - 0.5F * a;
        leftLeg.xRot = -0.5F + 0.5F * a;
        rightLeg.yRot = leftLeg.yRot = rightLeg.zRot = leftLeg.zRot = 0F;
        head.xRot = -0.5F;
        head.yRot = head.zRot = 0F;
    }

    // Tumbado en el suelo: brazos arriba tratando de soltarse; la cabeza se levanta mirando al que estrella y baja de golpe
    public static void victim(HumanoidModel<?> m, float age) {
        float w = Mth.sin(age * 0.9F);
        m.rightArm.xRot = -1.55F + 0.3F * w;
        m.leftArm.xRot = -1.55F - 0.3F * w;
        m.rightArm.yRot = -0.25F;
        m.leftArm.yRot = 0.25F;
        m.rightArm.zRot = m.leftArm.zRot = 0F;
        m.rightLeg.xRot = 0.15F * w;
        m.leftLeg.xRot = -0.15F * w;
        float a = (Mth.cos(age * Mth.PI / 5F) + 1F) / 2F;
        m.head.xRot = 0.8F * a;
        m.head.yRot = m.head.zRot = 0F;
    }
}
