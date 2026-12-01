package com.oliver.witchmod.effects.blessings;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * parkour but forgiving. coyote time after walking off a ledge, and a gentle nudge toward ledges you'd just miss. both
 * client side since movement is
 */
public final class BlessingCoyote extends Effect {
    public BlessingCoyote() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.BEEF);
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.COYOTE_ACTIVE, 1);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.COYOTE_ACTIVE, -1);
    }
}
