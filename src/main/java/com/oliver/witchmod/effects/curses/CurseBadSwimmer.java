package com.oliver.witchmod.effects.curses;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * you never learned to swim. you sink straight to the bottom of any liquid and walk along it, cant kick back up, still
 * cant breathe. done with gravity and step height modifiers toggled while you're wet
 */
public final class CurseBadSwimmer extends Effect {
    private static final ResourceLocation GRAVITY_MODIFIER_ID = EffectUtil.modifierId("curse_bad_swimmer_gravity");
    private static final ResourceLocation WATER_MODIFIER_ID = EffectUtil.modifierId("curse_bad_swimmer_water");
    private static final ResourceLocation STEP_MODIFIER_ID = EffectUtil.modifierId("curse_bad_swimmer_step");

    public CurseBadSwimmer() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 20, () -> Items.COPPER_INGOT);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.BAD_SWIMMER_ACTIVE, 1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (target.getData(WitchModAttachments.BAD_SWIMMER_ACTIVE) < 0) {
            target.setData(WitchModAttachments.BAD_SWIMMER_ACTIVE, 1);  // self heal after relog
        }
        if (target.isInWater() || target.isInLava()) {
            sinkLikeAStone(target);
            markDiscoveredByVictim(target);
        } else {
            restoreNormalPhysics(target);
        }
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.BAD_SWIMMER_ACTIVE, -1);
        restoreNormalPhysics(target);
    }

    private static void sinkLikeAStone(ServerPlayer target) {
        AttributeInstance gravity = target.getAttribute(Attributes.GRAVITY);
        if (gravity != null && !gravity.hasModifier(GRAVITY_MODIFIER_ID)) {
            gravity.addOrUpdateTransientModifier(new AttributeModifier(GRAVITY_MODIFIER_ID,
                    Config.BAD_SWIMMER_GRAVITY_MULTIPLIER.get() - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        AttributeInstance water = target.getAttribute(Attributes.WATER_MOVEMENT_EFFICIENCY);
        if (water != null && !water.hasModifier(WATER_MODIFIER_ID)) {
            water.addOrUpdateTransientModifier(new AttributeModifier(WATER_MODIFIER_ID,
                    Config.BAD_SWIMMER_WATER_EFFICIENCY.get(), AttributeModifier.Operation.ADD_VALUE));
        }
        // extra step height so you can walk up a block on the bottom. step height, not a weaker gravity, or you'd float
        AttributeInstance step = target.getAttribute(Attributes.STEP_HEIGHT);
        if (step != null && !step.hasModifier(STEP_MODIFIER_ID)) {
            step.addOrUpdateTransientModifier(new AttributeModifier(STEP_MODIFIER_ID,
                    Config.BAD_SWIMMER_STEP_BONUS.get(), AttributeModifier.Operation.ADD_VALUE));
        }
    }

    /** out of liquid these have to come off or normal falling would be brutal */
    private static void restoreNormalPhysics(ServerPlayer target) {
        AttributeInstance gravity = target.getAttribute(Attributes.GRAVITY);
        if (gravity != null && gravity.hasModifier(GRAVITY_MODIFIER_ID)) {
            gravity.removeModifier(GRAVITY_MODIFIER_ID);
        }
        AttributeInstance water = target.getAttribute(Attributes.WATER_MOVEMENT_EFFICIENCY);
        if (water != null && water.hasModifier(WATER_MODIFIER_ID)) {
            water.removeModifier(WATER_MODIFIER_ID);
        }
        AttributeInstance step = target.getAttribute(Attributes.STEP_HEIGHT);
        if (step != null && step.hasModifier(STEP_MODIFIER_ID)) {
            step.removeModifier(STEP_MODIFIER_ID);
        }
    }
}
