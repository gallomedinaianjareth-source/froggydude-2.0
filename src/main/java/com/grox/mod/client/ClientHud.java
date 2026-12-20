package com.grox.mod.client;

import com.grox.mod.Froggy;
import com.grox.mod.GroxMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

// Con 500 corazones los de Minecraft no caben: se muestran como número. Con poca vida, pantalla roja (sin latidos).
@Mod.EventBusSubscriber(modid = GroxMod.ID, value = Dist.CLIENT)
public class ClientHud {
    @SubscribeEvent
    public static void pre(RenderGuiOverlayEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) return;
        GuiGraphics g = e.getGuiGraphics();
        int w = e.getWindow().getGuiScaledWidth(), h = e.getWindow().getGuiScaledHeight();

        if (e.getOverlay() == VanillaGuiOverlay.PLAYER_HEALTH.type() && p.getMaxHealth() > 40F) {
            e.setCanceled(true);
            String s = "\u2764 " + (int) Math.ceil(p.getHealth() / 2F) + " / " + (int) (p.getMaxHealth() / 2F);
            g.drawString(mc.font, s, w / 2 - 91, h - 39, 0xFF3333, true);
        } else if (e.getOverlay() == VanillaGuiOverlay.VIGNETTE.type()
                && (Froggy.C_CONVERTED.contains(p.getId()) || p.getMaxHealth() > 40F)) {
            float t = Math.min(6F, p.getMaxHealth() * 0.2F);
            if (p.getHealth() <= t && p.isAlive()) {
                float a = 0.25F + 0.4F * (1F - p.getHealth() / t);
                g.fill(0, 0, w, h, ((int) (a * 255) << 24) | 0xCC0000);
            }
        }
    }
}
