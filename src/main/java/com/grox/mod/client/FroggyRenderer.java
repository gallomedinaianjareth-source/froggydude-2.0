package com.grox.mod.client;

import com.grox.mod.Froggy;
import com.grox.mod.GroxMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

public class FroggyRenderer extends LivingEntityRenderer<AbstractClientPlayer, FroggyModel<AbstractClientPlayer>> {
    public static final ResourceLocation SKIN = new ResourceLocation(GroxMod.ID, "textures/entity/froggydude.png");
    public static final ResourceLocation OPEN = new ResourceLocation(GroxMod.ID, "textures/entity/froggydude_open.png");

    // Froggydude herido: 9 skins, de poca a mucha sangre
    private static final ResourceLocation[] BLOODY = new ResourceLocation[9];

    static {
        for (int i = 0; i < 9; i++) {
            BLOODY[i] = new ResourceLocation(GroxMod.ID, "textures/entity/froggydude_blood_" + (i + 1) + ".png");
        }
    }

    public FroggyRenderer(EntityRendererProvider.Context context) {
        super(context, new FroggyModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);
        addLayer(new BloodLayer<>(this));
    }

    // Froggydude usa su skin (con la boca abierta si pulsó K); quien está derribado conserva la suya
    @Override
    public ResourceLocation getTextureLocation(AbstractClientPlayer player) {
        if (Froggy.C_CONVERTED.contains(player.getId())) {
            int lvl = Froggy.C_BLOOD.getOrDefault(player.getId(), 0);
            if (lvl > 0 && !Froggy.C_MOUTH.contains(player.getId())) return BLOODY[Math.min(9, lvl) - 1];
            return Froggy.C_MOUTH.contains(player.getId()) ? OPEN : SKIN;
        }
        return player.getSkinTextureLocation();
    }

    @Override
    protected void setupRotations(AbstractClientPlayer player, PoseStack pose, float age, float yaw, float partial) {
        super.setupRotations(player, pose, age, yaw, partial);
        applyPose(pose, player, partial);
    }

    // Cuatro patas: el cuerpo sube y baja con el galope; de pie al estrellar, escalar o saltar
    public static void applyPose(PoseStack pose, LivingEntity e, float partial) {
        int id = e.getId();
        if (!FroggyModel.froggy(e) || Froggy.isVictim(id)) return;
        if (Froggy.C_SLAMMING.contains(id) || Froggy.C_CLIMB.contains(id) || Froggy.C_AIR.contains(id)) return;
        float ls = e.animationPosition - e.animationSpeed * (1F - partial);
        float lsa = Mth.lerp(partial, e.animationSpeedOld, e.animationSpeed);
        float[] g = FroggyModel.gait(ls, lsa);
        float th = g[0];
        pose.translate(0.0, g[3] - 1.125F * Mth.cos(th), -1.125F * Mth.sin(th));
        pose.mulPose(Axis.XP.rotation(th));
    }
}
