package com.oliver.witchmod.effects.blessings;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.effects.Blessings;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import net.minecraft.world.damagesource.DamageTypes;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * you breathe anywhere, underwater and buried in blocks. tops your air up every tick and cancels suffocation, no water
 * breathing effect needed
 */
public final class BlessingIronLung extends Effect {
    public BlessingIronLung() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.KELP);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        // runs after vanilla's already taken air this tick, so resetting it here means it never drops
        if (target.getAirSupply() < target.getMaxAirSupply()) {
            target.setAirSupply(target.getMaxAirSupply());
            Blessings.IRON_LUNG.get().markDiscoveredByVictim(target);
        }
    }

    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        if (event.getSource().is(DamageTypes.IN_WALL) || event.getSource().is(DamageTypes.DROWN)) {
            event.setCanceled(true);
            markDiscoveredByVictim(self);
        }
    }
}
