package com.grox.mod.client;

import com.grox.mod.DoomEntity;
import com.grox.mod.GroxMod;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

// FroggyDoom (0), Froggydude de la IA (1) y el mono (2)
public class DoomRenderer extends MobRenderer<DoomEntity, FroggyModel<DoomEntity>> {
    private static final ResourceLocation[] TEX = {
            new ResourceLocation(GroxMod.ID, "textures/entity/froggydoom.png"),
            new ResourceLocation(GroxMod.ID, "textures/entity/froggydude.png"),
            new ResourceLocation(GroxMod.ID, "textures/entity/monkey.png")};

    public DoomRenderer(EntityRendererProvider.Context context) {
        super(context, new FroggyModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);
        addLayer(new BloodLayer<>(this));
    }

    private static final ResourceLocation DOOM_OPEN = new ResourceLocation(GroxMod.ID, "textures/entity/froggydoom_open.png");

    @Override
    public ResourceLocation getTextureLocation(DoomEntity e) {
        if (e.variant() == 0 && com.grox.mod.Froggy.C_MOUTH.contains(e.getId())) return DOOM_OPEN;
        return TEX[Math.max(0, Math.min(TEX.length - 1, e.variant()))];
    }

    @Override
    protected void setupRotations(DoomEntity e, PoseStack pose, float age, float yaw, float partial) {
        super.setupRotations(e, pose, age, yaw, partial);
        FroggyRenderer.applyPose(pose, e, partial);
    }
}
