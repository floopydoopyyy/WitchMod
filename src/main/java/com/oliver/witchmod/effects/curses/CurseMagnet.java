package com.oliver.witchmod.effects.curses;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;

/**
 * everything thrown your way finds you. projectiles nearby get bent toward you every tick so near misses curve in.
 * makes fighting at range miserable, which is the point. direction's steered, speed's kept
 */
public final class CurseMagnet extends Effect {
    public CurseMagnet() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 25, () -> Items.LODESTONE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        double radius = Config.MAGNET_RADIUS.get();
        double strength = Config.MAGNET_STEER_STRENGTH.get();
        boolean affectsOwn = Config.MAGNET_AFFECTS_OWN.get();
        int cap = Config.MAGNET_MAX_PROJECTILES.get();

        int steered = 0;
        for (Projectile projectile : target.serverLevel().getEntitiesOfClass(Projectile.class,
                target.getBoundingBox().inflate(radius))) {
            if (steered >= cap) {
                break;
            }
            if (!affectsOwn && isOwnedBy(projectile, target)) {
                continue;
            }
            if (steer(projectile, target, strength)) {
                steered++;
            }
        }
        if (steered > 0) {
            markDiscoveredByVictim(target);
        }

        // harmful stuff creeps toward you too, subtly, so it reads as bad luck
        double hazardPull = Config.MAGNET_HAZARD_PULL.get();
        if (hazardPull > 0.0) {
            for (PrimedTnt tnt : target.serverLevel().getEntitiesOfClass(PrimedTnt.class,
                    target.getBoundingBox().inflate(radius))) {
                Vec3 toVictim = target.position().subtract(tnt.position());
                double d = toVictim.length();
                if (d > 1.5) {  // dont fuss with tnt already on top of you
                    tnt.setDeltaMovement(tnt.getDeltaMovement().add(toVictim.normalize().scale(hazardPull)));
                    tnt.hasImpulse = true;
                    markDiscoveredByVictim(target);
                }
            }
        }

        // magnetic storm synergy with thunder: in a storm under open sky you draw lightning
        net.minecraft.server.level.ServerLevel level = target.serverLevel();
        if (level.isThundering() && level.canSeeSky(target.blockPosition())
                && com.oliver.witchmod.data.EffectUtil.every(ticksRemaining, Config.MAGNET_STORM_INTERVAL.get())
                && target.getRandom().nextInt(100) < Config.MAGNET_STORM_CHANCE.get()
                && com.oliver.witchmod.synergy.Synergies.MAGNETIC_STORM.activeFor(target)) {
            net.minecraft.world.entity.LightningBolt bolt =
                    net.minecraft.world.entity.EntityType.LIGHTNING_BOLT.create(level);
            if (bolt != null) {
                bolt.moveTo(Vec3.atBottomCenterOf(target.blockPosition()));
                level.addFreshEntity(bolt);
                markDiscoveredByVictim(target);
            }
        }
    }

    private static boolean isOwnedBy(Projectile projectile, ServerPlayer target) {
        Entity owner = projectile.getOwner();
        return owner != null && owner.getUUID().equals(target.getUUID());
    }

    private static boolean steer(Projectile projectile, ServerPlayer target, double strength) {
        Vec3 velocity = projectile.getDeltaMovement();
        double speed = velocity.length();
        if (speed < 1.0E-3) {
            return false;  // stuck in a block or not going anywhere
        }
        Vec3 toVictim = target.getEyePosition().subtract(projectile.position());
        if (toVictim.lengthSqr() < 1.0E-4) {
            return false;
        }

        // rotate toward the victim then restore the speed
        Vec3 aimed = velocity.normalize().lerp(toVictim.normalize(), strength);
        if (aimed.lengthSqr() < 1.0E-6) {
            return false;
        }
        Vec3 result = aimed.normalize().scale(speed);
        projectile.setDeltaMovement(result);
        projectile.hasImpulse = true;

        // point it where it's going or arrows fly sideways
        projectile.setYRot((float) (Mth.atan2(result.x, result.z) * (180.0 / Math.PI)));
        projectile.setXRot((float) (Mth.atan2(result.y, result.horizontalDistance()) * (180.0 / Math.PI)));
        projectile.yRotO = projectile.getYRot();
        projectile.xRotO = projectile.getXRot();
        return true;
    }
}
