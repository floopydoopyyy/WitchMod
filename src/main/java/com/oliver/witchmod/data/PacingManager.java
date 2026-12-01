package com.oliver.witchmod.data;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;

/**
 * pacing: a one piece style dramatic time stop. the chance ramps the longer it's been, then everything nearby freezes
 * and every caught player's camera gets hijacked for the cinematic. capped so the server survives
 */
public final class PacingManager {
    private static final ResourceLocation PACING_ID = ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "pacing");
    private static final int RAMP_TICKS = 2400;
    private static final double INITIAL_CHARGE = 0.85;       // starts high when the curse lands
    private static final float MAX_HIT_CHANCE = 0.6F;

    /** anchor = where it froze, it gets pinned back there every tick */
    private record Frozen(Entity entity, boolean wasInvulnerable, boolean wasNoAi, Vec3 anchor, long restoreTick) {}

    /** kept so things wandering in get frozen too */
    private record Moment(ServerPlayer victim, long end) {}

    private static final List<Frozen> FROZEN = new ArrayList<>();
    private static final List<Moment> MOMENTS = new ArrayList<>();
    private static final Set<Integer> FROZEN_IDS = new HashSet<>();
    private static final int RESWEEP_INTERVAL = 5;

    private PacingManager() {}

    public static void onApply(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        player.setData(WitchModAttachments.PACING_CHARGE_START, now - (long) (RAMP_TICKS * INITIAL_CHARGE));
    }

    public static void onRemove(ServerPlayer player) {
        player.setData(WitchModAttachments.PACING_FOCUS_ID, -1);
        player.setData(WitchModAttachments.PACING_END_TICK, 0L);
    }

    private static float charge(ServerPlayer player, long now) {
        long start = player.getData(WitchModAttachments.PACING_CHARGE_START);
        return (float) Mth.clamp((double) (now - start) / RAMP_TICKS, 0.0, 1.0);
    }

    private static boolean inMoment(ServerPlayer player, long now) {
        return now < player.getData(WitchModAttachments.PACING_END_TICK);
    }

    public static void onHit(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        if (inMoment(player, now)) {
            return;
        }
        if (player.getRandom().nextFloat() < charge(player, now) * MAX_HIT_CHANCE) {
            trigger(player);
        }
    }

    public static void tickCharge(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        if (!inMoment(player, now) && charge(player, now) >= 1.0F) {
            trigger(player);
        }
    }

    private static int rollDurationTicks(ServerPlayer victim) {
        int min = Config.PACING_MIN_SECONDS.get() * 20;
        int max = Math.max(min, Config.PACING_MAX_SECONDS.get() * 20);
        double r = victim.getRandom().nextDouble();
        double biased = Math.pow(r, Config.PACING_LOW_BIAS_EXPONENT.get());  // skews toward short
        return min + (int) Math.round((max - min) * biased);
    }

    public static void debugTrigger(ServerPlayer victim) {
        trigger(victim);
    }

    private static void trigger(ServerPlayer victim) {
        ServerLevel level = victim.serverLevel();
        long now = level.getGameTime();
        int duration = rollDurationTicks(victim);
        long end = now + duration;

        victim.setData(WitchModAttachments.PACING_END_TICK, end);
        victim.setData(WitchModAttachments.PACING_CHARGE_START, now);
        victim.setData(WitchModAttachments.PACING_FOCUS_ID, victim.getId());
        DiscoveryManager.markEffectDiscovered(victim, PACING_ID);  // discovered on the first moment

        MOMENTS.add(new Moment(victim, end));
        sweep(victim, end);
    }

    /** re-run through the moment for newcomers */
    private static void sweep(ServerPlayer victim, long end) {
        ServerLevel level = victim.serverLevel();
        freeze(victim, end);
        int cap = Config.PACING_MAX_INVOLVED.get();
        for (LivingEntity nearby : level.getEntitiesOfClass(LivingEntity.class,
                victim.getBoundingBox().inflate(Config.PACING_FREEZE_RADIUS.get()), e -> e != victim)) {
            if (FROZEN.size() >= cap) {
                break;
            }
            boolean fresh = freeze(nearby, end);
            // other players caught in it get the cinematic too
            if (fresh && nearby instanceof ServerPlayer other) {
                other.setData(WitchModAttachments.PACING_END_TICK, end);
                other.setData(WitchModAttachments.PACING_FOCUS_ID, victim.getId());
            }
        }
    }

    private static boolean freeze(LivingEntity entity, long end) {
        if (!FROZEN_IDS.add(entity.getId())) {
            return false;
        }
        boolean wasNoAi = entity instanceof Mob mob && mob.isNoAi();
        FROZEN.add(new Frozen(entity, entity.isInvulnerable(), wasNoAi, entity.position(), end));
        entity.setInvulnerable(true);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.hurtMarked = true;  // push the zero velocity so it visibly stops dead
        if (entity instanceof Mob mob) {
            mob.setNoAi(true);
        }
        // players move client side so the server cant pin them, heavy slowness plus the client lock does it
        if (entity instanceof ServerPlayer player) {
            int ticks = (int) Math.max(1, end - player.serverLevel().getGameTime());
            // amp 10 already zeroes speed and stays clear of the byte limits
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 10, false, false));
        }
        return true;
    }

    public static void tickFreeze(MinecraftServer server) {
        long now = server.overworld().getGameTime();

        Iterator<Moment> moments = MOMENTS.iterator();
        while (moments.hasNext()) {
            Moment moment = moments.next();
            if (now >= moment.end() || !moment.victim().isAlive()) {
                moments.remove();
            } else if (now % RESWEEP_INTERVAL == 0) {
                sweep(moment.victim(), moment.end());
            }
        }

        if (FROZEN.isEmpty()) {
            return;
        }
        Iterator<Frozen> it = FROZEN.iterator();
        while (it.hasNext()) {
            Frozen f = it.next();
            if (now >= f.restoreTick() || !f.entity().isAlive()) {
                restore(f);
                it.remove();
                continue;
            }
            // re-assert every tick, noai alone lets physics drift them
            if (!(f.entity() instanceof ServerPlayer)) {
                f.entity().setDeltaMovement(Vec3.ZERO);
                f.entity().setPos(f.anchor().x, f.anchor().y, f.anchor().z);
                if (f.entity() instanceof Mob mob) {
                    mob.setNoAi(true);
                }
            }
        }
    }

    private static void restore(Frozen f) {
        FROZEN_IDS.remove(f.entity().getId());
        f.entity().setInvulnerable(f.wasInvulnerable());
        if (f.entity() instanceof Mob mob) {
            mob.setNoAi(f.wasNoAi());
        }
        if (f.entity() instanceof ServerPlayer player) {
            player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            // clear old jump boost from a previous build too
            player.removeEffect(MobEffects.JUMP);
            player.setData(WitchModAttachments.PACING_FOCUS_ID, -1);
        }
    }
}
