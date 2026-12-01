package com.oliver.witchmod.effects.blessings;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.synergy.Synergies;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import com.oliver.witchmod.data.EffectState;

/**
 * build up a head of steam and nothing stands in your way. sprint consistently to charge, then you plough through mobs
 * and smash through walls. jumping or stopping kills it
 */
public final class BlessingBrute extends Effect {
    private static final ResourceLocation SPEED_ID = EffectUtil.modifierId("brute_charge_speed");

    private static final Map<UUID, Integer> CHARGE = EffectState.session("brute/charge");
    private static final Map<UUID, Long> LAST_SPRINT = EffectState.session("brute/last_sprint");
    private static final Map<UUID, Float> LAST_STEP = EffectState.session("brute/last_step");
    /** last heading off real movement so it survives a wall stop */
    private static final Map<UUID, Vec3> LAST_HEADING = EffectState.session("brute/last_heading");
    /** server deltamovement is unreliable for players, so use position */
    private static final Map<UUID, Vec3> LAST_POS = EffectState.session("brute/last_pos");
    private static final Map<UUID, Map<Integer, Long>> ENTITY_HITS = EffectState.session("brute/entity_hits");
    private static final float STEP_DISTANCE = 1.6F;

    public BlessingBrute() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 42, () -> Items.IRON_HELMET);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onRemove(ServerPlayer target) {
        EffectUtil.removeModifier(target, Attributes.MOVEMENT_SPEED, SPEED_ID);
        CHARGE.remove(target.getUUID());
        LAST_SPRINT.remove(target.getUUID());
        LAST_HEADING.remove(target.getUUID());
        LAST_POS.remove(target.getUUID());
        ENTITY_HITS.remove(target.getUUID());
    }

    public static boolean isCharged(ServerPlayer target) {
        int windup = Config.BRUTE_WINDUP_TIME.get();
        int rampTime = Config.BRUTE_RAMP_TIME.get();
        int charge = CHARGE.getOrDefault(target.getUUID(), 0);
        float progress = rampTime <= 0 ? (charge >= windup ? 1.0F : 0.0F)
                : Math.max(0.0F, Math.min(1.0F, (charge - windup) / (float) rampTime));
        return progress >= Config.BRUTE_CAP_THRESHOLD.get();
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        UUID id = target.getUUID();
        int windup = Config.BRUTE_WINDUP_TIME.get();
        int rampTime = Config.BRUTE_RAMP_TIME.get();
        int full = windup + rampTime;
        long now = target.serverLevel().getGameTime();

        // heading from real movement, same reason
        Vec3 pos = target.position();
        Vec3 prevPos = LAST_POS.put(id, pos);
        if (prevPos != null) {
            Vec3 disp = new Vec3(pos.x - prevPos.x, 0.0, pos.z - prevPos.z);
            if (disp.lengthSqr() > 0.0025 * 0.0025) {
                LAST_HEADING.put(id, disp.normalize());
            }
        }

        // speed synergy: charges quicker, hits harder
        boolean speedSynergy = Synergies.SPRINTING.activeFor(target);
        boolean sprinting = target.isSprinting();
        int charge = CHARGE.getOrDefault(id, 0);
        // a brief drop is forgiven, a real stop resets
        if (sprinting) {
            LAST_SPRINT.put(id, now);
            charge = Math.min(charge + 1 + (speedSynergy ? Config.BRUTE_SPEED_CHARGE_BONUS.get() : 0), full);
        } else if (now - LAST_SPRINT.getOrDefault(id, Long.MIN_VALUE / 2) <= Config.BRUTE_SPRINT_GRACE_TICKS.get()) {
            charge = Math.min(charge, full);
        } else {
            charge = 0;
        }
        CHARGE.put(id, charge);

        // tear through grass and stuff while moving, free
        boolean moving = target.getDeltaMovement().horizontalDistanceSqr() > 0.03 * 0.03;
        if (charge > 0 && moving) {
            tearLightBlocks(target);
        }
        if (charge > 0) {
            stomp(target);
        }

        float progress = rampTime <= 0 ? (charge >= windup ? 1.0F : 0.0F)
                : Math.max(0.0F, Math.min(1.0F, (charge - windup) / (float) rampTime));
        applySpeed(target, progress);
        if (progress <= 0.0F) {
            return;  // still in the quiet windup
        }

        ServerLevel level = target.serverLevel();
        Vec3 c = target.position();
        level.sendParticles(ParticleTypes.CRIT, c.x, c.y + 0.4, c.z, Math.round(progress * 4) + 1,
                0.3, 0.2, 0.3, 0.02);

        if (progress >= Config.BRUTE_CAP_THRESHOLD.get()) {
            markDiscoveredByVictim(target);
            // each body gets hit once per cooldown so you cleave a crowd instead of pinning one guy
            if (launchEntities(target, now, speedSynergy) > 0) {
                impactFeedback(target);
            }
            // ran into a block: blow it up and reset, momentum spent
            BlockPos wall = target.onGround() ? blockAhead(target) : null;
            if (wall != null) {
                smashWall(target, wall);
                CHARGE.put(id, 0);
                applySpeed(target, 0.0F);
                target.setDeltaMovement(target.getDeltaMovement().multiply(0.2, 1.0, 0.2));
                target.hurtMarked = true;
            }
        }
    }

    private static void impactFeedback(ServerPlayer target) {
        ServerLevel level = target.serverLevel();
        target.setData(WitchModAttachments.BRUTE_SHAKE_END, level.getGameTime() + Config.BRUTE_SHAKE_TICKS.get());
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + 1.0, target.getZ(),
                4, 0.4, 0.3, 0.4, 0.0);
        level.sendParticles(ParticleTypes.EXPLOSION, target.getX(), target.getY() + 1.0, target.getZ(),
                5, 0.3, 0.3, 0.3, 0.0);
        level.playSound(null, target.blockPosition(), com.oliver.witchmod.data.WitchModSounds.BRUTE_IMPACT.get(),
                SoundSource.PLAYERS, 1.1F, 1.0F);
    }

    private static void applySpeed(ServerPlayer target, float progress) {
        EffectUtil.removeModifier(target, Attributes.MOVEMENT_SPEED, SPEED_ID);
        if (progress > 0.0F) {
            double mult = (Config.BRUTE_MAX_SPEED_MULT.get() - 1.0) * progress;
            EffectUtil.addModifier(target, Attributes.MOVEMENT_SPEED, SPEED_ID, mult,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }
    }

    private static void tearLightBlocks(ServerPlayer target) {
        ServerLevel level = target.serverLevel();
        Vec3 forward = horizontalHeading(target);
        AABB box = target.getBoundingBox().inflate(0.15).expandTowards(forward.x * 0.5, 0.0, forward.z * 0.5);
        BlockPos.betweenClosedStream(box).forEach(bp -> {
            BlockPos pos = bp.immutable();
            BlockState state = level.getBlockState(pos);
            if (isLightNature(state)) {
                level.destroyBlock(pos, true, target);
            }
        });
    }

    private static boolean isLightNature(BlockState state) {
        if (state.isAir() || !state.getFluidState().isEmpty()) {
            return false;
        }
        return state.is(BlockTags.LEAVES)
                || state.is(BlockTags.REPLACEABLE)
                || state.is(BlockTags.FLOWERS)
                || state.getBlock() instanceof BushBlock
                || state.getBlock() instanceof SnowLayerBlock
                || state.getBlock() instanceof VineBlock;
    }

    private static int launchEntities(ServerPlayer target, long now, boolean speedSynergy) {
        ServerLevel level = target.serverLevel();
        Vec3 forward = horizontalHeading(target);
        double force = Config.BRUTE_LAUNCH_FORCE.get() * (speedSynergy ? Config.BRUTE_SPEED_KNOCKBACK_MULT.get() : 1.0);
        float damage = (float) (double) (Config.BRUTE_LAUNCH_DAMAGE.get()
                + (speedSynergy ? Config.BRUTE_SPEED_BONUS_DAMAGE.get() : 0.0));
        int cooldown = Config.BRUTE_ENTITY_HIT_COOLDOWN.get();
        Map<Integer, Long> hits = ENTITY_HITS.computeIfAbsent(target.getUUID(), k -> new HashMap<>());
        hits.values().removeIf(t -> now - t > cooldown * 4L);
        int launched = 0;
        AABB hitBox = target.getBoundingBox().inflate(0.4).expandTowards(forward.x, 0.0, forward.z);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class,
                hitBox, e -> e != target && e.isAlive())) {
            if (now - hits.getOrDefault(victim.getId(), Long.MIN_VALUE / 2) < cooldown) {
                continue;
            }
            hits.put(victim.getId(), now);
            Vec3 push = forward.scale(force).add(0.0, 0.55, 0.0);
            victim.setDeltaMovement(victim.getDeltaMovement().add(push));
            victim.hurtMarked = true;
            victim.hurt(level.damageSources().mobAttack(target), damage);
            launched++;
        }
        return launched;
    }

    /** scans your own bounding box ahead, not just the block at your feet */
    private static BlockPos blockAhead(ServerPlayer target) {
        ServerLevel level = target.serverLevel();
        Vec3 h = horizontalHeading(target);
        AABB probe = target.getBoundingBox().inflate(0.15, 0.0, 0.15).expandTowards(h.x * 0.7, 0.0, h.z * 0.7);
        Vec3 c = target.position();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos bp : BlockPos.betweenClosed(
                (int) Math.floor(probe.minX), (int) Math.floor(probe.minY), (int) Math.floor(probe.minZ),
                (int) Math.floor(probe.maxX), (int) Math.floor(probe.maxY), (int) Math.floor(probe.maxZ))) {
            BlockState state = level.getBlockState(bp);
            if (!state.blocksMotion() || isLightNature(state)) {
                continue;
            }
            double d = c.distanceToSqr(bp.getX() + 0.5, c.y, bp.getZ() + 0.5);
            if (d < bestDist) {
                bestDist = d;
                best = bp.immutable();
            }
        }
        return best;
    }

    private static void smashWall(ServerPlayer target, BlockPos wall) {
        ServerLevel level = target.serverLevel();
        double hpCost = Config.BRUTE_SMASH_HP_COST.get();
        if (target.getHealth() > hpCost + 1.0) {
            target.setHealth((float) (target.getHealth() - hpCost));
        }
        // source = you, so you're excluded from your own blast
        level.explode(target, wall.getX() + 0.5, wall.getY() + 0.5, wall.getZ() + 0.5,
                (float) (double) Config.BRUTE_SMASH_POWER.get(), Level.ExplosionInteraction.MOB);
        target.setData(WitchModAttachments.BRUTE_SHAKE_END, level.getGameTime() + Config.BRUTE_SHAKE_TICKS.get());
        level.playSound(null, target.blockPosition(), com.oliver.witchmod.data.WitchModSounds.BRUTE_IMPACT.get(),
                SoundSource.PLAYERS, 1.2F, 0.9F);
    }

    private static void stomp(ServerPlayer target) {
        UUID id = target.getUUID();
        float now = target.walkDist;
        float last = LAST_STEP.getOrDefault(id, now);
        if (now < last) {
            last = now;  // walkdist restarts on respawn
        }
        if (!target.onGround() || target.isPassenger() || now - last < STEP_DISTANCE) {
            LAST_STEP.put(id, Math.min(now, last + STEP_DISTANCE));
            return;
        }
        LAST_STEP.put(id, now);
        ServerLevel level = target.serverLevel();
        BlockPos below = target.blockPosition().below();
        BlockState ground = level.getBlockState(below);
        if (ground.isAir()) {
            return;
        }
        net.minecraft.world.level.block.SoundType st = ground.getSoundType(level, below, target);
        level.playSound(null, target.getX(), target.getY(), target.getZ(), st.getStepSound(), SoundSource.PLAYERS,
                Config.BRUTE_FOOTSTEP_VOLUME.get().floatValue(), st.getPitch() * 0.8F);
    }

    private static Vec3 horizontalHeading(ServerPlayer target) {
        Vec3 move = target.getDeltaMovement();
        Vec3 flat = new Vec3(move.x, 0.0, move.z);
        if (flat.lengthSqr() > 1.0E-4) {
            return flat.normalize();
        }
        Vec3 last = LAST_HEADING.get(target.getUUID());
        if (last != null) {
            return last;
        }
        Vec3 look = target.getLookAngle();
        Vec3 lookFlat = new Vec3(look.x, 0.0, look.z);
        return lookFlat.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : lookFlat.normalize();
    }

    @Override
    public void onKnockback(ServerPlayer self, LivingKnockBackEvent event) {
        if (isCharged(self)) {
            event.setCanceled(true);
        }
    }
}
