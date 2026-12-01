package com.oliver.witchmod.effects.blessings;

import org.joml.Vector3f;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import net.minecraft.world.damagesource.DamageTypes;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import com.oliver.witchmod.synergy.Synergies;

/**
 * a hide like an armadillo's. any single hit at or under about a heart just bounces off, with a little feedback so you
 * know
 */
public final class BlessingThickSkinned extends Effect {
    private static final DustParticleOptions SCUTE = new DustParticleOptions(new Vector3f(0.72F, 0.53F, 0.32F), 1.1F);

    public BlessingThickSkinned() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.ARMADILLO_SCUTE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    public static void neutralise(ServerPlayer player) {
        player.setData(WitchModAttachments.THICK_SKINNED_SHAKE_END,
                player.serverLevel().getGameTime() + Config.THICKSKIN_SHAKE_TICKS.get());

        ServerLevel level = player.serverLevel();
        Vec3 c = player.position();
        double y = c.y + player.getBbHeight() * 0.6;
        level.sendParticles(ParticleTypes.CRIT, c.x, y, c.z, 12, 0.35, 0.4, 0.35, 0.25);
        level.sendParticles(SCUTE, c.x, y, c.z, 14, 0.4, 0.5, 0.4, 0.02);
        level.playSound(null, player.blockPosition(), SoundEvents.SHIELD_BLOCK,
                SoundSource.PLAYERS, 0.5F, 1.2F);
    }

    /** drowning deliberately isn't blocked, you'd never die */
    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        // layered hide synergy with tank, floor goes up a point
        double floor = Config.THICKSKIN_DAMAGE_FLOOR.get()
                + (Synergies.LAYERED_HIDE.activeFor(self) ? Config.LAYERED_HIDE_FLOOR_BONUS.get() : 0.0);
        if (event.getAmount() <= floor && !event.getSource().is(DamageTypes.DROWN)) {
            event.setCanceled(true);
            neutralise(self);
            markDiscoveredByVictim(self);
        }
    }
}
