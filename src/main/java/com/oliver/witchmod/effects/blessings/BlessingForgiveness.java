package com.oliver.witchmod.effects.blessings;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * hitboxes are ~40% bigger, but only for you. near misses land, both melee (the client does an enlarged pick) and
 * projectiles (they curve on). aim is overrated
 */
public final class BlessingForgiveness extends Effect {
    public BlessingForgiveness() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 28, () -> Items.NAME_TAG);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.FORGIVENESS_ACTIVE, 1);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.FORGIVENESS_ACTIVE, -1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (target.getData(WitchModAttachments.FORGIVENESS_ACTIVE) != 1) {
            target.setData(WitchModAttachments.FORGIVENESS_ACTIVE, 1);  // self heal after relog
        }
    }
}
