package com.oliver.witchmod.effects.curses;

import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import com.oliver.witchmod.data.EffectManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * the hidden infectious state from the slime ball modifier, never cast directly. while you have it your effects are a
 * hot potato: hit another player and all of them (this included) jump onto them
 */
public final class CurseInfectious extends Effect {
    public CurseInfectious() {
        super(EffectCategory.CURSE, EffectCostTier.MODERATE, 30, () -> Items.SLIME_BALL);
    }

    @Override
    public boolean selectable() {
        return false;
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;  // never actually marked, it's hidden
    }

    @Override
    public void onAttack(ServerPlayer self, Entity target, AttackEntityEvent event) {
        if (!(target instanceof ServerPlayer victim) || victim == self) {
            return;
        }
        for (var entry : EffectManager.activeSnapshot(self).entrySet()) {
            EffectManager.holderOf(entry.getKey())
                    .ifPresent(h -> EffectManager.applyExact(victim, h, entry.getValue(), self));
        }
        EffectManager.removeAll(self, null);  // passed the potato, nothing left on you
        splat(victim);
    }

    static void splat(ServerPlayer victim) {
        victim.level().playSound(null, victim.blockPosition(), SoundEvents.SLIME_ATTACK, SoundSource.PLAYERS, 0.7F, 1.0F);
        victim.serverLevel().sendParticles(ParticleTypes.ITEM_SLIME,
                victim.getX(), victim.getY() + 1.0, victim.getZ(), 16, 0.3, 0.6, 0.3, 0.0);
    }
}
