package com.oliver.witchmod.effects.goals;

import java.util.EnumSet;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.EffectManager;
import com.oliver.witchmod.effects.Curses;

/**
 * unhygienic's "get away from that smell" ai. non-undead mobs in the stink radius path away, repicking as the victim
 * follows
 */
public final class UnhygienicFleeGoal extends Goal {
    private static final int REPATH_INTERVAL = 10;
    private static final double FLEE_DISTANCE = 10.0;

    private final PathfinderMob mob;
    private final ServerPlayer target;
    private int repathCooldown;

    public UnhygienicFleeGoal(PathfinderMob mob, ServerPlayer target) {
        this.mob = mob;
        this.target = target;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    public boolean isTargeting(ServerPlayer player) {
        return this.target == player;
    }

    @Override
    public boolean canUse() {
        if (target.isRemoved() || !target.isAlive() || target.level() != mob.level()) {
            return false;
        }
        if (!EffectManager.isActive(target, Curses.UNHYGIENIC)) {
            return false;  // curse ended, the air clears
        }
        double radius = Config.UNHYGIENIC_MOB_FLEE_RADIUS.get();
        return mob.distanceToSqr(target) <= radius * radius;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        repathCooldown = 0;
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (--repathCooldown > 0) {
            return;
        }
        repathCooldown = REPATH_INTERVAL;

        Vec3 away = mob.position().subtract(target.position());
        Vec3 flat = new Vec3(away.x, 0.0, away.z);
        if (flat.lengthSqr() < 1.0E-4) {
            // right on top of them, bolt anywhere
            double angle = mob.getRandom().nextDouble() * Math.PI * 2.0;
            flat = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
        }
        Vec3 escape = mob.position().add(flat.normalize().scale(FLEE_DISTANCE));
        // close enough to really smell it, run don't walk
        double panic = Config.UNHYGIENIC_PANIC_RADIUS.get();
        double speed = mob.distanceToSqr(target) <= panic * panic
                ? Config.UNHYGIENIC_PANIC_SPEED.get()
                : Config.UNHYGIENIC_FLEE_SPEED.get();
        mob.getNavigation().moveTo(escape.x, escape.y, escape.z, speed);
    }
}
