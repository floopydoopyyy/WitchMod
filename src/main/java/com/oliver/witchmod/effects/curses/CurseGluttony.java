package com.oliver.witchmod.effects.curses;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.blessings.puppeteer.Puppets;

/**
 * always hungry, and it shows. you're drawn wider and have a second hunger row, but both rows are one big 40 point bar.
 * vanilla's half is held just under full while there's reserve, so vanilla keeps draining it and we top it back up from
 * the reserve
 */
public final class CurseGluttony extends Effect {
    public static final int EXTRA_MAX = 20;
    private static final int VANILLA_MAX = 20;
    /** one point short on purpose so vanilla keeps eating and draining */
    private static final int VANILLA_HOLD = VANILLA_MAX - 1;

    private static final ResourceLocation SCALE_MODIFIER_ID = EffectUtil.modifierId("curse_gluttony_scale");

    public CurseGluttony() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 25, () -> Items.CAKE);
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.GLUTTONY_HUNGER, EXTRA_MAX);
        EffectUtil.addModifier(target, Attributes.SCALE, SCALE_MODIFIER_ID,
                Config.GLUTTONY_MODEL_SCALE_BONUS.get(), AttributeModifier.Operation.ADD_VALUE);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.GLUTTONY_HUNGER, -1);
        EffectUtil.removeModifier(target, Attributes.SCALE, SCALE_MODIFIER_ID);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        int extra = target.getData(WitchModAttachments.GLUTTONY_HUNGER);
        if (extra < 0) {
            extra = EXTRA_MAX;  // self heal (relog, onapply doesnt rerun)
        }
        // transient scale modifier, a reload drops it
        AttributeInstance scale = target.getAttribute(Attributes.SCALE);
        if (scale != null && Puppets.isPuppet(target)) {
            scale.removeModifier(SCALE_MODIFIER_ID);  // a puppet keeps the mob's size, the reserve still works
        } else if (scale != null && !scale.hasModifier(SCALE_MODIFIER_ID)) {
            scale.addOrUpdateTransientModifier(new AttributeModifier(SCALE_MODIFIER_ID,
                    Config.GLUTTONY_MODEL_SCALE_BONUS.get(), AttributeModifier.Operation.ADD_VALUE));
        }

        // the combined bar: keep vanilla's half held while there's reserve
        FoodData food = target.getFoodData();
        int level = food.getFoodLevel();
        if (level > VANILLA_HOLD && extra < EXTRA_MAX) {
            int push = Math.min(level - VANILLA_HOLD, EXTRA_MAX - extra);
            food.setFoodLevel(level - push);
            extra += push;
        } else if (level < VANILLA_HOLD && extra > 0) {
            int pull = Math.min(VANILLA_HOLD - level, extra);
            food.setFoodLevel(level + pull);
            extra -= pull;
        }
        target.setData(WitchModAttachments.GLUTTONY_HUNGER, extra);

        // the sprint cutoff is client side, sprinting's decided there
    }

    public static int combined(ServerPlayer player) {
        int extra = Math.max(0, player.getData(WitchModAttachments.GLUTTONY_HUNGER));
        return player.getFoodData().getFoodLevel() + extra;
    }

    public static void feed(ServerPlayer player, int overflow) {
        int extra = player.getData(WitchModAttachments.GLUTTONY_HUNGER);
        if (extra < 0 || overflow <= 0) {
            return;
        }
        player.setData(WitchModAttachments.GLUTTONY_HUNGER, Math.min(EXTRA_MAX, extra + overflow));
    }
}
