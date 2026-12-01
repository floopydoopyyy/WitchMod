package com.oliver.witchmod.effects.curses;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * heights get to you. the higher you climb the wobblier the camera, client side only so your actual aim doesnt change
 */
public final class CurseVertigo extends Effect {
    public CurseVertigo() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 20, () -> Items.SCAFFOLDING);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.VERTIGO_ACTIVE, 1);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.VERTIGO_ACTIVE, -1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (target.getData(WitchModAttachments.VERTIGO_ACTIVE) < 0) {
            target.setData(WitchModAttachments.VERTIGO_ACTIVE, 1);  // self heal after relog
        }
        // above the sway altitude the client's swaying, that's discovery
        if (target.getY() > Config.VERTIGO_CAMERA_START_Y.get()) {
            markDiscoveredByVictim(target);
        }
    }
}
