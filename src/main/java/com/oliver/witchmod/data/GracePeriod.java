package com.oliver.witchmod.data;

import net.minecraft.server.level.ServerPlayer;

import com.oliver.witchmod.Config;

/** new players cant be targeted for a while after their first join, be nice */
public final class GracePeriod {
    private GracePeriod() {}

    /** only records the first time so reconnects dont reset it */
    public static void markFirstSeenIfAbsent(ServerPlayer player) {
        if (player.getData(WitchModAttachments.FIRST_SEEN_TICK) < 0) {
            player.setData(WitchModAttachments.FIRST_SEEN_TICK, player.serverLevel().getGameTime());
        }
    }

    public static boolean isInGracePeriod(ServerPlayer player) {
        int graceTicks = Config.GRACE_PERIOD_TICKS.get();
        if (graceTicks <= 0) {
            return false;
        }
        long firstSeen = player.getData(WitchModAttachments.FIRST_SEEN_TICK);
        if (firstSeen < 0) {
            // never recorded, dont block
            return false;
        }
        return player.serverLevel().getGameTime() - firstSeen < graceTicks;
    }
}
