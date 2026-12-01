package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.data.WitchModSounds;
import com.oliver.witchmod.effects.Curses;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * boing. you're made of rubber: no fall damage, you rebound off everything (client side physics), bump into people and
 * they ping off, hit you and you ping back. jumping repeatedly builds height
 */
public final class CurseBouncy extends Effect {
    /** so a pinned entity isnt launched every tick */
    private static final Map<UUID, Long> BOUNCE_COOLDOWN = EffectState.saved("bouncy/bounce_cooldown", Codec.LONG);
    private static final int BOUNCE_COOLDOWN_TICKS = 8;

    private static final net.minecraft.resources.ResourceLocation JUMP_ID =
            com.oliver.witchmod.data.EffectUtil.modifierId("curse_bouncy_jump");

    public CurseBouncy() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 28, () -> Items.SLIME_BALL);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.BOUNCY_ACTIVE, 1);
        applyJump(target);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.BOUNCY_ACTIVE, -1);
        com.oliver.witchmod.data.EffectUtil.removeModifier(target,
                net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH, JUMP_ID);
    }

    private static void applyJump(ServerPlayer target) {
        var jump = target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH);
        if (jump != null && !jump.hasModifier(JUMP_ID)) {
            jump.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                    JUMP_ID, Config.BOUNCY_JUMP_BONUS.get(),
                    net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        applyJump(target);  // reassert the transient jump modifier
        // 2 = low gravity synergy (rebounds harder), 1 = plain
        target.setData(WitchModAttachments.BOUNCY_ACTIVE,
                com.oliver.witchmod.synergy.Synergies.BOUNCINESS.activeFor(target) ? 2 : 1);
        ServerLevel level = target.serverLevel();
        double horizSpeedSqr = target.getDeltaMovement().horizontalDistanceSqr();
        boolean sprinting = target.isSprinting() && horizSpeedSqr > 0.02 * 0.02;
        boolean walking = horizSpeedSqr > 0.004 * 0.004;
        double collisionSpeedSqr = Config.BOUNCY_COLLISION_SPEED.get() * Config.BOUNCY_COLLISION_SPEED.get();
        double force = Config.BOUNCY_ENTITY_FORCE.get();
        double walkForce = force * Config.BOUNCY_WALK_FORCE_MULT.get();

        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class,
                target.getBoundingBox().inflate(0.25), e -> e != target && e.isAlive())) {
            boolean otherCharging = closingSpeedSqr(other, target) > collisionSpeedSqr;
            if (sprinting || otherCharging) {
                bounceAway(target, other, force);            // full fling
            } else if (walking) {
                bounceAway(target, other, walkForce);         // a slight nudge just from walking into them
            }
        }
    }

    private static double closingSpeedSqr(LivingEntity mover, LivingEntity toward) {
        Vec3 vel = mover.getDeltaMovement();
        Vec3 dir = toward.position().subtract(mover.position());
        if (dir.lengthSqr() < 1.0E-4) {
            return vel.horizontalDistanceSqr();
        }
        double closing = vel.dot(dir.normalize());
        return closing > 0 ? closing * closing : 0.0;
    }

    public static void bounceAway(ServerPlayer source, LivingEntity victim, double force) {
        long now = source.serverLevel().getGameTime();
        Long ready = BOUNCE_COOLDOWN.get(victim.getUUID());
        if (ready != null && now < ready) {
            return;
        }
        BOUNCE_COOLDOWN.put(victim.getUUID(), now + BOUNCE_COOLDOWN_TICKS);

        Vec3 away = victim.position().subtract(source.position());
        away = new Vec3(away.x, 0.0, away.z);
        if (away.lengthSqr() < 1.0E-4) {
            Vec3 look = source.getLookAngle();
            away = new Vec3(look.x, 0.0, look.z);
        }
        if (away.lengthSqr() < 1.0E-4) {
            away = new Vec3(0, 0, 1);
        }
        Vec3 push = away.normalize().scale(force).add(0.0, 0.4, 0.0);
        victim.setDeltaMovement(victim.getDeltaMovement().add(push));
        victim.hurtMarked = true;
        boing(source.serverLevel(), victim.getX(), victim.getY() + victim.getBbHeight() * 0.5, victim.getZ());
        Curses.BOUNCY.get().markDiscoveredByVictim(source);  // discovered on entity bounces too
    }

    private static void boing(ServerLevel level, double x, double y, double z) {
        level.playSound(null, x, y, z, WitchModSounds.BOUNCY_BOING.get(), SoundSource.PLAYERS, 0.9F,
                0.9F + level.random.nextFloat() * 0.3F);
        level.sendParticles(ParticleTypes.ITEM_SLIME, x, y + 0.2, z, 8, 0.3, 0.2, 0.3, 0.02);
    }

    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        if (event.getSource().getDirectEntity() instanceof LivingEntity attacker && attacker != self) {
            bounceAway(self, attacker, Config.BOUNCY_ENTITY_FORCE.get());
            markDiscoveredByVictim(self);
        }
    }

    /** the rebound's client side so jumps feel right */
    @Override
    public void onFall(ServerPlayer self, LivingFallEvent event) {
        event.setDamageMultiplier(0.0F);
        markDiscoveredByVictim(self);
    }
}
