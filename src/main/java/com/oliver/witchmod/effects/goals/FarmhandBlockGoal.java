package com.oliver.witchmod.effects.goals;

import java.util.EnumSet;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.EffectManager;
import com.oliver.witchmod.effects.Curses;

/**
 * farmhand's "get in the way" ai. stands on whatever block you're looking at or crowds round you. repaths
 * conservatively so a big herd doesnt eat the server
 */
public final class FarmhandBlockGoal extends Goal {
    /** slow safety refresh, real repaths come from the target moving */
    private static final int PATH_REFRESH_TICKS = 20;
    private static final double REPATH_DISTANCE_SQR = 2.25;  // 1.5 blocks
    private static final double CROSSHAIR_REACH = 5.0;
    private static final double GOLDEN_ANGLE = 2.399963;  // spreads slots evenly round the player
    private static final ResourceLocation SPEED_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "farmhand_speed");

    private final Mob mob;
    private final ServerPlayer target;
    private Vec3 pathedTo;
    private int refreshCooldown;

    public FarmhandBlockGoal(Mob mob, ServerPlayer target) {
        this.mob = mob;
        this.target = target;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** the serverplayer object changes on respawn, so compare uuids not references */
    public boolean isTargeting(ServerPlayer player) {
        return this.target == player;
    }

    @Override
    public boolean canUse() {
        if (target.isRemoved() || !target.isAlive() || target.level() != mob.level()) {
            return false;
        }
        if (!EffectManager.isActive(target, Curses.FARMHAND)) {
            return false;  // curse ended, lose interest
        }
        double leash = Config.FARMHAND_RADIUS.get() + 8.0;
        return mob.distanceToSqr(target) <= leash * leash;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        refreshCooldown = 0;
        pathedTo = null;
        // a real speed boost, a cow at base speed just cant keep up
        AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && !speed.hasModifier(SPEED_MODIFIER_ID)) {
            speed.addOrUpdateTransientModifier(new AttributeModifier(SPEED_MODIFIER_ID,
                    Config.FARMHAND_SPEED_BONUS.get(), AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
        pathedTo = null;
        AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(SPEED_MODIFIER_ID);
        }
    }

    @Override
    public void tick() {
        mob.getLookControl().setLookAt(target, 30.0F, 30.0F);

        Vec3 goal = chooseDestination();
        double speed = Config.FARMHAND_NAV_SPEED.get();
        PathNavigation nav = mob.getNavigation();

        boolean destinationMoved = pathedTo == null || pathedTo.distanceToSqr(goal) > REPATH_DISTANCE_SQR;
        boolean pathFinished = nav.isDone();
        if (destinationMoved || pathFinished || --refreshCooldown <= 0) {
            refreshCooldown = PATH_REFRESH_TICKS;
            pathedTo = goal;
            nav.moveTo(goal.x, goal.y, goal.z, speed);
        }

        // path done, amble the last bit ourselves
        if (nav.isDone()) {
            mob.getMoveControl().setWantedPosition(goal.x, goal.y, goal.z, speed);
        }
    }

    private Vec3 chooseDestination() {
        if ((mob.getId() % 4) == 0) {
            Vec3 aim = crosshairTarget();
            if (aim != null) {
                return aim;
            }
        }
        // concentric rings so a herd nests instead of fighting for one spot
        double angle = mob.getId() * GOLDEN_ANGLE;
        double ring = Config.FARMHAND_SURROUND_RADIUS.get() + (mob.getId() % 3) * 0.5;
        return target.position().add(Math.cos(angle) * ring, 0.0, Math.sin(angle) * ring);
    }

    private Vec3 crosshairTarget() {
        Vec3 eye = target.getEyePosition();
        Vec3 end = eye.add(target.getViewVector(1.0F).scale(CROSSHAIR_REACH));
        BlockHitResult hit = target.level().clip(
                new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, target));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return null;  // looking at the sky, nothing to stand on
        }
        BlockPos p = hit.getBlockPos();
        return Vec3.atBottomCenterOf(p.above());  // stand where the next block would go
    }

}
