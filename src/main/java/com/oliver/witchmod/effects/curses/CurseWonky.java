package com.oliver.witchmod.effects.curses;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * you cant walk in a straight line anymore. a subtle sideways wander while moving, more when sprinting. quietly
 * disorienting rather than an obvious shove. client side
 */
public final class CurseWonky extends Effect {
    public CurseWonky() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 15, () -> Items.FEATHER);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.WONKY_ACTIVE, 1);
        markDiscoveredByVictim(target);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.WONKY_ACTIVE, -1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (target.getData(WitchModAttachments.WONKY_ACTIVE) < 0) {
            target.setData(WitchModAttachments.WONKY_ACTIVE, 1);  // self heal after relog
        }
    }
}
