package com.oliver.witchmod.effects.curses;

import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.Config;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.minecraft.server.level.ServerPlayer;

/** you're a pushover. knockback on you is multiplied, stacking on top of enchants */
public final class CurseLightweight extends Effect {
    public CurseLightweight() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 20, () -> Items.SNOWBALL);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    /** after vanilla and enchants set the base, so it amplifies whatever would've happened */
    @Override
    public void onKnockback(ServerPlayer self, LivingKnockBackEvent event) {
        event.setStrength(event.getStrength() * Config.LIGHTWEIGHT_KNOCKBACK_MULT.get().floatValue());
        markDiscoveredByVictim(self);
    }
}
