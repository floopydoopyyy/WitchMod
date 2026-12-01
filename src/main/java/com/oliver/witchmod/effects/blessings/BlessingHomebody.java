package com.oliver.witchmod.effects.blessings;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;

/** there's no place like home. near your spawn point you get regen and haste, wander off and it fades */
public final class BlessingHomebody extends Effect {
    public BlessingHomebody() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.RED_BED);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        BlockPos home = homeIn(target);
        if (home == null) {
            return;
        }
        double r = Config.HOMEBODY_RADIUS.get();
        if (target.distanceToSqr(home.getX() + 0.5, home.getY() + 0.5, home.getZ() + 0.5) > r * r) {
            return;
        }
        // refreshed each tick, short and ambient so the hud isnt full of swirls
        int amp = Config.HOMEBODY_REGEN_AMPLIFIER.get();
        target.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 40, amp, true, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 40, Config.HOMEBODY_HASTE_AMPLIFIER.get(), true, false, true));
        markDiscoveredByVictim(target);
    }

    /** your spawn in this dimension, or the shared world spawn */
    private static BlockPos homeIn(ServerPlayer target) {
        BlockPos respawn = target.getRespawnPosition();
        if (respawn != null && target.getRespawnDimension() == target.level().dimension()) {
            return respawn;
        }
        if (target.level().dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            return target.serverLevel().getSharedSpawnPos();
        }
        return null;
    }
}
