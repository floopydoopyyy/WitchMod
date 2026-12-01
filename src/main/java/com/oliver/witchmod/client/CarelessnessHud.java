package com.oliver.witchmod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.WitchModAttachments;

/** carelessness, client half. swaps the health bar for black hearts so you cant tell how you're doing */
@EventBusSubscriber(modid = WitchMod.MODID, value = Dist.CLIENT)
public final class CarelessnessHud {
    private static final ResourceLocation CONTAINER = ResourceLocation.withDefaultNamespace("hud/heart/container");
    private static final ResourceLocation FULL = ResourceLocation.withDefaultNamespace("hud/heart/full");

    private CarelessnessHud() {}

    @SubscribeEvent
    static void onRenderHealth(RenderGuiLayerEvent.Pre event) {
        if (!event.getName().equals(VanillaGuiLayers.PLAYER_HEALTH)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.getData(WitchModAttachments.CARELESSNESS_ACTIVE) < 0) {
            return;
        }
        // match vanilla's survival hud gate
        if (mc.gameMode == null || !mc.gameMode.canHurtPlayer()) {
            return;
        }
        event.setCanceled(true);

        GuiGraphics g = event.getGuiGraphics();
        int hearts = Math.min(100, Mth.ceil(player.getMaxHealth() / 2.0F));  // cap absurd max health
        int left = g.guiWidth() / 2 - 91;
        int top = g.guiHeight() - 39;
        for (int i = 0; i < hearts; i++) {
            int x = left + (i % 10) * 8;
            int y = top - (i / 10) * 10;
            g.blitSprite(CONTAINER, x, y, 9, 9);
            g.setColor(0F, 0F, 0F, 1F);
            g.blitSprite(FULL, x, y, 9, 9);
            g.setColor(1F, 1F, 1F, 1F);
        }
    }
}
