package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModSounds;
import com.oliver.witchmod.data.EffectState;

/**
 * a joke at the expense of everyone's habit of sneaking up to an edge and trusting vanilla not to let them fall. this
 * curse breaks that trust, with a slide whistle. only two triggers, it never shoves you at random, that'd just be
 * annoying
 */
public final class CurseSlipperyFeet extends Effect {
    /** how long you've been crouched over an edge, and the grace rolled for it */
    private static final Map<UUID, Integer> CROUCH_TICKS = EffectState.session("slippery_feet/crouch_ticks");
    private static final Map<UUID, Integer> CROUCH_LIMIT = EffectState.session("slippery_feet/crouch_limit");

    public CurseSlipperyFeet() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 20, () -> Items.ICE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        clear(target);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        clear(target);
    }

    private static void clear(ServerPlayer target) {
        CROUCH_TICKS.remove(target.getUUID());
        CROUCH_LIMIT.remove(target.getUUID());
    }

    @Override
    public String debugForce(ServerPlayer target, String arg) {
        Vec3 look = target.getLookAngle();
        Vec3 dir = new Vec3(look.x, 0, look.z);
        if (dir.lengthSqr() < 1.0E-4) {
            dir = new Vec3(1, 0, 0);
        }
        slip(target, target.position().add(dir.normalize().scale(2.0)));
        return "shoved your feet out from under you";
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (!target.onGround() || target.isPassenger()) {
            clear(target);
            return;
        }

        Vec3 edge = findEdge(target);
        if (edge == null) {
            clear(target);
            return;
        }

        if (target.isShiftKeyDown()) {
            crouchingOverEdge(target, edge);
            return;
        }
        clear(target);

        // just standing near one: a long shot on an interval
        if (target.tickCount % Config.SLIPPERY_CHECK_INTERVAL.get() != 0) {
            return;
        }
        if (target.getRandom().nextInt(100) < Config.SLIPPERY_STANDING_CHANCE.get()) {
            slip(target, edge);
        }
    }

    /** the guaranteed one, vanilla's holding you back and this counts down till it doesnt */
    private void crouchingOverEdge(ServerPlayer target, Vec3 edge) {
        UUID id = target.getUUID();
        int limit = CROUCH_LIMIT.computeIfAbsent(id, key -> {
            int min = Config.SLIPPERY_CROUCH_MIN_TICKS.get();
            int max = Math.max(min, Config.SLIPPERY_CROUCH_MAX_TICKS.get());
            return min + target.getRandom().nextInt(max - min + 1);
        });
        // slick feet synergy with ice skates: half the grace
        if (com.oliver.witchmod.synergy.Synergies.SLICK_FEET.activeFor(target)) {
            limit = Math.max(1, limit / 2);
        }
        int elapsed = CROUCH_TICKS.merge(id, 1, Integer::sum);
        if (elapsed >= limit) {
            slip(target, edge);
            clear(target);
        }
    }

    private void slip(ServerPlayer target, Vec3 edge) {
        ServerLevel level = target.serverLevel();
        Vec3 away = edge.subtract(target.position());
        Vec3 push = new Vec3(away.x, 0.0, away.z);
        if (push.lengthSqr() < 1.0E-4) {
            return;
        }
        push = push.normalize().scale(Config.SLIPPERY_PUSH_FORCE.get());

        target.setDeltaMovement(target.getDeltaMovement()
.add(push.x, Config.SLIPPERY_PUSH_LIFT.get(), push.z));
        // or the server never sends the velocity and nothing moves
        target.hurtMarked = true;
        target.hasImpulse = true;

        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                WitchModSounds.SLIPPERY_SLIDE.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        level.sendParticles(ParticleTypes.SNOWFLAKE,
                target.getX(), target.getY() + 0.1, target.getZ(), 12, 0.25, 0.05, 0.25, 0.02);

        markDiscoveredByVictim(target);
    }

    /** a real drop, or something nasty at foot level */
    @Nullable
    private static Vec3 findEdge(ServerPlayer target) {
        ServerLevel level = target.serverLevel();
        BlockPos origin = target.blockPosition();
        Vec3 from = target.position();

        Vec3 best = null;
        double bestDistance = Double.MAX_VALUE;

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos column = origin.offset(dx, 0, dz);
                if (!isDrop(level, column) && !isHazard(level, column)) {
                    continue;
                }
                Vec3 centre = Vec3.atCenterOf(column);
                double distance = new Vec3(centre.x - from.x, 0.0, centre.z - from.z).lengthSqr();
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = centre;
                }
            }
        }
        return best;
    }

    private static boolean isDrop(ServerLevel level, BlockPos column) {
        if (!level.getBlockState(column).getCollisionShape(level, column).isEmpty()) {
            return false;  // a block at foot height, that's a step not a ledge
        }
        for (int dy = 1; dy <= Config.SLIPPERY_LEDGE_DROP_MIN.get(); dy++) {
            BlockPos below = column.below(dy);
            if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static boolean isHazard(ServerLevel level, BlockPos column) {
        for (int dy = 0; dy >= -1; dy--) {
            BlockPos pos = column.offset(0, dy, 0);
            if (level.getFluidState(pos).is(FluidTags.LAVA)) {
                return true;
            }
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE) || state.is(Blocks.MAGMA_BLOCK)
                    || state.is(Blocks.CACTUS) || state.is(Blocks.POWDER_SNOW)
                    || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE)
                    || state.is(Blocks.POINTED_DRIPSTONE)) {
                return true;
            }
            if ((state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)) && state.getValue(CampfireBlock.LIT)) {
                return true;
            }
        }
        return false;
    }
}
