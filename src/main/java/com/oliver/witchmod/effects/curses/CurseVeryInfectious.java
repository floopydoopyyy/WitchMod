package com.oliver.witchmod.effects.curses;

import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import com.oliver.witchmod.effects.Curses;
import com.oliver.witchmod.data.EffectManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * the hidden very infectious state from the slime block modifier. hitting someone copies all your other effects onto
 * them for ~10s, you keep yours. a short sharing window
 */
public final class CurseVeryInfectious extends Effect {
    public CurseVeryInfectious() {
        super(EffectCategory.CURSE, EffectCostTier.MAJOR, 40, () -> Items.SLIME_BLOCK);
    }

    @Override
    public boolean selectable() {
        return false;
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    private static final int SPREAD_TICKS = 200;

    @Override
    public void onAttack(ServerPlayer self, Entity target, AttackEntityEvent event) {
        if (!(target instanceof ServerPlayer victim) || victim == self
                || EffectManager.isActive(self, Curses.INFECTIOUS)) {
            return;  // plain infectious takes the hit instead
        }
        ResourceLocation ownId = Curses.VERY_INFECTIOUS.getId();
        for (var entry : EffectManager.activeSnapshot(self).entrySet()) {
            if (!entry.getKey().equals(ownId)) {  // dont self propagate
                EffectManager.holderOf(entry.getKey())
                        .ifPresent(h -> EffectManager.applyExact(victim, h, SPREAD_TICKS, self));
            }
        }
        CurseInfectious.splat(victim);
    }
}
