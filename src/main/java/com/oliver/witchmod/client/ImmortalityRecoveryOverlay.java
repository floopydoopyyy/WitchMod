package com.oliver.witchmod.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

import com.oliver.witchmod.data.WitchModAttachments;

/**
 * immortality's rebuild screen, a gold wash going white as you put yourself back together. all off synced ticks,
 * nothing per frame from the server
 */
public final class ImmortalityRecoveryOverlay implements LayeredDraw.Layer {
    private static final int GOLD = 0xFFC833;
    private static final int WHITE = 0xFFFFF2;

    @Override
    public void render(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        long end = player.getData(WitchModAttachments.IMMORTALITY_RECOVERY_END);
        long start = player.getData(WitchModAttachments.IMMORTALITY_RECOVERY_START);
        long now = mc.level.getGameTime();
        if (end <= 0L || now >= end) {
            return;
        }

        float progress = end <= start ? 1.0F : (float) (now - start) / (float) (end - start);
        progress = Mth.clamp(progress, 0.0F, 1.0F);

        int colour = lerpColour(GOLD, WHITE, progress);

        float pulse = 0.8F + 0.2F * (float) Math.sin((now + deltaTracker.getGameTimeDeltaPartialTick(false)) * 0.25);
        float fadeOut = progress > 0.8F ? (1.0F - progress) / 0.2F : 1.0F;
        int alpha = Math.round(0.34F * pulse * fadeOut * 255.0F);
        if (alpha <= 0) {
            return;
        }

        int width = guiGraphics.guiWidth();
        int height = guiGraphics.guiHeight();

        // one even wash, the old vignette bands looked like stripes
        guiGraphics.fill(0, 0, width, height, (alpha << 24) | colour);
    }

    private static int lerpColour(int from, int to, float t) {
        int fr = (from >> 16) & 0xFF, fg = (from >> 8) & 0xFF, fb = from & 0xFF;
        int tr = (to >> 16) & 0xFF, tg = (to >> 8) & 0xFF, tb = to & 0xFF;
        int r = Math.round(Mth.lerp(t, fr, tr));
        int g = Math.round(Mth.lerp(t, fg, tg));
        int b = Math.round(Mth.lerp(t, fb, tb));
        return (r << 16) | (g << 8) | b;
    }
}
