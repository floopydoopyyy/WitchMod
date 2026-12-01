package com.oliver.witchmod.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.resources.ResourceLocation;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;

/**
 * loading screen curse's fake overlay. sprite, bar, percent, scrolling tip. the state class does the timing, this just
 * draws
 */
public final class LoadingScreenOverlay implements LayeredDraw.Layer {
    private static final ResourceLocation ANIMATION =
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "textures/gui/hud/loading_animation.png");

    private static final int BAR_WIDTH = 240;
    private static final int BAR_HEIGHT = 10;

    /** not fully opaque on purpose, the world shows through a little */
    private static final int BACKGROUND = 0xDCF7F5F0;
    private static final int BAR_RIM = 0xFFA9B79A;
    private static final int BAR_BACKING = 0xFF3A3A3A;
    private static final int BAR_FILL = 0xFF92C83E;
    private static final int BAR_HIGHLIGHT = 0xFFB6E063;
    private static final int TEXT_COLOUR = 0xFF2E2E2E;
    private static final int TIP_COLOUR = 0xFF5A5A5A;
    private static final int FAINT_COLOUR = 0xFF7C7C78;
    private static final int RULE_COLOUR = 0xFFC6C3BC;
    private static final int SHADOW = 0x1E000000;

    private static final String LOADING_WORD = "Loading";

    private static final int ANIMATION_BASE = 18;
    private static final int TEXT_Y = 60;
    private static final int BAR_Y = 78;
    private static final int TIP_FROM_BOTTOM = 26;
    private static final int RULE_FROM_BOTTOM = 40;

    @Override
    public void render(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
        if (!LoadingScreenState.isActive()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int width = guiGraphics.guiWidth();
        int height = guiGraphics.guiHeight();

        guiGraphics.fill(0, 0, width, height, BACKGROUND);

        drawAnimation(guiGraphics, width, height);
        drawBarAndCaption(guiGraphics, font, width, height);
        drawFooter(guiGraphics, font, deltaTracker, width, height);
    }

    private static void drawAnimation(GuiGraphics guiGraphics, int width, int height) {
        int frameWidth = Config.LOADING_SCREEN_FRAME_WIDTH.get();
        int frameHeight = Config.LOADING_SCREEN_FRAME_HEIGHT.get();
        int frameCount = Config.LOADING_SCREEN_FRAME_COUNT.get();
        boolean vertical = Config.LOADING_SCREEN_SHEET_VERTICAL.get();
        int frame = LoadingScreenState.animationFrame();

        int sheetWidth = vertical ? frameWidth : frameWidth * frameCount;
        int sheetHeight = vertical ? frameHeight * frameCount : frameHeight;
        float u = vertical ? 0.0F : (float) frame * frameWidth;
        float v = vertical ? (float) frame * frameHeight : 0.0F;

        int base = height / 2 + ANIMATION_BASE;
        // clamp so a tall sheet cant run off the top
        int y = Math.max(2, base - frameHeight);

        drawShadow(guiGraphics, width / 2, base);
        guiGraphics.blit(ANIMATION, (width - frameWidth) / 2, y,
                u, v, frameWidth, frameHeight, sheetWidth, sheetHeight);
    }

    private static void drawShadow(GuiGraphics guiGraphics, int centreX, int baseY) {
        int[] halfWidths = {30, 38, 42, 38, 30};
        int rowHeight = 2;
        int y = baseY - (halfWidths.length * rowHeight) / 2;
        for (int halfWidth : halfWidths) {
            guiGraphics.fill(centreX - halfWidth, y, centreX + halfWidth, y + rowHeight, SHADOW);
            y += rowHeight;
        }
    }

    private static void drawBarAndCaption(GuiGraphics guiGraphics, Font font, int width, int height) {
        // cycles the dots so it never looks frozen, even mid-stutter
        String caption = LOADING_WORD + ".".repeat(LoadingScreenState.loadingDots());
        int captionX = (width - font.width(LOADING_WORD + "...")) / 2;
        guiGraphics.drawString(font, caption, captionX, height / 2 + TEXT_Y, TEXT_COLOUR, false);

        int barWidth = Math.min(BAR_WIDTH, width - 32);
        int x = (width - barWidth) / 2;
        int y = height / 2 + BAR_Y;

        guiGraphics.fill(x - 2, y - 2, x + barWidth + 2, y + BAR_HEIGHT + 2, BAR_RIM);
        guiGraphics.fill(x, y, x + barWidth, y + BAR_HEIGHT, BAR_BACKING);

        float progress = Math.max(0.0F, Math.min(1.0F, LoadingScreenState.progress()));
        int filled = Math.round(barWidth * progress);
        if (filled > 0) {
            guiGraphics.fill(x, y, x + filled, y + BAR_HEIGHT, BAR_FILL);
            guiGraphics.fill(x, y, x + filled, y + 1, BAR_HIGHLIGHT);
        }

        // a live percent, makes the stutter way funnier
        String percent = Math.round(progress * 100.0F) + "%";
        guiGraphics.drawString(font, percent, x + barWidth + 8,
                y + (BAR_HEIGHT - font.lineHeight) / 2 + 1, FAINT_COLOUR, false);
    }

    private static void drawFooter(GuiGraphics guiGraphics, Font font, DeltaTracker deltaTracker,
                                   int width, int height) {
        int margin = Math.max(16, width / 8);
        int ruleY = height - RULE_FROM_BOTTOM;
        guiGraphics.fill(margin, ruleY, width - margin, ruleY + 1, RULE_COLOUR);

        drawScrollingTip(guiGraphics, font, deltaTracker, width, height);
    }

    private static void drawScrollingTip(GuiGraphics guiGraphics, Font font, DeltaTracker deltaTracker,
                                         int width, int height) {
        String tip = LoadingScreenState.currentTip();
        if (tip.isEmpty()) {
            return;
        }
        int textWidth = font.width(tip);

        float scroll = LoadingScreenState.tipScroll();
        if (Float.isNaN(scroll)) {
            scroll = width;
        }
        scroll -= (float) (Config.LOADING_SCREEN_TIP_SCROLL_SPEED.get() * deltaTracker.getGameTimeDeltaTicks());
        if (scroll < -textWidth) {
            LoadingScreenState.nextTip();
            scroll = width;
        }
        LoadingScreenState.setTipScroll(scroll);

        int y = height - TIP_FROM_BOTTOM;
        guiGraphics.enableScissor(0, y - 2, width, y + font.lineHeight + 2);
        guiGraphics.drawString(font, tip, (int) scroll, y, TIP_COLOUR, false);
        guiGraphics.disableScissor();
    }
}
