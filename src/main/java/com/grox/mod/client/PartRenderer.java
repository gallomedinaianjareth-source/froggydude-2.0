package com.grox.mod.client;

import com.grox.mod.GroxMod;
import com.grox.mod.PartEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

import java.util.UUID;

// Dibuja una parte del cuerpo (cabeza, torso, brazo o pierna) con la skin de quien murió
public class PartRenderer extends EntityRenderer<PartEntity> {
    private final HumanoidModel<LivingEntity> model;

    public PartRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.2F;
        this.model = new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER));
    }

    @Override
    public ResourceLocation getTextureLocation(PartEntity e) {
        String t = e.tex();
        if (t.startsWith("p:")) {
            try {
                UUID id = UUID.fromString(t.substring(2));
                var conn = Minecraft.getInstance().getConnection();
                PlayerInfo info = conn == null ? null : conn.getPlayerInfo(id);
                return info != null ? info.getSkinLocation() : DefaultPlayerSkin.getDefaultSkin(id);
            } catch (IllegalArgumentException ex) {
                return new ResourceLocation(GroxMod.ID, "textures/entity/meat.png");
            }
        }
        return new ResourceLocation(GroxMod.ID, "textures/entity/" + t.substring(2) + ".png");
    }

    @Override
    public void render(PartEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
        ModelPart[] parts = {model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        // centro de cada parte en el modelo (en píxeles, y hacia abajo)
        float[] centers = {-4F, 6F, 4F, 4F, 6F, 6F};
        boolean piece = e.part() >= 6;
        int i = Math.max(0, Math.min(5, piece ? e.part() - 6 : e.part()));
        ModelPart part = parts[i];
        part.setPos(0F, 0F, 0F);
        part.setRotation(0F, 0F, 0F);

        pose.pushPose();
        pose.translate(0.0, piece ? 0.09 : (i == 0 ? 0.2 : 0.1), 0.0);
        pose.mulPose(Axis.YP.rotationDegrees((e.getId() * 53) % 360));
        pose.mulPose(Axis.XP.rotationDegrees(piece ? (e.getId() * 37) % 360 : 90F));     // tumbada en el suelo
        float sc = piece ? 0.45F : 0.8F;
        pose.scale(-sc, -sc, sc);
        pose.translate(0.0, -centers[i] / 16F, 0.0);
        VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(e)));
        part.render(pose, vc, light, OverlayTexture.NO_OVERLAY);
        if (i == 0) {
            model.hat.setPos(0F, 0F, 0F);
            model.hat.setRotation(0F, 0F, 0F);
            model.hat.render(pose, vc, light, OverlayTexture.NO_OVERLAY);
        }
        pose.popPose();
        super.render(e, yaw, partial, pose, buffer, light);
    }
}
