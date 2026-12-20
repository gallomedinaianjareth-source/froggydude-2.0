package com.grox.mod.client;

import com.grox.mod.GroxMod;
import com.grox.mod.PreyEntity;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

// Skins 0-9: Grox y jugadores; 10-19: novias
public class PreyRenderer extends HumanoidMobRenderer<PreyEntity, VictimModel<PreyEntity>> {
    private static final ResourceLocation[] SKINS = new ResourceLocation[20];

    static {
        for (int i = 0; i < 10; i++) {
            SKINS[i] = new ResourceLocation(GroxMod.ID, "textures/entity/prey_" + i + ".png");
            SKINS[10 + i] = new ResourceLocation(GroxMod.ID, "textures/entity/girl_" + i + ".png");
        }
    }

    public PreyRenderer(EntityRendererProvider.Context context) {
        super(context, new VictimModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);
        addLayer(new BloodLayer<>(this));
    }

    @Override
    public ResourceLocation getTextureLocation(PreyEntity entity) {
        return SKINS[Math.max(0, Math.min(SKINS.length - 1, entity.getSkin()))];
    }
}
