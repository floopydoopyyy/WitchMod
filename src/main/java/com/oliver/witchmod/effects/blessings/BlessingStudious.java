package com.oliver.witchmod.effects.blessings;

import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.EffectState;
import java.util.Map;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import java.util.UUID;

/**
 * a quick study, all xp you pick up is multiplied. done on pickup before the mending split so every xp source counts
 */
public final class BlessingStudious extends Effect {
    public BlessingStudious() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 28, () -> Items.BOOK);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    private static final Map<UUID, Long> FX_LAST = EffectState.session("studious/fx_last");

    @Override
    public void onXpPickup(ServerPlayer self, PlayerXpEvent.PickupXp event) {
        net.minecraft.world.entity.ExperienceOrb orb = event.getOrb();
        int before = orb.value;
        int boosted = (int) Math.round(before * Config.STUDIOUS_XP_MULT.get());
        if (boosted <= before) {
            return;
        }
        orb.value = boosted;
        markDiscoveredByVictim(self);
        // rate limited, a pile of orbs fires this loads of times a tick
        long now = self.serverLevel().getGameTime();
        if (now - FX_LAST.getOrDefault(self.getUUID(), Long.MIN_VALUE / 2) >= 6L) {
            FX_LAST.put(self.getUUID(), now);
            ServerLevel level = self.serverLevel();
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, self.getX(),
                    self.getY() + self.getBbHeight() * 0.6, self.getZ(), 6, 0.3, 0.4, 0.3, 0.0);
            level.playSound(null, self.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.5F, 1.6F);
        }
    }
}
