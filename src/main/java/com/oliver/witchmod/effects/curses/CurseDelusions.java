package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * there's someone out there. there isnt. fake players wearing real people's skins wander about at the edge of your
 * vision doing normal player stuff, until one notices you looking. vanilla sounds only, oliver's call. the server just
 * sends a number, the client does the rest
 */
public final class CurseDelusions extends Effect {
    private static final Map<UUID, Long> NEXT_SPAWN = EffectState.saved("delusions/next_spawn", Codec.LONG);

    public CurseDelusions() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 17, () -> Items.ENDER_PEARL);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public String debugForce(ServerPlayer target, String arg) {
        target.setData(WitchModAttachments.DELUSIONS_SIGNAL, freshSignal(target));
        return "signalled a delusion (fake player) to appear";
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        // non-zero switches the client side on
        target.setData(WitchModAttachments.DELUSIONS_SIGNAL, freshSignal(target));
        schedule(target);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        NEXT_SPAWN.remove(target.getUUID());
        // 0 tells the client to clear every fake
        target.setData(WitchModAttachments.DELUSIONS_SIGNAL, 0L);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        long now = target.level().getGameTime();
        Long due = NEXT_SPAWN.get(target.getUUID());
        if (due == null) {
            // self heal, the schedule's transient so a relog would otherwise lose it
            schedule(target);
            return;
        }
        if (now < due) {
            return;
        }
        schedule(target);
        target.setData(WitchModAttachments.DELUSIONS_SIGNAL, freshSignal(target));
        markDiscoveredByVictim(target);
    }

    private static void schedule(ServerPlayer target) {
        int min = Config.DELUSIONS_SPAWN_INTERVAL_MIN.get();
        int max = Math.max(min, Config.DELUSIONS_SPAWN_INTERVAL_MAX.get());
        long delay = min + target.getRandom().nextInt(max - min + 1);
        NEXT_SPAWN.put(target.getUUID(), target.level().getGameTime() + delay);
    }

    /** the client watches for a change, and seeds the delusion off it */
    private static long freshSignal(ServerPlayer target) {
        long value = target.getRandom().nextLong();
        return value == 0L ? 1L : value;
    }
}
