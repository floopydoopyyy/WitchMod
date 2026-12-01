package com.oliver.witchmod.effects.curses;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * every heart is drawn as the same black heart so you cant tell what health you're on. purely client side, the real
 * health's untouched
 */
public final class CurseCarelessness extends Effect {
    public CurseCarelessness() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 20, () -> Items.BLACK_WOOL);
    }

    // discovered on apply, the black hearts are pretty obvious

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.CARELESSNESS_ACTIVE, 1);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.CARELESSNESS_ACTIVE, -1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (target.getData(WitchModAttachments.CARELESSNESS_ACTIVE) < 0) {
            target.setData(WitchModAttachments.CARELESSNESS_ACTIVE, 1);  // self heal after relog
        }
    }
}
