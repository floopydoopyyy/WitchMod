package com.oliver.witchmod.effects.curses;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;

/** you cant walk forward. everything else works, w just does nothing. client side since movement is */
public final class CurseMoonwalker extends Effect {
    public CurseMoonwalker() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 20, () -> Items.END_STONE);
    }

    // discovered on apply, it's client only so the server cant tell when it bites

    @Override
    public float durationMultiplier() {
        return 0.5F;  // half duration, it's that detrimental
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.MOONWALKER_ACTIVE, 1);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.MOONWALKER_ACTIVE, -1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (target.getData(WitchModAttachments.MOONWALKER_ACTIVE) < 0) {
            target.setData(WitchModAttachments.MOONWALKER_ACTIVE, 1);  // self heal after relog
        }
    }
}
