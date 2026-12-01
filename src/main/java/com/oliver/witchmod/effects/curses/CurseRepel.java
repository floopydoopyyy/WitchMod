package com.oliver.witchmod.effects.curses;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;

/**
 * your stuff wants nothing to do with you. drops and xp near you slowly slide away (slow enough to chase) toward the
 * nastiest thing they can reach, but only ever in a direction still away from you
 */
public final class CurseRepel extends Effect {
    public CurseRepel() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 25, () -> Items.WATER_BUCKET);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        ServerLevel level = target.serverLevel();
        AABB area = target.getBoundingBox().inflate(Config.REPEL_RADIUS.get());
        int budget = Config.REPEL_MAX_ENTITIES.get();
        boolean movedAny = false;

        for (Entity entity : level.getEntitiesOfClass(Entity.class, area,
                e -> (e instanceof ItemEntity || e instanceof ExperienceOrb) && e.onGround())) {
            if (budget-- <= 0) {
                break;
            }
            if (slideAway(level, target, entity)) {
                movedAny = true;
            }
        }
        if (movedAny) {
            markDiscoveredByVictim(target);
        }
    }

    private static boolean slideAway(ServerLevel level, ServerPlayer target, Entity entity) {
        Vec3 away = entity.position().subtract(target.position());
        Vec3 awayFlat = new Vec3(away.x, 0.0, away.z);
        if (awayFlat.lengthSqr() < 1.0E-4) {
            // right on the player, shove it off randomly
            double a = target.getRandom().nextDouble() * Math.PI * 2.0;
            awayFlat = new Vec3(Math.cos(a), 0.0, Math.sin(a));
        }
        Vec3 awayDir = awayFlat.normalize();

        Vec3 dir = steerDirection(level, entity, awayDir);
        double speed = Config.REPEL_SPEED.get();
        Vec3 v = entity.getDeltaMovement();
        entity.setDeltaMovement(dir.x * speed, v.y, dir.z * speed);
        entity.hasImpulse = true;  // make sure the velocity syncs
        return true;
    }

    private static Vec3 steerDirection(ServerLevel level, Entity entity, Vec3 awayDir) {
        double scan = Config.REPEL_HAZARD_SCAN_RADIUS.get();
        Vec3 pos = entity.position();

        Vec3 tnt = towardNearestEntity(level, entity, awayDir, PrimedTnt.class, scan);
        if (tnt != null) {
            return tnt;
        }
        Vec3 lava = towardNearestBlock(level, pos, awayDir, scan, true);
        if (lava != null) {
            return lava;
        }
        Vec3 cactus = towardNearestBlock(level, pos, awayDir, scan, false);
        if (cactus != null) {
            return cactus;
        }
        Vec3 ledge = towardLedge(level, entity.blockPosition(), awayDir);
        if (ledge != null) {
            return ledge;
        }
        Vec3 player = towardNearestEntity(level, entity, awayDir, Player.class, scan);
        if (player != null) {
            return player;
        }
        return awayDir;
    }

    @Nullable
    private static Vec3 towardNearestEntity(ServerLevel level, Entity item, Vec3 awayDir,
                                            Class<? extends Entity> type, double radius) {
        Vec3 best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity e : level.getEntitiesOfClass(type, item.getBoundingBox().inflate(radius), e -> e != item && e.isAlive())) {
            Vec3 toward = flatDirTo(item.position(), e.position());
            if (toward == null || toward.dot(awayDir) <= 0.0) {
                continue;  // would drag it back toward you, not allowed
            }
            double d = e.distanceToSqr(item);
            if (d < bestDist) {
                bestDist = d;
                best = toward;
            }
        }
        return best;
    }

    /** coarse grid scan */
    @Nullable
    private static Vec3 towardNearestBlock(ServerLevel level, Vec3 itemPos, Vec3 awayDir, double radius, boolean lava) {
        Vec3 best = null;
        double bestDist = Double.MAX_VALUE;
        int r = (int) Math.ceil(radius);
        BlockPos origin = BlockPos.containing(itemPos);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -2; dy <= 1; dy++) {
                    BlockPos p = origin.offset(dx, dy, dz);
                    boolean match = lava ? level.getFluidState(p).is(FluidTags.LAVA)
                            : level.getBlockState(p).is(Blocks.CACTUS);
                    if (!match) {
                        continue;
                    }
                    Vec3 toward = flatDirTo(itemPos, Vec3.atCenterOf(p));
                    if (toward == null || toward.dot(awayDir) <= 0.0) {
                        continue;
                    }
                    double d = p.distToCenterSqr(itemPos.x, itemPos.y, itemPos.z);
                    if (d < bestDist) {
                        bestDist = d;
                        best = toward;
                    }
                }
            }
        }
        return best;
    }

    @Nullable
    private static Vec3 towardLedge(ServerLevel level, BlockPos itemPos, Vec3 awayDir) {
        Vec3 best = null;
        double bestAlign = 0.0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            Vec3 dir = new Vec3(d.getStepX(), 0.0, d.getStepZ());
            double align = dir.dot(awayDir);
            if (align <= 0.0) {
                continue;  // that way's back toward you
            }
            if (isDrop(level, itemPos.relative(d)) && align > bestAlign) {
                bestAlign = align;
                best = dir;
            }
        }
        return best;
    }

    private static boolean isDrop(ServerLevel level, BlockPos pos) {
        for (int depth = 0; depth <= Config.REPEL_LEDGE_DROP_MIN.get(); depth++) {
            if (!level.getBlockState(pos.below(depth)).getCollisionShape(level, pos.below(depth)).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Nullable
    private static Vec3 flatDirTo(Vec3 from, Vec3 to) {
        Vec3 flat = new Vec3(to.x - from.x, 0.0, to.z - from.z);
        return flat.lengthSqr() < 1.0E-4 ? null : flat.normalize();
    }
}
