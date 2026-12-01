package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.effects.Curses;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import com.oliver.witchmod.synergy.Synergies;
import com.oliver.witchmod.data.EffectState;

/**
 * you hit hard and break like glass. you take double damage and deal more with melee. done on the damage event, not
 * attributes, since those only approximate it
 */
public final class CurseGlassCannon extends Effect {
    /** fx cooldown only, the multiplier still applies every time */
    private static final int FX_COOLDOWN_TICKS = 10;
    private static final Map<UUID, Long> NEXT_TAKEN_FX = EffectState.session("glass_cannon/next_taken_fx");
    private static final Map<UUID, Long> NEXT_DEALT_FX = EffectState.session("glass_cannon/next_dealt_fx");

    public CurseGlassCannon() {
        super(EffectCategory.CURSE, EffectCostTier.MODERATE, 30, () -> Items.GLASS);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    public static float onDamageTaken(ServerPlayer victim, float amount) {
        if (fxReady(NEXT_TAKEN_FX, victim)) {
            ServerLevel level = victim.serverLevel();
            level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                    SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.8F, 0.9F);
            level.sendParticles(ParticleTypes.CRIT,
                    victim.getX(), victim.getEyeY(), victim.getZ(), 14, 0.3, 0.3, 0.3, 0.15);
        }
        Curses.GLASS_CANNON.value().markDiscoveredByVictim(victim);
        return amount * (float) (double) Config.GLASS_CANNON_DAMAGE_TAKEN_MULT.get();
    }

    public static float onMeleeDealt(ServerPlayer attacker, Entity victim, float amount) {
        if (attacker.level() instanceof ServerLevel level && fxReady(NEXT_DEALT_FX, attacker)) {
            level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                    SoundEvents.GLASS_HIT, SoundSource.PLAYERS, 1.0F, 0.7F);
            level.sendParticles(ParticleTypes.CRIT,
                    victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(),
                    18, 0.2, 0.2, 0.2, 0.25);
        }
        Curses.GLASS_CANNON.value().markDiscoveredByVictim(attacker);
        return amount * (float) (double) Config.GLASS_CANNON_DAMAGE_DEALT_MULT.get();
    }

    private static boolean fxReady(Map<UUID, Long> schedule, ServerPlayer player) {
        long now = player.level().getGameTime();
        Long next = schedule.get(player.getUUID());
        if (next != null && now < next) {
            return false;
        }
        schedule.put(player.getUUID(), now + FX_COOLDOWN_TICKS);
        return true;
    }

    /** a projectile's direct entity is the projectile */
    public static boolean isMelee(Entity directEntity, LivingEntity attacker) {
        return directEntity == attacker;
    }

    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        // tempered glass synergy: if thick skinned would negate it, dont double it
        boolean nullifies = Synergies.TEMPERED_GLASS.activeFor(self)
                && event.getAmount() <= Config.THICKSKIN_DAMAGE_FLOOR.get();
        if (!nullifies) {
            event.setAmount(onDamageTaken(self, event.getAmount()));
        }
    }

    @Override
    public void onHurtOther(ServerPlayer self, LivingEntity victim, LivingIncomingDamageEvent event) {
        if (isMelee(event.getSource().getDirectEntity(), self)) {
            event.setAmount(onMeleeDealt(self, victim, event.getAmount()));
        }
    }
}
