package com.oliver.witchmod.effects.curses;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * a cartoon fat trumpet scores your every step. plays while you move, stops when you stop, a bit faster sprinting, and
 * goes silent if you crouch. that's the counterplay, sneak everywhere forever
 */
public final class CurseTrumpet extends Effect {
    public CurseTrumpet() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 15, () -> Items.COOKIE);
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.TRUMPET_ACTIVE, 1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        // self heal across a relog
        if (target.getData(WitchModAttachments.TRUMPET_ACTIVE) != 1) {
            target.setData(WitchModAttachments.TRUMPET_ACTIVE, 1);
        }
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.TRUMPET_ACTIVE, -1);
    }
}
