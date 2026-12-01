package com.oliver.witchmod.effects.blessings;

import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import com.oliver.witchmod.effects.ProjectileBlessingHandler;
import net.minecraft.server.level.ServerPlayer;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * a dead eye. everything you shoot homes on whoever you were aiming at, picked by a cone raycast the moment you fire.
 * arrows, bolts and, for fun, fireworks
 */
public final class BlessingHawkGuy extends Effect {
    public BlessingHawkGuy() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 42, () -> Items.TARGET);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onProjectileLaunched(ServerPlayer self, Projectile projectile) {
        LivingEntity target = ProjectileBlessingHandler.acquireTarget(self.serverLevel(), self);
        if (target != null) {
            projectile.setData(WitchModAttachments.HAWKGUY_TARGET, target.getId());
            markDiscoveredByVictim(self);
        }
    }
}
