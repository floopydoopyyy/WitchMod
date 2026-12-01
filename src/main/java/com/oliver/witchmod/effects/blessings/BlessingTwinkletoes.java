package com.oliver.witchmod.effects.blessings;

import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;

/** light on your feet, no fall damage at all */
public final class BlessingTwinkletoes extends Effect {
    public BlessingTwinkletoes() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.HAY_BLOCK);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    /** discovery only fires if it actually would've hurt */
    @Override
    public void onFall(ServerPlayer self, LivingFallEvent event) {
        boolean wouldHaveHurt = event.getDistance() > 3.0F && event.getDamageMultiplier() > 0.0F;
        event.setDamageMultiplier(0.0F);
        if (wouldHaveHurt) {
            markDiscoveredByVictim(self);
            int count = (int) Math.min(24, 6 + event.getDistance());
            self.serverLevel().sendParticles(ParticleTypes.CLOUD, self.getX(), self.getY() + 0.05, self.getZ(),
                    count, 0.28, 0.02, 0.28, 0.02);
        }
    }
}
