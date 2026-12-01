package com.oliver.witchmod.effects.blessings;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import net.minecraft.world.entity.projectile.AbstractArrow;
import com.oliver.witchmod.Config;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import com.oliver.witchmod.effects.ProjectileBlessingHandler;
import net.minecraft.world.phys.Vec3;

/**
 * a rock steady quick draw. bows and crossbows are super accurate and charge faster, multishot bunches up, and
 * eating/drinking/shields are quicker. most of it lives in projectileblessinghandler
 */
public final class BlessingDexterous extends Effect {
    public BlessingDexterous() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 28, () -> Items.SPECTRAL_ARROW);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.DEXTEROUS_ACTIVE, 1);  // synced so the client speeds the draw up
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.DEXTEROUS_ACTIVE, -1);
    }

    /** compress toward your aim, not snap to it, keeps a bit of vanilla's spread */
    @Override
    public void onProjectileLaunched(ServerPlayer self, Projectile projectile) {
        if (!(projectile instanceof AbstractArrow) && !(projectile instanceof FireworkRocketEntity)) {
            return;
        }
        Vec3 velocity = projectile.getDeltaMovement();
        double speed = velocity.length();
        if (speed > 1.0E-3) {
            Vec3 look = self.getViewVector(1.0F);
            double retain = Config.DEXTEROUS_SPREAD_RETAIN.get();
            Vec3 compressed = look.lerp(velocity.normalize(), retain);  // look at retain=0, vanilla at retain=1
            if (compressed.lengthSqr() > 1.0E-6) {
                ProjectileBlessingHandler.faceVelocity(projectile, compressed.normalize().scale(speed));
                markDiscoveredByVictim(self);
            }
        }
    }

    /** every arrow of a volley does full damage, clears the hurt invuln after each */
    @Override
    public void onDamagedOther(ServerPlayer self, LivingEntity victim, LivingDamageEvent.Post event) {
        Entity direct = event.getSource().getDirectEntity();
        if (direct instanceof AbstractArrow || direct instanceof FireworkRocketEntity) {
            victim.invulnerableTime = 0;
            victim.hurtTime = 0;
        }
    }
}
