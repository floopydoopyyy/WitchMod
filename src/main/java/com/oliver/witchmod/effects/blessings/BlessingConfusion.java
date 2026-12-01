package com.oliver.witchmod.effects.blessings;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.entities.CloneEntity;
import com.oliver.witchmod.entities.WitchModEntities;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * you throw off exact clones of yourself (same skin, same name) that wander about and fake doing stuff, so nobody can
 * tell which one's you. each clone pops in one hit. getting hit forces a burst out
 */
public final class BlessingConfusion extends Effect {
    private static final Map<UUID, Integer> TIMER = EffectState.session("confusion/timer");
    private static final Map<UUID, List<Integer>> CLONES = EffectState.session("confusion/clones");
    private static final Map<UUID, Integer> PENDING = EffectState.session("confusion/pending");
    private static final Map<UUID, Long> NEXT_FORCED = EffectState.saved("confusion/next_forced", Codec.LONG);

    public BlessingConfusion() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 42, () -> Items.RABBIT_HIDE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onRemove(ServerPlayer target) {
        List<Integer> ids = CLONES.remove(target.getUUID());
        if (ids != null && target.level() instanceof ServerLevel level) {
            for (int id : ids) {
                if (level.getEntity(id) instanceof CloneEntity c) {
                    c.discard();
                }
            }
        }
        TIMER.remove(target.getUUID());
        PENDING.remove(target.getUUID());
        NEXT_FORCED.remove(target.getUUID());
    }

    @Override
    public @Nullable String debugForce(ServerPlayer target, @Nullable String arg) {
        onOwnerHurt(target);
        return "forced a confusion clone burst.";
    }

    /** being hit forces a burst out, ignoring the audience check */
    public static void onOwnerHurt(ServerPlayer target) {
        int count = Config.CONFUSION_ATTACK_SPAWN_COUNT.get();
        if (count <= 0) {
            return;
        }
        UUID id = target.getUUID();
        PENDING.merge(id, count, Integer::sum);
        NEXT_FORCED.putIfAbsent(id, target.level().getGameTime());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        UUID id = target.getUUID();
        ServerLevel level = target.serverLevel();
        List<Integer> ids = CLONES.computeIfAbsent(id, k -> new ArrayList<>());
        for (Iterator<Integer> it = ids.iterator(); it.hasNext(); ) {
            Entity e = level.getEntity(it.next());
            if (!(e instanceof CloneEntity c) || !c.isAlive()) {
                it.remove();
            }
        }

        // every so often pull a hostile onto a clone instead of you
        if (target.tickCount % 20 == 0 && !ids.isEmpty()) {
            confuseHostiles(target, ids);
        }

        Integer pending = PENDING.get(id);
        if (pending != null && pending > 0) {
            long now = level.getGameTime();
            if (now >= NEXT_FORCED.getOrDefault(id, 0L)) {
                if (ids.size() < Config.CONFUSION_MAX_CLONES.get()) {
                    spawnOne(target, ids);
                }
                int left = pending - 1;
                if (left <= 0) {
                    PENDING.remove(id);
                    NEXT_FORCED.remove(id);
                } else {
                    PENDING.put(id, left);
                    int window = Math.max(1, Config.CONFUSION_ATTACK_SPAWN_WINDOW_TICKS.get());
                    int gap = Math.max(1, window / Config.CONFUSION_ATTACK_SPAWN_COUNT.get());
                    NEXT_FORCED.put(id, now + gap);
                }
            }
        }

        int timer = TIMER.getOrDefault(id, Config.CONFUSION_INTERVAL_TICKS.get());
        if (--timer > 0) {
            TIMER.put(id, timer);
            return;
        }
        TIMER.put(id, Config.CONFUSION_INTERVAL_TICKS.get());
        maybeSpawn(target, ids);
    }

    private void maybeSpawn(ServerPlayer target, List<Integer> ids) {
        if (ids.size() >= Config.CONFUSION_MAX_CLONES.get()) {
            return;
        }
        RandomSource rng = target.getRandom();
        if (!hasAudience(target) && rng.nextInt(6) != 0) {
            return;  // nobody to fool, so only very rarely bother
        }
        spawnOne(target, ids);
    }

    private void spawnOne(ServerPlayer target, List<Integer> ids) {
        RandomSource rng = target.getRandom();
        ServerLevel level = target.serverLevel();
        CloneEntity clone = WitchModEntities.CLONE.get().create(level);
        if (clone == null) {
            return;
        }
        double ang = rng.nextDouble() * Math.PI * 2;
        double dist = 2.0 + rng.nextDouble() * 3.0;
        double x = target.getX() + Math.cos(ang) * dist;
        double z = target.getZ() + Math.sin(ang) * dist;
        clone.setOwnerInfo(target);
        clone.moveTo(x, target.getY(), z, rng.nextFloat() * 360F, 0F);
        clone.setLifetime(Config.CONFUSION_CLONE_LIFETIME_TICKS.get());
        level.addFreshEntity(clone);
        ids.add(clone.getId());
        // dust from you to the clone so it looks like it peels off you
        streamToClone(level, target.getX(), target.getEyeY(), target.getZ(), x, target.getY() + 1.0, z);
        level.sendParticles(ParticleTypes.POOF, x, target.getY() + 0.9, z, 12, 0.3, 0.5, 0.3, 0.02);
        markDiscoveredByVictim(target);
    }

    private static void streamToClone(ServerLevel level, double fx, double fy, double fz,
                                      double tx, double ty, double tz) {
        double dx = tx - fx, dy = ty - fy, dz = tz - fz;
        int steps = 16;
        for (int i = 0; i <= steps; i++) {
            double f = i / (double) steps;
            level.sendParticles(ParticleTypes.CLOUD, fx + dx * f, fy + dy * f, fz + dz * f, 1, 0.03, 0.03, 0.03, 0.0);
            if (i % 2 == 0) {
                level.sendParticles(ParticleTypes.POOF, fx + dx * f, fy + dy * f, fz + dz * f, 1, 0.02, 0.02, 0.02, 0.0);
            }
        }
    }

    private void confuseHostiles(ServerPlayer target, List<Integer> ids) {
        ServerLevel level = target.serverLevel();
        AABB box = target.getBoundingBox().inflate(16.0);
        List<CloneEntity> clones = new ArrayList<>();
        for (int cid : ids) {
            if (level.getEntity(cid) instanceof CloneEntity c && c.isAlive()) {
                clones.add(c);
            }
        }
        if (clones.isEmpty()) {
            return;
        }
        // idle hostiles, or ones coming for you, go for the clones
        for (Mob m : level.getEntitiesOfClass(Mob.class, box, e -> e instanceof Enemy
                && (e.getTarget() == null || e.getTarget() == target))) {
            m.setTarget(clones.get(target.getRandom().nextInt(clones.size())));
        }
    }

    /** someone worth fooling nearby */
    private static boolean hasAudience(ServerPlayer target) {
        AABB box = target.getBoundingBox().inflate(24.0);
        for (LivingEntity e : target.serverLevel().getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && e != target)) {
            if (e instanceof Player) {
                return true;
            }
            if (e instanceof Enemy) {
                return true;
            }
            if (e instanceof net.minecraft.world.entity.NeutralMob nm && nm.isAngry()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        onOwnerHurt(self);
    }
}
