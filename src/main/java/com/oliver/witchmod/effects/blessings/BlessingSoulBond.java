package com.oliver.witchmod.effects.blessings;

import java.util.Comparator;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModMobEffects;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.minecraft.world.phys.Vec3;
import com.oliver.witchmod.data.WitchModDamageTypes;
import com.oliver.witchmod.data.EffectState;

/**
 * you're spiritually tethered to whoever's nearest. they take a share of every hit you take, in your place. they dont
 * get a say
 */
public final class BlessingSoulBond extends Effect {
    private static final Map<UUID, Integer> BOUND = EffectState.session("soul_bond/bound");

    public static final DustParticleOptions GOLD =
            new DustParticleOptions(new Vector3f(1.0F, 0.82F, 0.24F), 1.0F);

    public BlessingSoulBond() {
        // moved off the totem onto the enchanted golden apple, oliver's call
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 63, () -> Items.GOLD_BLOCK);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Nullable
    public static LivingEntity boundEntity(ServerLevel level, ServerPlayer caster) {
        Integer id = BOUND.get(caster.getUUID());
        if (id == null) {
            return null;
        }
        return level.getEntity(id) instanceof LivingEntity living && living.isAlive() ? living : null;
    }

    @Override
    public void onRemove(ServerPlayer target) {
        clearBound(target.serverLevel(), target);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        ServerLevel level = target.serverLevel();

        // the bond sticks, only re-picks once the current one's gone or out of range
        if (ticksRemaining % Config.SOULBOND_REBIND_INTERVAL.get() == 0) {
            LivingEntity current = boundEntity(level, target);
            double radius = Config.SOULBOND_RADIUS.get();
            boolean stillValid = current != null && current.distanceToSqr(target) <= radius * radius;
            if (!stillValid) {
                if (current != null) {
                    current.removeEffect(WitchModMobEffects.SOUL_BOUND);
                }
                LivingEntity nearest = findNearest(level, target);
                if (nearest != null) {
                    BOUND.put(target.getUUID(), nearest.getId());
                } else {
                    BOUND.remove(target.getUUID());
                }
            }
        }

        LivingEntity bound = boundEntity(level, target);
        if (bound != null) {
            int refresh = Config.SOULBOND_REBIND_INTERVAL.get() + 40;
            bound.addEffect(new MobEffectInstance(WitchModMobEffects.SOUL_BOUND, refresh, 0, false, false, true));
            if (ticksRemaining % Config.SOULBOND_PARTICLE_INTERVAL.get() == 0) {
                emitBondParticles(level, bound);
            }
        }
    }

    @Nullable
    private static LivingEntity findNearest(ServerLevel level, ServerPlayer caster) {
        double radius = Config.SOULBOND_RADIUS.get();
        AABB area = caster.getBoundingBox().inflate(radius);
        return level.getEntitiesOfClass(LivingEntity.class, area, e -> isBindable(e, caster)).stream()
.min(Comparator.comparingDouble(e -> e.distanceToSqr(caster)))
.orElse(null);
    }

    /** anything alive except you, armour stands and spectators */
    private static boolean isBindable(LivingEntity entity, ServerPlayer caster) {
        if (entity == caster || !entity.isAlive() || entity instanceof ArmorStand) {
            return false;
        }
        return !(entity instanceof Player player && player.isSpectator());
    }

    private static void emitBondParticles(ServerLevel level, LivingEntity bound) {
        double y = bound.getY() + bound.getBbHeight() * 0.6;
        level.sendParticles(GOLD, bound.getX(), y, bound.getZ(), 3,
                bound.getBbWidth() * 0.5, bound.getBbHeight() * 0.35, bound.getBbWidth() * 0.5, 0.0);
    }

    private static void clearBound(ServerLevel level, ServerPlayer caster) {
        LivingEntity bound = boundEntity(level, caster);
        if (bound != null) {
            bound.removeEffect(WitchModMobEffects.SOUL_BOUND);
        }
        BOUND.remove(caster.getUUID());
    }

    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        if (event.getSource().is(WitchModDamageTypes.SOUL_BOND)) {
            return;
        }
        ServerLevel level = self.serverLevel();
        LivingEntity bound = boundEntity(level, self);
        if (bound == null || bound == self) {
            return;
        }
        double radius = Config.SOULBOND_RADIUS.get();
        if (bound.distanceToSqr(self) > radius * radius) {
            return;  // only carries while they're actually near
        }
        float shared = (float) (event.getAmount() * Config.SOULBOND_DAMAGE_SHARE.get());
        if (shared <= 0.0F) {
            return;
        }
        event.setAmount(event.getAmount() - shared);
        bound.hurt(WitchModDamageTypes.soulBond(level, self), shared);
        trail(level, self, bound);
        markDiscoveredByVictim(self);
    }

    private static void trail(ServerLevel level, ServerPlayer caster, LivingEntity bound) {
        Vec3 from = caster.getEyePosition();
        Vec3 to = bound.position().add(0.0, bound.getBbHeight() * 0.5, 0.0);
        Vec3 delta = to.subtract(from);
        int points = Math.max(6, (int) (delta.length() * 2.0));
        for (int i = 0; i <= points; i++) {
            Vec3 p = from.add(delta.scale((double) i / points));
            level.sendParticles(GOLD, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }
}
