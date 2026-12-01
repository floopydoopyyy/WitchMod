package com.oliver.witchmod.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.player.LocalPlayer;

import com.oliver.witchmod.data.WitchModAttachments;

/** flight's energy bar, a slim yellow bar above the xp bar */
public final class FlightBarLayer implements LayeredDraw.Layer {
    private static final int WIDTH = 182;
    private static final int HEIGHT = 3;
    private static final int BACK = 0xC0202018;
    private static final int FILL = 0xFFFFE24D;
    private static final int GLOW = 0xFFFFF7B0;
    private static final int FILL_LOCKED = 0xFF6A6A66;
    private static final int GLOW_LOCKED = 0xFF8A8A86;

    @Override
    public void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui || mc.gameMode == null || !mc.gameMode.canHurtPlayer()) {
            return;
        }
        int active = player.getData(WitchModAttachments.FLIGHT_ACTIVE);
        if (active < 1 || FlightClient.barHidden()) {
            return;  // not active, or auto-hidden at full charge
        }
        boolean depleted = active == 2;
        float energy = Math.max(0.0F, Math.min(1.0F, player.getData(WitchModAttachments.FLIGHT_ENERGY)));

        int left = (g.guiWidth() - WIDTH) / 2;
        int y = g.guiHeight() - 55;  // well above the hunger row so they never clip

        g.fill(left - 1, y - 1, left + WIDTH + 1, y + HEIGHT + 1, BACK);
        int fillW = Math.round(WIDTH * energy);
        if (fillW > 0) {
            g.fill(left, y, left + fillW, y + HEIGHT, depleted ? FILL_LOCKED : FILL);
            int glowStart = Math.max(left, left + fillW - 3);
            g.fill(glowStart, y, left + fillW, y + HEIGHT, depleted ? GLOW_LOCKED : GLOW);
        }
    }
}
