package com.grox.mod.client;

import com.grox.mod.GroxMod;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = GroxMod.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class ClientSetup {
    public static final KeyMapping MOUTH_KEY = new KeyMapping("key.grox.mouth", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K, "key.categories.grox");

    public static final KeyMapping TONGUE_KEY = new KeyMapping("key.grox.tongue", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_U, "key.categories.grox");

    public static final KeyMapping BITE_KEY = new KeyMapping("key.grox.bite", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B, "key.categories.grox");

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent event) {
        event.register(MOUTH_KEY);
        event.register(TONGUE_KEY);
        event.register(BITE_KEY);
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(GroxMod.PREY.get(), PreyRenderer::new);
        event.registerEntityRenderer(GroxMod.DOOM.get(), DoomRenderer::new);
        event.registerEntityRenderer(GroxMod.PART.get(), PartRenderer::new);
    }

    @SubscribeEvent
    public static void particles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(GroxMod.SMOKE.get(), GraySmoke.Provider::new);
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.AddLayers event) {
        FroggyClient.context = event.getContext();
        // heridas también en los jugadores normales
        for (String skin : event.getSkins()) {
            Object r = event.getSkin(skin);
            if (r instanceof PlayerRenderer pr) pr.addLayer(new BloodLayer<>(pr));
        }
    }
}
