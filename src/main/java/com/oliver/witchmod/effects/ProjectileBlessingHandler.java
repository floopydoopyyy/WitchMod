package com.oliver.witchmod.effects;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.EffectManager;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * shared projectile code for the archery blessings. dexterous draws faster, hawk guy homes, forgiveness gets a bigger
 * hitbox
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class ProjectileBlessingHandler {
    private ProjectileBlessingHandler() {}

    @SubscribeEvent
    static void onUseTick(LivingEntityUseItemEvent.Tick event) {
        if (!(event.getEntity() instanceof Player player)
                || player.getData(WitchModAttachments.DEXTEROUS_ACTIVE) < 0) {
            return;
        }
        // dexterous: quicker bow/crossbow, and quicker eating, drinking and shield raising
        net.minecraft.world.item.UseAnim anim = event.getItem().getUseAnimation();
        boolean speedUp = event.getItem().getItem() instanceof BowItem
                || event.getItem().getItem() instanceof CrossbowItem
                || anim == net.minecraft.world.item.UseAnim.EAT
                || anim == net.minecraft.world.item.UseAnim.DRINK
                || anim == net.minecraft.world.item.UseAnim.BLOCK;
        if (speedUp) {
            int extra = Config.DEXTEROUS_CHARGE_SPEEDUP_TICKS.get();
            if (extra > 0) {
                event.setDuration(Math.max(0, event.getDuration() - extra));
            }
        }
    }

    @SubscribeEvent
    static void onProjectileTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Projectile projectile) || projectile.level().isClientSide()) {
            return;
        }
        // forgiveness: bigger effective hitbox on your projectiles
        if (projectile.getDeltaMovement().lengthSqr() > 0.02 * 0.02
                && projectile.getOwner() instanceof ServerPlayer shooter
                && EffectManager.isActive(shooter, Blessings.FORGIVENESS)) {
            LivingEntity near = forgivenessTarget(projectile, shooter);
            if (near != null) {
                steer(projectile, near.getBoundingBox().getCenter(), Config.FORGIVENESS_PROJECTILE_STEER.get());
                Blessings.FORGIVENESS.get().markDiscoveredByVictim(shooter);
            }
        }
        int targetId = projectile.getData(WitchModAttachments.HAWKGUY_TARGET);
        if (targetId < 0) {
            return;
        }
        // landed or stuck, drop the mark
        if (projectile.getDeltaMovement().lengthSqr() < 0.02 * 0.02) {
            projectile.setData(WitchModAttachments.HAWKGUY_TARGET, -1);
            return;
        }
        Entity target = ((ServerLevel) projectile.level()).getEntity(targetId);
        double maxRange = Config.HAWKGUY_MAX_HOMING_RANGE.get();
        double distSqr = target == null ? 0.0 : projectile.distanceToSqr(target);
        if (target == null || !target.isAlive() || distSqr > maxRange * maxRange) {
            projectile.setData(WitchModAttachments.HAWKGUY_TARGET, -1);
            return;
        }
        // homing gets way more blatant the further it is from the target
        hawkSteer(projectile, target, hawkGuyHomingStrength(Math.sqrt(distSqr)));
    }

    /** aims at a part of the target it can actually see */
    private static void hawkSteer(Projectile projectile, Entity target, double strength) {
        Vec3 from = projectile.position();
        net.minecraft.world.phys.AABB box = target.getBoundingBox();
        Vec3 aim = null;
        for (Vec3 point : new Vec3[] {box.getCenter(), new Vec3(box.getCenter().x, box.maxY - 0.15, box.getCenter().z),
                new Vec3(box.getCenter().x, box.minY + 0.2, box.getCenter().z)}) {
            if (clear(projectile, from, point)) {
                aim = point;
                break;
            }
        }
        if (aim == null) {
            return;  // behind cover, fly on as fired
        }
        Vec3 before = projectile.getDeltaMovement();
        double speed = before.length();
        if (speed < 1.0E-3) {
            return;
        }
        // would the bend hit a block the straight path wouldnt
        Vec3 lookAhead = before.normalize().scale(Math.max(1.5, speed * 3.0));
        boolean straightClear = clear(projectile, from, from.add(lookAhead));
        for (double s = strength; s > 0.02; s *= 0.5) {
            Vec3 toTarget = aim.subtract(from);
            Vec3 aimed = before.normalize().lerp(toTarget.normalize(), s);
            if (aimed.lengthSqr() < 1.0E-6) {
                return;
            }
            Vec3 heading = aimed.normalize();
            if (!straightClear || clear(projectile, from, from.add(heading.scale(lookAhead.length())))) {
                faceVelocity(projectile, heading.scale(speed));
                return;
            }
        }
    }

    private static boolean clear(Projectile projectile, Vec3 a, Vec3 b) {
        return projectile.level().clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile)).getType()
                == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    private static double hawkGuyHomingStrength(double distance) {
        double near = Config.HAWKGUY_HOMING_STRENGTH.get();
        double far = Config.HAWKGUY_HOMING_STRENGTH_FAR.get();
        double nearDist = Config.HAWKGUY_HOMING_NEAR_DISTANCE.get();
        double farDist = Math.max(nearDist + 1.0, Config.HAWKGUY_HOMING_FAR_DISTANCE.get());
        double t = Mth.clamp((distance - nearDist) / (farDist - nearDist), 0.0, 1.0);
        return Mth.lerp(t, near, far);
    }

    private static LivingEntity forgivenessTarget(Projectile p, ServerPlayer shooter) {
        Vec3 vel = p.getDeltaMovement();
        double speed = vel.length();
        if (speed < 1.0E-4) {
            return null;
        }
        Vec3 pos = p.position();
        // a few ticks of travel ahead, fast arrows cover ~3 blocks a tick
        double lookAhead = Math.max(2.5, speed * Config.FORGIVENESS_PROJECTILE_LOOKAHEAD_TICKS.get());
        Vec3 to = pos.add(vel.normalize().scale(lookAhead));
        double baseInflate = Config.FORGIVENESS_HITBOX_INFLATE.get();
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(lookAhead + 1.0),
                e -> e != shooter && e.isAlive() && e.isPickable() && !e.isSpectator())) {
            double inf = Math.max(baseInflate, e.getBbWidth() * 0.2);
            if (e.getBoundingBox().inflate(inf).clip(pos, to).isPresent()) {
                double d = e.distanceToSqr(pos);
                if (d < bestD) {
                    bestD = d;
                    best = e;
                }
            }
        }
        return best;
    }

    public static LivingEntity acquireTarget(ServerLevel level, ServerPlayer shooter) {
        double range = Config.HAWKGUY_ACQUIRE_RANGE.get();
        double cosCone = Math.cos(Math.toRadians(Config.HAWKGUY_ACQUIRE_CONE.get()));
        Vec3 eye = shooter.getEyePosition();
        Vec3 look = shooter.getLookAngle();

        LivingEntity best = null;
        double bestDot = cosCone;
        AABB box = shooter.getBoundingBox().inflate(range);
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != shooter && e.isAlive() && e.isPickable() && !e.isSpectator())) {
            Vec3 toTarget = candidate.getBoundingBox().getCenter().subtract(eye);
            double dist = toTarget.length();
            if (dist > range || dist < 1.0E-3) {
                continue;
            }
            double dot = toTarget.scale(1.0 / dist).dot(look);
            if (dot > bestDot && hasLineOfSight(level, shooter, eye, candidate)) {
                bestDot = dot;
                best = candidate;
            }
        }
        return best;
    }

    private static boolean hasLineOfSight(ServerLevel level, ServerPlayer shooter, Vec3 eye, LivingEntity target) {
        Vec3 targetCentre = target.getBoundingBox().getCenter();
        return level.clip(new ClipContext(eye, targetCentre, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, shooter)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    private static void steer(Projectile projectile, Vec3 point, double strength) {
        Vec3 velocity = projectile.getDeltaMovement();
        double speed = velocity.length();
        if (speed < 1.0E-3) {
            return;
        }
        Vec3 toTarget = point.subtract(projectile.position());
        if (toTarget.lengthSqr() < 1.0E-4) {
            return;
        }
        Vec3 aimed = velocity.normalize().lerp(toTarget.normalize(), strength);
        if (aimed.lengthSqr() < 1.0E-6) {
            return;
        }
        faceVelocity(projectile, aimed.normalize().scale(speed));
    }

    /** set velocity and point the model where it's going, or it flies sideways */
    public static void faceVelocity(Projectile projectile, Vec3 result) {
        projectile.setDeltaMovement(result);
        projectile.hasImpulse = true;
        projectile.setYRot((float) (Mth.atan2(result.x, result.z) * (180.0 / Math.PI)));
        projectile.setXRot((float) (Mth.atan2(result.y, result.horizontalDistance()) * (180.0 / Math.PI)));
        projectile.yRotO = projectile.getYRot();
        projectile.xRotO = projectile.getXRot();
    }
}
