package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.Curses;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * a joke about controllers. rolls once whether it's camera or movement and which way it drifts, since a stick doesnt
 * develop a new fault mid-session. then it drifts in episodes: strong ones are short, gentle ones drag on
 */
public final class CurseStickDrift extends Effect {
    private static final Map<UUID, Long> NEXT_EPISODE = EffectState.saved("stick_drift/next_episode", Codec.LONG);

    public CurseStickDrift() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 17, () -> Items.FISHING_ROD);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        RandomSource rng = target.getRandom();
        int mode = rng.nextInt(100) < Config.STICKDRIFT_CAMERA_CHANCE.get() ? 0 : 1;
        target.setData(WitchModAttachments.STICK_DRIFT_MODE, mode);
        target.setData(WitchModAttachments.STICK_DRIFT_ANGLE, rng.nextFloat() * Mth.TWO_PI);
        target.setData(WitchModAttachments.STICK_DRIFT_INTENSITY, 0.0F);
        target.setData(WitchModAttachments.STICK_DRIFT_END, 0L);
        NEXT_EPISODE.put(target.getUUID(), target.level().getGameTime() + gap(rng));
        // not discovered here, you notice when it actually drifts
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.STICK_DRIFT_MODE, -1);
        target.setData(WitchModAttachments.STICK_DRIFT_INTENSITY, 0.0F);
        target.setData(WitchModAttachments.STICK_DRIFT_END, 0L);
        NEXT_EPISODE.remove(target.getUUID());
    }

    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> scryingDetail(ServerPlayer target) {
        int mode = target.getData(WitchModAttachments.STICK_DRIFT_MODE);
        if (mode < 0) {
            return java.util.Optional.empty();
        }
        float angle = target.getData(WitchModAttachments.STICK_DRIFT_ANGLE);
        String[] dirs = {"e", "se", "s", "sw", "w", "nw", "n", "ne"};
        int oct = Math.floorMod(Math.round(angle / (Mth.TWO_PI / 8)), 8);
        net.minecraft.network.chat.Component dir = net.minecraft.network.chat.Component.translatable("witchmod.scry.dir." + dirs[oct]);
        return java.util.Optional.of(net.minecraft.network.chat.Component.translatable(
                mode == 0 ? "witchmod.scry.stick_drift.camera" : "witchmod.scry.stick_drift.movement", dir));
    }

    @Override
    public String debugForce(ServerPlayer target, String arg) {
        startEpisode(target, target.serverLevel().getGameTime());
        return "stick-drift episode started";
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        // self heal the fixed roll after relog
        if (target.getData(WitchModAttachments.STICK_DRIFT_MODE) < 0) {
            onApply(target, null, ticksRemaining);
            return;
        }
        long now = target.level().getGameTime();
        if (now < target.getData(WitchModAttachments.STICK_DRIFT_END)) {
            return;  // an episode's running
        }

        Long next = NEXT_EPISODE.get(target.getUUID());
        if (next == null) {
            NEXT_EPISODE.put(target.getUUID(), now + gap(target.getRandom()));
            target.setData(WitchModAttachments.STICK_DRIFT_INTENSITY, 0.0F);
            return;
        }
        if (now < next) {
            if (target.getData(WitchModAttachments.STICK_DRIFT_INTENSITY) != 0.0F) {
                target.setData(WitchModAttachments.STICK_DRIFT_INTENSITY, 0.0F);  // just ended, calm
            }
            return;
        }
        startEpisode(target, now);
    }

    private static void startEpisode(ServerPlayer target, long now) {
        RandomSource rng = target.getRandom();
        double min = Config.STICKDRIFT_INTENSITY_MIN.get();
        double max = Math.max(min, Config.STICKDRIFT_INTENSITY_MAX.get());
        double intensity = min + rng.nextDouble() * (max - min);

        // the whole joke: stronger drift, shorter time
        int duration = Mth.clamp((int) Math.round(Config.STICKDRIFT_DURATION_PRODUCT.get() / intensity),
                Config.STICKDRIFT_DURATION_MIN.get(), Config.STICKDRIFT_DURATION_MAX.get());

        target.setData(WitchModAttachments.STICK_DRIFT_INTENSITY, (float) intensity);
        target.setData(WitchModAttachments.STICK_DRIFT_END, now + duration);
        NEXT_EPISODE.put(target.getUUID(), now + duration + gap(rng));
        Curses.STICK_DRIFT.value().markDiscoveredByVictim(target);  // the first actual drift is the tell
    }

    private static long gap(RandomSource rng) {
        int min = Config.STICKDRIFT_GAP_MIN.get();
        int max = Math.max(min, Config.STICKDRIFT_GAP_MAX.get());
        return min + rng.nextInt(max - min + 1);
    }
}
