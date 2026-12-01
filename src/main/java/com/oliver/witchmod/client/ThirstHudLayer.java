package com.oliver.witchmod.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.data.WitchModMobEffects;

/** the thirst bar, a row of droplets copied off vanilla's hunger row so it looks like it belongs */
public final class ThirstHudLayer implements LayeredDraw.Layer {
    private static final int ICONS = 10;
    private static final int ICON_SPACING = 8;
    private static final int ICON_SIZE = 9;

    private static final ResourceLocation FULL = hud("thirst_full");
    private static final ResourceLocation HALF = hud("thirst_half");
    private static final ResourceLocation EMPTY = hud("thirst_empty");
    private static final ResourceLocation FULL_DRY = hud("thirst_full_dehydration");
    private static final ResourceLocation HALF_DRY = hud("thirst_half_dehydration");
    private static final ResourceLocation EMPTY_DRY = hud("thirst_empty_dehydration");

    private static ResourceLocation hud(String name) {
        return ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "textures/gui/hud/" + name + ".png");
    }

    @Override
    public void render(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        // matches vanilla's survival hud gate
        if (mc.options.hideGui || mc.player == null || mc.gameMode == null || !mc.gameMode.canHurtPlayer()) {
            return;
        }
        LocalPlayer player = mc.player;
        int thirst = player.getData(WitchModAttachments.THIRST);
        if (thirst < 0) {
            return;
        }

        boolean dry = player.hasEffect(WitchModMobEffects.DEHYDRATION);
        ResourceLocation full = dry ? FULL_DRY : FULL;
        ResourceLocation half = dry ? HALF_DRY : HALF;
        ResourceLocation empty = dry ? EMPTY_DRY : EMPTY;

        int max = Config.THIRST_MAX.get();
        int right = guiGraphics.guiWidth() / 2 + 91;
        int top = HudBars.topForRow(player, guiGraphics.guiHeight(), HudBars.thirstRow(player));

        // vanilla jitters hunger when starving, here dehydration does it
        RandomSource jitter = player.getRandom();

        for (int i = 0; i < ICONS; i++) {
            int x = right - i * ICON_SPACING - ICON_SIZE;
            int y = top;
            if (dry && jitter.nextFloat() < 0.08F) {
                y += jitter.nextInt(3) - 1;
            }
            int pointsHere = Math.max(0, Math.min(2, thirst - i * (max / ICONS)));

            guiGraphics.blit(empty, x, y, 0, 0, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
            if (pointsHere >= 2) {
                guiGraphics.blit(full, x, y, 0, 0, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
            } else if (pointsHere == 1) {
                guiGraphics.blit(half, x, y, 0, 0, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
            }
        }
    }
}
