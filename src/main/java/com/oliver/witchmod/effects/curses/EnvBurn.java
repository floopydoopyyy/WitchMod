package com.oliver.witchmod.effects.curses;

import net.minecraft.server.level.ServerPlayer;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.EffectManager;
import com.oliver.witchmod.effects.Curses;

/**
 * shared stuff for basement dweller (sun) and claustrophobia (indoors). each ramps its damage gap from slow to fast the
 * longer you stay. with both at once you get extra leeway, otherwise you'd just die
 */
final class EnvBurn {
    private EnvBurn() {}

    static boolean bothActive(ServerPlayer player) {
        return EffectManager.isActive(player, Curses.BASEMENT_DWELLER)
                && EffectManager.isActive(player, Curses.CLAUSTROPHOBIA);
    }

    static long graceTicks(boolean both) {
        return both ? Config.ENV_COMBINED_GRACE_TICKS.get() : 0L;
    }

    /** linear ramp from start down to end */
    static long interval(long elapsed, int start, int end, int rampTicks, boolean both) {
        long ramp = both ? Math.round(rampTicks * Config.ENV_COMBINED_DECAY_MULT.get()) : rampTicks;
        double t = ramp <= 0 ? 1.0 : Math.min(1.0, Math.max(0L, elapsed) / (double) ramp);
        long iv = Math.round(start + (end - start) * t);
        if (both) {
            iv = Math.round(iv * Config.ENV_COMBINED_INTERVAL_MULT.get());
        }
        return Math.max(1L, iv);
    }
}
