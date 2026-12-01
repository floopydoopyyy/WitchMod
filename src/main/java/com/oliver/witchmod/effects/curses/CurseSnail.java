package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.effects.Curses;
import com.oliver.witchmod.entities.SnailEntity;
import com.oliver.witchmod.entities.WitchModEntities;
import com.oliver.witchmod.data.EffectState;

/**
 * the snail. a tiny immortal snail that never stops chasing you and blows you up the moment it touches you. it's
 * tracked as a virtual position and only becomes a real entity when it's close enough to see. speed is the whole
 * balance, it's slow up close and faster when far so you can never really lose it
 */
public final class CurseSnail extends Effect {
    private static final Map<UUID, Vec3> VIRTUAL = EffectState.saved("snail/virtual", Vec3.CODEC);
    private static final Map<UUID, SnailEntity> ENTITY = EffectState.session("snail/entity");

    public CurseSnail() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 22, () -> net.minecraft.world.item.Items.NAUTILUS_SHELL);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;  // you realise the first time it gets close
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        VIRTUAL.put(target.getUUID(), farPointAround(target));
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        UUID id = target.getUUID();
        ServerLevel level = target.serverLevel();
        Vec3 snail = VIRTUAL.computeIfAbsent(id, k -> farPointAround(target));
        Vec3 you = target.position();
        double dist = snail.distanceTo(you);

        // touched you, boom, then it reappears far off
        if (dist <= Config.SNAIL_TOUCH_DISTANCE.get()) {
            detonate(target);
            VIRTUAL.put(id, farPointAround(target));
            dematerialise(id);
            return;
        }

        double bps = Math.min(Config.SNAIL_MAX_SPEED.get(),
                Config.SNAIL_BASE_SPEED.get() * (1.0 + dist * Config.SNAIL_DISTANCE_SCALE.get()));
        double step = Math.min(bps / 20.0, dist);
        Vec3 dir = you.subtract(snail).normalize();
        snail = snail.add(dir.scale(step));
        VIRTUAL.put(id, snail);
        dist = snail.distanceTo(you);

        if (dist <= Config.SNAIL_MUSIC_DISTANCE.get()) {
            Curses.SNAIL.get().markDiscoveredByVictim(target);  // the music kicks in, you know now
        }

        // real entity only when close enough to be seen
        if (dist <= Config.SNAIL_MATERIALISE_RADIUS.get()) {
            SnailEntity entity = ENTITY.get(id);
            if (entity == null || !entity.isAlive()) {
                entity = WitchModEntities.SNAIL.get().create(level);
                if (entity == null) {
                    return;
                }
                level.addFreshEntity(entity);
                ENTITY.put(id, entity);
            }
            // snapped to the surface so it slides across the ground
            double surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(snail.x), Mth.floor(snail.z));
            double y = Math.abs(surface - snail.y) <= 4.0 ? surface : snail.y;
            entity.setPos(snail.x, y, snail.z);
            // the model's front is -z at yaw 0
            float yaw = (float) (Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
            entity.setYRot(yaw);
            entity.setYBodyRot(yaw);
            entity.setYHeadRot(yaw);
            entity.setXRot(0.0F);
        } else {
            dematerialise(id);
        }
    }

    @Override
    public void onRemove(ServerPlayer target) {
        UUID id = target.getUUID();
        dematerialise(id);
        VIRTUAL.remove(id);
    }

    // internals

    private static void detonate(ServerPlayer target) {
        ServerLevel level = target.serverLevel();
        level.explode(null, target.getX(), target.getY(), target.getZ(),
                Config.SNAIL_EXPLODE_POWER.get().floatValue(), Level.ExplosionInteraction.MOB);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, target.getX(), target.getY() + 0.5, target.getZ(), 1, 0, 0, 0, 0);
        // guaranteed lethal unless you've got a totem or last stand, fair enough
        target.hurt(level.damageSources().explosion(null, null), 1000.0F);
    }

    private static void dematerialise(UUID id) {
        SnailEntity entity = ENTITY.remove(id);
        if (entity != null && entity.isAlive()) {
            entity.discard();
        }
    }

    private static Vec3 farPointAround(ServerPlayer target) {
        RandomSource random = target.getRandom();
        double angle = random.nextDouble() * Math.PI * 2.0;
        double d = Config.SNAIL_SPAWN_DISTANCE.get();
        return target.position().add(Math.cos(angle) * d, 0.0, Math.sin(angle) * d);
    }
}
