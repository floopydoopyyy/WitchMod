package com.oliver.witchmod.effects.blessings;

import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.Config;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.minecraft.server.level.ServerPlayer;
import com.oliver.witchmod.synergy.Synergies;
import net.minecraft.world.phys.Vec3;

/**
 * projectiles bounce off you and go home, faster than they came. doesnt home, it's a straight shot at where the shooter
 * was
 */
public final class BlessingReflect extends Effect {
    public BlessingReflect() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 28, () -> Items.TURTLE_HELMET);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onStruckByProjectile(ServerPlayer self, Projectile projectile, ProjectileImpactEvent event) {
        Entity shooter = projectile.getOwner();
        if (shooter == null || shooter == self) {
            return;  // nothing to send it to, and never your own shot
        }
        Vec3 dir = shooter.getEyePosition().subtract(projectile.position());
        if (dir.lengthSqr() < 1.0e-4) {
            return;
        }
        event.setCanceled(true);
        double mult = Config.REFLECT_VELOCITY_MULT.get();
        if (Synergies.DUELISTS.activeFor(self)) {
            mult *= Config.REFLECT_GLADIATOR_VELOCITY_MULT.get();  // duellist's flourish, sends it further
        }
        float speed = (float) (projectile.getDeltaMovement().length() * mult);
        projectile.setOwner(self);
        projectile.shoot(dir.x, dir.y, dir.z, speed, (float) (double) Config.REFLECT_INACCURACY.get());
        // nudged out of your hitbox so it doesnt hit you again on the way out
        Vec3 out = dir.normalize();
        projectile.setPos(self.getX() + out.x, self.getEyeY() + out.y * 0.5, self.getZ() + out.z);
        markDiscoveredByVictim(self);
    }
}
