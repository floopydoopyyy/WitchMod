package com.oliver.witchmod.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.player.LocalPlayer;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * siren's call's magenta mind control tint. ramps up as the sea takes over and fades during the grace period so it's
 * clear before the longing comes back
 */
public final class SirenShaderOverlay implements LayeredDraw.Layer {
    private static final int MAGENTA = 0xC81E8C;

    @Override
    public void render(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        float strength = player.getData(WitchModAttachments.SIREN_SHADER);
        if (strength <= 0.0F) {
            return;
        }

        float maxAlpha = Config.SIREN_SHADER_MAX_ALPHA.get().floatValue();
        // client pref scales or mutes it
        int alpha = Math.round(Math.min(1.0F, strength) * maxAlpha
                * (float) com.oliver.witchmod.ClientConfig.screenShaderIntensity() * 255.0F);
        if (alpha <= 0) {
            return;
        }

        int width = guiGraphics.guiWidth();
        int height = guiGraphics.guiHeight();

        guiGraphics.fill(0, 0, width, height, (alpha << 24) | MAGENTA);

        // heavier at the edges, the sea pressing in
        int edgeAlpha = Math.min(255, alpha + alpha / 2);
        int band = Math.max(24, width / 8);
        guiGraphics.fillGradient(0, 0, band, height, (edgeAlpha << 24) | MAGENTA, 0x00000000 | MAGENTA);
        guiGraphics.fillGradient(width - band, 0, width, height, 0x00000000 | MAGENTA, (edgeAlpha << 24) | MAGENTA);
    }
}
