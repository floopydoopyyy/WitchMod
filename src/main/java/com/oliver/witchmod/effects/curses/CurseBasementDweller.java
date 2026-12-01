package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModDamageTypes;
import com.oliver.witchmod.data.EffectState;

/**
 * you never go outside and daylight makes that very clear. standing in the sun burns you, slow at first then faster. a
 * hat slows the burns down but never stops them
 */
public final class CurseBasementDweller extends Effect {
    /** victim -> {ramp origin, next burn tick} */
    private static final Map<UUID, long[]> STATE = EffectState.session("basement_dweller/state");

    public CurseBasementDweller() {
        super(EffectCategory.CURSE, EffectCostTier.MODERATE, 40, () -> Items.GRASS_BLOCK);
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

        // actually in the sun: daytime, open sky above, not raining there
        boolean inSun = level.isDay()
                && level.canSeeSky(target.blockPosition())
                && !level.isRainingAt(target.blockPosition().above());
        if (!inSun) {
            STATE.remove(id);  // shade stops the clock, stepping out starts a fresh slow ramp
            return;
        }

        long now = level.getGameTime();
        boolean both = EnvBurn.bothActive(target);
        long[] s = STATE.get(id);
        if (s == null) {
            // just stepped out, the interval starts slow and speeds up the longer you stay
            long rampOrigin = now + EnvBurn.graceTicks(both);
            long first = rampOrigin + EnvBurn.interval(0, Config.BASEMENT_START_INTERVAL.get(),
                    Config.BASEMENT_END_INTERVAL.get(), Config.BASEMENT_RAMP_TICKS.get(), both);
            s = new long[]{rampOrigin, first};
            STATE.put(id, s);
        }

        // a light heat haze while it's going, not a bonfire
        if (now % 8 == 0) {
            level.sendParticles(ParticleTypes.SMOKE, target.getX(), target.getY() + 1.1, target.getZ(), 1, 0.25, 0.4, 0.25, 0.0);
            if (target.getRandom().nextInt(3) == 0) {
                level.sendParticles(ParticleTypes.SMALL_FLAME, target.getX(), target.getY() + 0.6, target.getZ(), 1, 0.2, 0.3, 0.2, 0.0);
            }
        }

        if (now < s[1]) {
            return;
        }
        boolean hatted = !target.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
        long interval = EnvBurn.interval(now - s[0], Config.BASEMENT_START_INTERVAL.get(),
                Config.BASEMENT_END_INTERVAL.get(), Config.BASEMENT_RAMP_TICKS.get(), both);
        if (hatted) {
            interval = Math.round(interval * Config.BASEMENT_HELMET_INTERVAL_MULT.get());  // a hat still buys time
        }
        s[1] = now + interval;

        double damage = Config.BASEMENT_DAMAGE.get();
        if (damage <= 0.0) {
            return;
        }
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.GENERIC_BURN, SoundSource.PLAYERS, 0.4F, 1.6F + target.getRandom().nextFloat() * 0.2F);
        if (target.hurt(WitchModDamageTypes.sunburn(level), (float) damage)) {
            markDiscoveredByVictim(target);
        }
    }
}
