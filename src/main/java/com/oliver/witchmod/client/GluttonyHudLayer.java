package com.oliver.witchmod.client;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

import com.oliver.witchmod.data.WitchModAttachments;

/**
 * gluttony draws both hunger rows itself, vanilla's bar is cancelled while it's on. vanilla caps at 20 so faking a
 * second row on top of it never lines up
 */
public final class GluttonyHudLayer implements LayeredDraw.Layer {
    private static final int ICONS = 10;
    private static final int ROW_MAX = ICONS * 2;
    private static final int VANILLA_ROW_FROM_BOTTOM = 39;

    private static final ResourceLocation FOOD_EMPTY = ResourceLocation.withDefaultNamespace("hud/food_empty");
    private static final ResourceLocation FOOD_HALF = ResourceLocation.withDefaultNamespace("hud/food_half");
    private static final ResourceLocation FOOD_FULL = ResourceLocation.withDefaultNamespace("hud/food_full");
    private static final ResourceLocation FOOD_EMPTY_HUNGER = ResourceLocation.withDefaultNamespace("hud/food_empty_hunger");
    private static final ResourceLocation FOOD_HALF_HUNGER = ResourceLocation.withDefaultNamespace("hud/food_half_hunger");
    private static final ResourceLocation FOOD_FULL_HUNGER = ResourceLocation.withDefaultNamespace("hud/food_full_hunger");

    /** mirrors vanilla's visibility rules */
    public static boolean shouldDrawCombinedBars(Minecraft mc) {
        if (mc.options.hideGui || mc.player == null || mc.gameMode == null || !mc.gameMode.canHurtPlayer()) {
            return false;
        }
        if (mc.player.getVehicle() instanceof LivingEntity) {
            return false;
        }
        return mc.player.getData(WitchModAttachments.GLUTTONY_HUNGER) >= 0;
    }

    @Override
    public void render(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (!shouldDrawCombinedBars(mc)) {
            return;
        }
        LocalPlayer player = mc.player;
        int extra = Math.max(0, player.getData(WitchModAttachments.GLUTTONY_HUNGER));
        int combined = player.getFoodData().getFoodLevel() + extra;

        // lower row fills first, the top one's the overflow
        int lower = Math.min(ROW_MAX, combined);
        int upper = Math.max(0, combined - ROW_MAX);

        int right = guiGraphics.guiWidth() / 2 + 91;
        int lowerTop = guiGraphics.guiHeight() - VANILLA_ROW_FROM_BOTTOM;
        int upperTop = HudBars.topForRow(player, guiGraphics.guiHeight(), HudBars.gluttonyRow(player));

        RenderSystem.enableBlend();
        drawRow(guiGraphics, player, right, lowerTop, lower);
        drawRow(guiGraphics, player, right, upperTop, upper);
        RenderSystem.disableBlend();
    }

    /** matches vanilla's sprite swap and jitter */
    private static void drawRow(GuiGraphics guiGraphics, LocalPlayer player, int right, int top, int value) {
        boolean hungerEffect = player.hasEffect(MobEffects.HUNGER);
        ResourceLocation empty = hungerEffect ? FOOD_EMPTY_HUNGER : FOOD_EMPTY;
        ResourceLocation half = hungerEffect ? FOOD_HALF_HUNGER : FOOD_HALF;
        ResourceLocation full = hungerEffect ? FOOD_FULL_HUNGER : FOOD_FULL;
        boolean jitter = player.getFoodData().getSaturationLevel() <= 0.0F;

        for (int j = 0; j < ICONS; j++) {
            int x = right - j * 8 - 9;
            int y = top;
            if (jitter && player.tickCount % (value * 3 + 1) == 0) {
                y = top + (player.getRandom().nextInt(3) - 1);
            }
            guiGraphics.blitSprite(empty, x, y, 9, 9);
            if (j * 2 + 1 < value) {
                guiGraphics.blitSprite(full, x, y, 9, 9);
            } else if (j * 2 + 1 == value) {
                guiGraphics.blitSprite(half, x, y, 9, 9);
            }
        }
    }
}
