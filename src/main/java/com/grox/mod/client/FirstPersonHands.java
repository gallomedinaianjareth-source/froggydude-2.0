package com.grox.mod.client;

import com.grox.mod.Froggy;
import com.grox.mod.GroxMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = GroxMod.ID, value = Dist.CLIENT)
public class FirstPersonHands {
    @SubscribeEvent
    public static void hand(RenderHandEvent event) {
        LocalPlayer p = Minecraft.getInstance().player;
        boolean victim = p != null && Froggy.isVictim(p.getId());
        if (p == null || !(Froggy.C_CONVERTED.contains(p.getId()) || victim)) return;
        FroggyRenderer fr = FroggyClient.renderer();
        if (fr == null) return;

        event.setCanceled(true);                              // se quita la mano normal
        if (event.getHand() != InteractionHand.MAIN_HAND) return;

        FroggyModel<?> model = fr.getModel();
        draw(event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(), model.rightArm(), true,
                event.getPartialTick(), p, victim);
        draw(event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(), model.leftArm(), false,
                event.getPartialTick(), p, victim);
    }

    // Las dos manos avanzan alternadas al correr; al estrellar suben y bajan juntas
    private static void draw(PoseStack pose, MultiBufferSource buffer, int light, ModelPart arm, boolean right,
                             float partial, LocalPlayer p, boolean victim) {
        float f = right ? 1F : -1F;
        float push = Mth.sin(FroggyClient.phase + (right ? 0F : Mth.PI)) * FroggyClient.speed;   // -1..1
        float lift = 0F;
        if (Froggy.C_SLAMMING.contains(p.getId())) {
            lift = Mth.sin(p.getAttackAnim(partial) * Mth.PI);
        }
        if (victim) {            // acostado: manos arriba intentando defenderse
            lift = 0.45F;
            push = Mth.sin((p.tickCount + partial) * 0.9F + (right ? 0F : 1.5F)) * 0.6F;
        }
        pose.pushPose();
        pose.translate(f * 0.64F, -0.6F + 0.1F * Math.abs(push) + 0.55F * lift, -0.72F + 0.35F * push - 0.2F * lift);
        pose.mulPose(Axis.YP.rotationDegrees(f * 45F));
        pose.translate(f * -1.0F, 3.6F, 3.5F);
        pose.mulPose(Axis.ZP.rotationDegrees(f * 120F));
        pose.mulPose(Axis.XP.rotationDegrees(200F));
        pose.mulPose(Axis.YP.rotationDegrees(f * -135F));
        pose.translate(f * 5.6F, 0F, 0F);
        arm.xRot = 0F;
        arm.yRot = 0F;
        arm.zRot = 0F;
        arm.render(pose, buffer.getBuffer(RenderType.entitySolid(FroggyRenderer.SKIN)), light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
