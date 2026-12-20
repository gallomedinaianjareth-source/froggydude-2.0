package com.grox.mod.client;

import com.grox.mod.Froggy;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;

// Modelo humano normal que levanta los brazos cuando lo tienen derribado
public class VictimModel<T extends LivingEntity> extends HumanoidModel<T> {
    public VictimModel(ModelPart root) {
        super(root);
    }

    @Override
    public void setupAnim(T e, float ls, float lsa, float age, float yaw, float pitch) {
        super.setupAnim(e, ls, lsa, age, yaw, pitch);
        if (Froggy.isVictim(e.getId())) {
            FroggyModel.victim(this, age);
            hat.copyFrom(head);
        }
    }
}
