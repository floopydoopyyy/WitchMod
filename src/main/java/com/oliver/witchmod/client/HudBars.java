package com.oliver.witchmod.client;

import net.minecraft.client.player.LocalPlayer;

import com.oliver.witchmod.data.WitchModAttachments;

/**
 * shared layout for the right-side hud bars so they stack instead of overlapping. gluttony at the bottom, then thirst
 */
final class HudBars {
    private static final int ROW0_FROM_BOTTOM = 49;
    private static final int ROW_HEIGHT = 10;

    private HudBars() {}

    static boolean gluttonyActive(LocalPlayer player) {
        return player.getData(WitchModAttachments.GLUTTONY_HUNGER) >= 0;
    }

    static boolean thirstActive(LocalPlayer player) {
        return player.getData(WitchModAttachments.THIRST) >= 0;
    }

    /** vanilla's air bar takes row 0 when it's showing */
    static boolean airVisible(LocalPlayer player) {
        return player.getAirSupply() < player.getMaxAirSupply();
    }

    static int topForRow(LocalPlayer player, int guiHeight, int row) {
        int airOffset = airVisible(player) ? ROW_HEIGHT : 0;
        return guiHeight - ROW0_FROM_BOTTOM - airOffset - row * ROW_HEIGHT;
    }

    static int gluttonyRow(LocalPlayer player) {
        return 0;
    }

    static int thirstRow(LocalPlayer player) {
        return gluttonyActive(player) ? 1 : 0;
    }
}
