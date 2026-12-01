package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModDamageTypes;
import com.oliver.witchmod.data.EffectState;

/**
 * the walls are too close. being indoors with no sky above you slowly hurts. the gentler mirror of basement dweller, no
 * hat mitigation, and night counts since it's the roof that's the problem
 */
public final class CurseClaustrophobia extends Effect {
    /** victim -> {ramp origin, next bite tick} */
    private static final Map<UUID, long[]> STATE = EffectState.session("claustrophobia/state");

    public CurseClaustrophobia() {
        super(EffectCategory.CURSE, EffectCostTier.MODERATE, 30, () -> Items.DEEPSLATE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onRemove(ServerPlayer target) {
        STATE.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        ServerLevel level = target.serverLevel();
        UUID id = target.getUUID();

        boolean boxedIn = !level.canSeeSky(target.blockPosition());
        if (!boxedIn) {
            STATE.remove(id);  // open air or night sky is fine, stepping out resets the ramp
            return;
        }

        long now = level.getGameTime();
        boolean both = EnvBurn.bothActive(target);
        long[] s = STATE.get(id);
        if (s == null) {
            long rampOrigin = now + EnvBurn.graceTicks(both);
            long first = rampOrigin + EnvBurn.interval(0, Config.CLAUSTRO_START_INTERVAL.get(),
                    Config.CLAUSTRO_END_INTERVAL.get(), Config.CLAUSTRO_RAMP_TICKS.get(), both);
            s = new long[]{rampOrigin, first};
            STATE.put(id, s);
            // a one-off puff, not a constant stream
            level.sendParticles(ParticleTypes.ASH, target.getX(), target.getY() + 1.0, target.getZ(), 12, 0.4, 0.5, 0.4, 0.01);
            level.sendParticles(ParticleTypes.SMOKE, target.getX(), target.getY() + 0.5, target.getZ(), 4, 0.3, 0.3, 0.3, 0.0);
        }

        if (now < s[1]) {
            return;
        }
        long interval = EnvBurn.interval(now - s[0], Config.CLAUSTRO_START_INTERVAL.get(),
                Config.CLAUSTRO_END_INTERVAL.get(), Config.CLAUSTRO_RAMP_TICKS.get(), both);
        s[1] = now + interval;

        double damage = Config.CLAUSTRO_DAMAGE.get();
        if (damage <= 0.0) {
            return;
        }
        // a faint heartbeat and a crushing thud
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.4F, 1.1F);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.PLAYERS, 0.35F, 0.6F + target.getRandom().nextFloat() * 0.1F);
        if (target.hurt(WitchModDamageTypes.caveDread(level), (float) damage)) {
            markDiscoveredByVictim(target);
        }
    }
}
