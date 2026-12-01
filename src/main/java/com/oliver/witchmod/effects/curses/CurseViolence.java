package com.oliver.witchmod.effects.curses;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.data.EffectState;

/**
 * sudden unprovoked violent urges. your hand goes for whoever's nearby on its own using vanilla's real attack, so
 * enchants, crits, sweeps all apply. looking straight at someone can set it off instantly, otherwise it builds and
 * hijacks your camera onto a victim. it prefers shoves that end badly
 */
public final class CurseViolence extends Effect {
    /** vanilla's attack ticker, protected so reflection it is */
    @Nullable
    private static final Field ATTACK_STRENGTH_TICKER = resolveAttackStrengthTicker();

    /** {swings left, ticks till next} */
    private static final Map<UUID, int[]> FLURRIES = EffectState.session("violence/flurries");

    private static final Map<Integer, long[]> HAZARD_PERCHES = new HashMap<>();

    private static final int HAZARD_TRACK_INTERVAL = 5;
    private static final int HAZARD_PERCH_FORGET_TICKS = 40;
    private static final double TNT_DANGER_RADIUS = 3.0;

    public CurseViolence() {
        super(EffectCategory.CURSE, EffectCostTier.MODERATE, 45, () -> Items.IRON_SWORD);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public String debugForce(ServerPlayer target, String arg) {
        LivingEntity victim = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity e : target.serverLevel().getEntitiesOfClass(LivingEntity.class,
                target.getBoundingBox().inflate(6.0), e -> e != target && e.isAlive())) {
            double d = e.distanceToSqr(target);
            if (d < best) {
                best = d;
                victim = e;
            }
        }
        if (victim == null) {
            return "nothing in range to swing at";
        }
        swingAt(target, victim, true);
        return "forced a swing at " + victim.getName().getString();
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.VIOLENCE_LAST_SWING, target.serverLevel().getGameTime());
    }

    @Override
    public void onRemove(ServerPlayer target) {
        FLURRIES.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        long now = target.serverLevel().getGameTime();

        if (now % HAZARD_TRACK_INTERVAL == 0) {
            trackHazardPerches(target, now);
        }
        if (continueFlurry(target)) {
            return;
        }
        if (!EffectUtil.every(ticksRemaining, Config.VIOLENCE_CHECK_INTERVAL_TICKS.get())) {
            return;
        }

        // 1. looking at someone: instant, no ramp, no camera hijack
        LivingEntity looked = entityInSight(target);
        if (looked != null) {
            int chance = shoveEndsBadly(target, looked)
                    ? Config.VIOLENCE_SIGHT_HAZARD_CHANCE_PERCENT.get()
                    : Config.VIOLENCE_SIGHT_CHANCE_PERCENT.get();
            if (target.getRandom().nextInt(100) < chance) {
                swingAt(target, looked, false);
                return;
            }
        }

        // 2. otherwise an impulsive urge that ramps and grabs the camera
        LivingEntity victim = pickVictim(target);
        if (victim == null) {
            return;
        }
        if (target.getRandom().nextInt(100) < impulsiveChance(target, now)) {
            swingAt(target, victim, true);
        }
    }

    private static int impulsiveChance(ServerPlayer player, long now) {
        if (hasSustainedHazardPerch(player)) {
            return Config.VIOLENCE_IMPULSIVE_HAZARD_CHANCE_PERCENT.get();
        }
        double seconds = Math.max(0.0, (now - player.getData(WitchModAttachments.VIOLENCE_LAST_SWING)) / 20.0);
        double chance = Config.VIOLENCE_IMPULSIVE_BASE_CHANCE_PERCENT.get()
                + Config.VIOLENCE_IMPULSIVE_RAMP_PER_SECOND.get() * seconds;
        // frenzy synergy with berserker: goes off far more, feeds free stacks
        double cap = Config.VIOLENCE_IMPULSIVE_CAP_PERCENT.get();
        if (com.oliver.witchmod.synergy.Synergies.FRENZY.activeFor(player)) {
            double mult = Config.VIOLENCE_FRENZY_CHANCE_MULT.get();
            chance *= mult;
            cap = Math.min(100.0, cap * mult);
        }
        return (int) Math.min(cap, chance);
    }

    private boolean continueFlurry(ServerPlayer target) {
        int[] flurry = FLURRIES.get(target.getUUID());
        if (flurry == null) {
            return false;
        }
        if (--flurry[1] > 0) {
            return true;
        }

        LivingEntity victim = pickVictim(target);
        if (victim != null) {
            swingAt(target, victim, !isLookingAt(target, victim));
        } else {
            target.swing(InteractionHand.MAIN_HAND, true);  // nothing left to hit, flail anyway
        }

        if (--flurry[0] <= 0) {
            FLURRIES.remove(target.getUUID());
        } else {
            flurry[1] = Config.VIOLENCE_MULTI_HIT_SPACING_TICKS.get();
        }
        return true;
    }

    private void swingAt(ServerPlayer player, LivingEntity victim, boolean hijackCamera) {
        if (hijackCamera) {
            // a real camera move, lookat sends the packet so the client turns
            player.lookAt(EntityAnchorArgument.Anchor.EYES, victim, EntityAnchorArgument.Anchor.EYES);
        }
        player.swing(InteractionHand.MAIN_HAND, true);

        int ticker = readAttackTicker(player);
        if (Config.VIOLENCE_FULL_STRENGTH_SWINGS.get()) {
            // land it as a properly timed swing, not a limp mid-cooldown tap
            writeAttackTicker(player, (int) Math.ceil(player.getCurrentItemAttackStrengthDelay()));
        }
        player.attack(victim);  // vanilla: damage, enchants, knockback, crits, sweeping, sounds
        // attack() resets the cooldown itself, so the swing costs your next hit by default
        if (Config.VIOLENCE_REFUNDS_ATTACK_COOLDOWN.get() && ticker >= 0) {
            writeAttackTicker(player, ticker);
        }

        player.setData(WitchModAttachments.VIOLENCE_LAST_SWING, player.serverLevel().getGameTime());
        markDiscoveredByVictim(player);

        if (player.getRandom().nextInt(100) < Config.VIOLENCE_MULTI_HIT_CHANCE_PERCENT.get()
                && !FLURRIES.containsKey(player.getUUID())) {
            int min = Config.VIOLENCE_MULTI_HIT_MIN.get();
            int max = Math.max(min, Config.VIOLENCE_MULTI_HIT_MAX.get());
            int extra = min + player.getRandom().nextInt(max - min + 1);
            FLURRIES.put(player.getUUID(), new int[] {extra, Config.VIOLENCE_MULTI_HIT_SPACING_TICKS.get()});
        }
    }

    // targeting

    private static List<LivingEntity> candidates(ServerPlayer player) {
        double range = Config.VIOLENCE_TARGET_RANGE.get();
        return player.serverLevel().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(range),
                e -> e != player && e.isAlive() && e.isAttackable()
                        && !(e instanceof Player other && (other.isCreative() || other.isSpectator()))
                        && player.distanceTo(e) <= range);  // the inflated box has corners, keep it a real radius
    }

    @Nullable
    private static LivingEntity entityInSight(ServerPlayer player) {
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates(player)) {
            if (!isLookingAt(player, candidate)) {
                continue;
            }
            double distance = player.distanceTo(candidate);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    private static boolean isLookingAt(ServerPlayer player, LivingEntity candidate) {
        Vec3 toward = candidate.getEyePosition().subtract(player.getEyePosition());
        if (toward.lengthSqr() < 1.0E-6) {
            return true;
        }
        double cosAngle = player.getLookAngle().normalize().dot(toward.normalize());
        return cosAngle >= Math.cos(Math.toRadians(Config.VIOLENCE_SIGHT_CONE_DEGREES.get()))
                && player.hasLineOfSight(candidate);
    }

    @Nullable
    private static LivingEntity pickVictim(ServerPlayer player) {
        List<LivingEntity> pool = candidates(player);
        if (pool.isEmpty()) {
            return null;
        }
        // every so often it just lashes out at anyone for variety
        if (player.getRandom().nextInt(100) < Config.VIOLENCE_RANDOM_TARGET_CHANCE_PERCENT.get()) {
            return pool.get(player.getRandom().nextInt(pool.size()));
        }

        LivingEntity best = null;
        int bestTier = -1;
        double bestScore = -1.0;

        for (LivingEntity candidate : pool) {
            boolean lethalShove = shoveEndsBadly(player, candidate);
            int tier = priorityTier(candidate, lethalShove);

            double score = 1.0 / (1.0 + player.distanceTo(candidate));  // nearest first within the tier
            if (candidate instanceof Player) {
                score *= Config.VIOLENCE_PLAYER_PRIORITY_MULTIPLIER.get();
            }
            if (lethalShove) {
                score *= Config.VIOLENCE_HAZARD_BIAS_MULTIPLIER.get();
            }

            if (tier > bestTier || (tier == bestTier && score > bestScore)) {
                bestTier = tier;
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    /** tiers so the guarantees actually hold, weights cant promise anything */
    private static int priorityTier(LivingEntity candidate, boolean lethalShove) {
        boolean wounded = candidate.getHealth()
                <= candidate.getMaxHealth() * (Config.VIOLENCE_LOW_HEALTH_PERCENT.get() / 100.0F);

        int tier = 0;
        if (lethalShove) {
            tier += 4;
        }
        if (wounded) {
            tier += 2;
        }
        if (candidate instanceof Player) {
            tier += 1;
        }
        return tier;
    }

    // hazards

    private static void trackHazardPerches(ServerPlayer player, long now) {
        for (LivingEntity candidate : candidates(player)) {
            if (isPerchedDangerously(player.serverLevel(), candidate)) {
                long[] perch = HAZARD_PERCHES.get(candidate.getId());
                if (perch == null) {
                    HAZARD_PERCHES.put(candidate.getId(), new long[] {now, now});
                } else {
                    perch[1] = now;
                }
            } else {
                HAZARD_PERCHES.remove(candidate.getId());
            }
        }
        // drop stale stuff so the map cant grow forever
        HAZARD_PERCHES.values().removeIf(perch -> now - perch[1] > HAZARD_PERCH_FORGET_TICKS);
    }

    private static boolean hasSustainedHazardPerch(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        int sustain = Config.VIOLENCE_HAZARD_SUSTAIN_TICKS.get();
        for (LivingEntity candidate : candidates(player)) {
            long[] perch = HAZARD_PERCHES.get(candidate.getId());
            if (perch != null && now - perch[0] >= sustain) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPerchedDangerously(ServerLevel level, LivingEntity entity) {
        BlockPos at = entity.blockPosition();
        if (litTntNear(level, entity.position())) {
            return true;
        }
        if (isNasty(level, at) || isNasty(level, at.below())) {
            return true;
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos side = at.relative(dir);
            if (isNasty(level, side) || isNasty(level, side.below()) || isDrop(level, side)) {
                return true;
            }
        }
        return false;
    }

    private static boolean shoveEndsBadly(ServerPlayer player, LivingEntity victim) {
        Vec3 away = victim.position().subtract(player.position());
        if (away.horizontalDistanceSqr() < 1.0E-4) {
            return false;
        }
        Vec3 direction = new Vec3(away.x, 0.0, away.z).normalize();
        ServerLevel level = player.serverLevel();

        for (int step = 1; step <= Config.VIOLENCE_HAZARD_SHOVE_DISTANCE.get(); step++) {
            Vec3 spot = victim.position().add(direction.scale(step));
            BlockPos pos = BlockPos.containing(spot);
            if (isNasty(level, pos) || isNasty(level, pos.below()) || isDrop(level, pos)
                    || litTntNear(level, spot)) {
                return true;
            }
        }
        return false;
    }

    /** lit tnt's an entity, the block scan would never see it */
    private static boolean litTntNear(ServerLevel level, Vec3 spot) {
        return !level.getEntitiesOfClass(PrimedTnt.class, new AABB(spot, spot).inflate(TNT_DANGER_RADIUS)).isEmpty();
    }

    private static boolean isNasty(ServerLevel level, BlockPos pos) {
        if (level.getFluidState(pos).is(FluidTags.LAVA)) {
            return true;
        }
        BlockState state = level.getBlockState(pos);
        return state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CACTUS) || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.POINTED_DRIPSTONE);
    }

    private static boolean isDrop(ServerLevel level, BlockPos pos) {
        for (int depth = 0; depth <= Config.VIOLENCE_LEDGE_DROP_MIN.get(); depth++) {
            if (!level.getBlockState(pos.below(depth)).isAir()) {
                return false;
            }
        }
        return true;
    }

    // attack cooldown plumbing

    private static int readAttackTicker(ServerPlayer player) {
        if (ATTACK_STRENGTH_TICKER == null) {
            return -1;
        }
        try {
            return ATTACK_STRENGTH_TICKER.getInt(player);
        } catch (IllegalAccessException e) {
            return -1;
        }
    }

    private static void writeAttackTicker(ServerPlayer player, int value) {
        if (ATTACK_STRENGTH_TICKER == null) {
            return;
        }
        try {
            ATTACK_STRENGTH_TICKER.setInt(player, value);
        } catch (IllegalAccessException ignored) {
            // non-fatal, the swing happened, we just couldnt set the charge
        }
    }

    @Nullable
    private static Field resolveAttackStrengthTicker() {
        try {
            Field field = LivingEntity.class.getDeclaredField("attackStrengthTicker");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException e) {
            WitchMod.LOGGER.warn("[Violence] Could not access attackStrengthTicker; forced swings may land "
                    + "at partial strength.", e);
            return null;
        }
    }
}
