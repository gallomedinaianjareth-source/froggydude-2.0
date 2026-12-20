package com.grox.mod.client;

import com.grox.mod.Froggy;
import com.grox.mod.GroxMod;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

// Heridas: sangre en la cara, torso, brazos y piernas. Quien golpea solo se mancha la cara.
public class BloodLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
    private static final ResourceLocation[] TEX = {
            new ResourceLocation(GroxMod.ID, "textures/entity/blood_1.png"),
            new ResourceLocation(GroxMod.ID, "textures/entity/blood_2.png"),
            new ResourceLocation(GroxMod.ID, "textures/entity/blood_3.png")};

    public BloodLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffer, int light, T e, float ls, float lsa, float pt,
                       float age, float yaw, float pitch) {
        int lvl = Froggy.C_BLOOD.getOrDefault(e.getId(), 0);
        if (lvl <= 0 || e.isInvisible()) return;
        if (e instanceof net.minecraft.client.player.AbstractClientPlayer && Froggy.C_CONVERTED.contains(e.getId())) return; // Froggydude usa sus skins con sangre
        lvl = Math.min(3, (lvl + 2) / 3);
        getParentModel().renderToBuffer(pose, buffer.getBuffer(RenderType.entityTranslucent(TEX[lvl - 1])),
                light, OverlayTexture.NO_OVERLAY, 1F, 1F, 1F, 1F);
    }
}
