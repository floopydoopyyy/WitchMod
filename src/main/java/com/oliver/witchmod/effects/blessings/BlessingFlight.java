package com.oliver.witchmod.effects.blessings;

import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import com.oliver.witchmod.data.EffectState;

/**
 * creative style flight on a fuel bar. hold jump to rise, it drains the bar, land to refill. getting hit costs 20% and
 * knocks you out of the air briefly. the rising is client side, this just does the bar
 */
public final class BlessingFlight extends Effect {
    /** 0 none / 1 rise / 2 glide, from the client */
    private static final java.util.Map<UUID, Integer> MODE = EffectState.session("flight/mode");
    /** bottomed out, locked out till it refills a bit */
    private static final Set<UUID> DEPLETED = EffectState.sessionSet("flight/depleted");
    private static final java.util.Map<UUID, Long> LAST_RISE_TICK = EffectState.session("flight/last_rise_tick");
    /** ticks off the ground so a normal jump doesnt cost anything */
    private static final java.util.Map<UUID, Integer> AIRBORNE_TICKS = EffectState.session("flight/airborne_ticks");
    private static final float REFILL_THRESHOLD = 0.2F;

    public BlessingFlight() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 50, () -> Items.GHAST_TEAR);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.FLIGHT_ACTIVE, 1);
        target.setData(WitchModAttachments.FLIGHT_ENERGY, 1.0F);
        target.setData(WitchModAttachments.FLIGHT_LOCKOUT_END, 0L);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.FLIGHT_ACTIVE, -1);
        MODE.remove(target.getUUID());
        DEPLETED.remove(target.getUUID());
        LAST_RISE_TICK.remove(target.getUUID());
        AIRBORNE_TICKS.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        UUID id = target.getUUID();
        long now = target.level().getGameTime();
        // with a bat disguise you just fly free, the bar never drains
        if (target.getData(WitchModAttachments.DISGUISE_TYPE) == 3 && target.getAbilities().flying) {
            target.setData(WitchModAttachments.FLIGHT_ENERGY, 1.0F);
            target.setData(WitchModAttachments.FLIGHT_ACTIVE, 1);
            DEPLETED.remove(id);
            MODE.remove(id);
            if (target.isSprinting()) {
                net.minecraft.server.level.ServerLevel level = target.serverLevel();
                var red = new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.8F, 0.02F, 0.05F), 1.2F);
                level.sendParticles(red, target.getX(), target.getY() + 0.9, target.getZ(), 6, 0.22, 0.3, 0.22, 0.0);
            }
            return;
        }
        boolean lockedOut = now < target.getData(WitchModAttachments.FLIGHT_LOCKOUT_END);
        boolean depleted = DEPLETED.contains(id);
        float energy = target.getData(WitchModAttachments.FLIGHT_ENERGY);
        int mode = MODE.getOrDefault(id, 0);
        boolean rising = mode >= 1 && !lockedOut && !depleted && energy > 0.0F;
        boolean airborne = !target.onGround();
        int airTicks = airborne ? AIRBORNE_TICKS.merge(id, 1, Integer::sum) : 0;
        if (!airborne) {
            AIRBORNE_TICKS.put(id, 0);
        }

        if (rising) {
            // glide drains more than rising, elytra more still
            double drain = Config.FLIGHT_DRAIN_PER_TICK.get()
                    * (mode == 2 ? Config.FLIGHT_GLIDE_DRAIN_MULT.get() : 1.0);
            if (target.isFallFlying()) {
                drain *= Config.FLIGHT_ELYTRA_DRAIN_MULT.get();
            }
            energy -= (float) drain;
            markDiscoveredByVictim(target);
            LAST_RISE_TICK.put(id, now);
            net.minecraft.server.level.ServerLevel level = target.serverLevel();
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,
                    target.getX(), target.getY() + 1.95, target.getZ(), 2, 0.16, 0.25, 0.16, 0.006);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT,
                    target.getX(), target.getY() + 2.5, target.getZ(), 3, 0.28, 0.35, 0.28, 0.0);
        } else if (target.isFallFlying()) {
            // elytra glide without pushing refuels it, that's its niche
            energy += (float) (double) Config.FLIGHT_GLIDE_REGEN_PER_TICK.get();
        } else if (airborne && airTicks > Config.FLIGHT_AIRBORNE_GRACE_TICKS.get()) {
            // just being up there costs a trickle after a short grace
            energy -= (float) (double) Config.FLIGHT_AIRBORNE_DRAIN.get();
        } else if (!airborne) {
            long lastRise = LAST_RISE_TICK.getOrDefault(id, Long.MIN_VALUE / 2);
            if (now - lastRise >= Config.FLIGHT_REGEN_DELAY_TICKS.get()) {
                energy += (float) (double) Config.FLIGHT_REGEN_PER_TICK.get();
            }
        }
        energy = Math.max(0.0F, Math.min(1.0F, energy));
        target.setData(WitchModAttachments.FLIGHT_ENERGY, energy);

        // hit 0 and you're grounded till it refills
        if (energy <= 0.0F) {
            depleted = true;
        } else if (energy >= REFILL_THRESHOLD) {
            depleted = false;
        }
        if (depleted) {
            DEPLETED.add(id);
        } else {
            DEPLETED.remove(id);
        }
        // 1 = ready, 2 = locked out. set every tick, it's sync only
        target.setData(WitchModAttachments.FLIGHT_ACTIVE, depleted ? 2 : 1);
    }

    public static void setMode(ServerPlayer player, int mode) {
        if (mode <= 0) {
            MODE.remove(player.getUUID());
        } else {
            MODE.put(player.getUUID(), mode);
        }
    }

    public static void onHurt(ServerPlayer player) {
        float energy = player.getData(WitchModAttachments.FLIGHT_ENERGY);
        energy = Math.max(0.0F, energy - (float) (double) Config.FLIGHT_DAMAGE_COST.get());
        player.setData(WitchModAttachments.FLIGHT_ENERGY, energy);
        player.setData(WitchModAttachments.FLIGHT_LOCKOUT_END,
                player.level().getGameTime() + Config.FLIGHT_LOCKOUT_TICKS.get());
        MODE.remove(player.getUUID());
    }

    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        onHurt(self);
    }
}
