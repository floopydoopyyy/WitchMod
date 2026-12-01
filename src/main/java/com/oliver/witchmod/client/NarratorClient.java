package com.oliver.witchmod.client;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import com.oliver.witchmod.WitchMod;

/**
 * speaks narrator lines through minecraft's own bundled tts (the accessibility narrator's library). an in-process call,
 * not a shelled out process, so it's the safe route
 */
public final class NarratorClient {
    private NarratorClient() {}

    private static Component subtitle;
    private static int subtitleTicksLeft;

    public static void speak(String text, String callout, int subtitleTicks) {
        Minecraft mc = Minecraft.getInstance();
        // the subtitle's the spoken line, unless this isn't windows and the line rolled something only windows can say
        boolean nonWindows = Util.getPlatform() != Util.OS.WINDOWS;
        String shown = (nonWindows && callout != null && !callout.isEmpty()) ? callout : text;
        if (mc.player != null && shown != null && !shown.isEmpty()) {
            subtitle = Component.literal(shown);
            subtitleTicksLeft = Math.max(subtitleTicks, 1);
            mc.gui.setOverlayMessage(subtitle, false);
        }
        if (text == null || text.isEmpty()) {
            return;
        }
        try {
            com.mojang.text2speech.Narrator narrator = com.mojang.text2speech.Narrator.getNarrator();
            if (narrator != null && narrator.active()) {
                narrator.clear();
                narrator.say(text, true);
            }
        } catch (Throwable t) {
            // no tts here, it just goes quiet
            WitchMod.LOGGER.debug("[Narrator] TTS unavailable: {}", t.toString());
        }
    }

    public static void tickSubtitle(Minecraft mc) {
        if (subtitleTicksLeft <= 0 || mc.player == null || subtitle == null) {
            return;
        }
        subtitleTicksLeft--;
        if (subtitleTicksLeft <= 0) {
            mc.gui.setOverlayMessage(Component.empty(), false);
            subtitle = null;
        } else {
            mc.gui.setOverlayMessage(subtitle, false);  // re-assert so it stays opaque, no vanilla fade
        }
    }
}
