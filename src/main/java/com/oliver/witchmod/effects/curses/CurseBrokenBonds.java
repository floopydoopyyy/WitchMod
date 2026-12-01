package com.oliver.witchmod.effects.curses;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.effects.goals.BrokenBondsFleeGoal;
import com.oliver.witchmod.data.EffectState;

/**
 * your pets are quietly deciding they've had enough of you. every tamed animal nearby has a hidden hate meter that
 * builds while it's close, faster while following you and fastest while being ridden. full and it snaps: untamed and
 * off it goes. name tags and saddles are kept, it's not a monster
 */
public final class CurseBrokenBonds extends Effect {
    /** transient, rebuilt as pets are seen */
    private static final Map<UUID, Map<UUID, Float>> HATE = EffectState.session("broken_bonds/hate");

    public CurseBrokenBonds() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 20, () -> Items.LEAD);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onRemove(ServerPlayer target) {
        HATE.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (!EffectUtil.every(ticksRemaining, Config.BROKEN_BONDS_CHECK_INTERVAL.get())) {
            return;
        }
        ServerLevel level = target.serverLevel();
        RandomSource rng = target.getRandom();
        Map<UUID, Float> meters = HATE.computeIfAbsent(target.getUUID(), k -> new HashMap<>());

        double radius = Config.BROKEN_BONDS_RADIUS.get();
        double limit = Config.BROKEN_BONDS_LIMIT.get();

        // animal + ownable so it catches horses too
        List<Animal> nearby = level.getEntitiesOfClass(Animal.class,
                target.getBoundingBox().inflate(radius),
                pet -> pet instanceof OwnableEntity owned && pet.isAlive()
                        && target.getUUID().equals(owned.getOwnerUUID()));
        for (Animal pet : nearby) {
            float updated = meters.getOrDefault(pet.getUUID(), 0.0F) + gainFor(target, pet, rng);
            if (updated >= limit) {
                meters.remove(pet.getUUID());
                snap(target, level, pet);
            } else {
                meters.put(pet.getUUID(), updated);
                sulk(level, pet, updated / (float) limit);
            }
        }

        // anything out of range cools off and is forgotten at zero
        decayAbsent(meters, nearby, rng);
    }

    private static float gainFor(ServerPlayer owner, Animal pet, RandomSource rng) {
        double radius = Config.BROKEN_BONDS_RADIUS.get();
        double distance = Math.sqrt(pet.distanceToSqr(owner));
        double closeness = Math.max(0.0, 1.0 - distance / radius);    // 1 right next to you, 0 at the edge

        double gain = Config.BROKEN_BONDS_PROXIMITY_GAIN.get() * closeness;
        // a tamed animal not sitting is following you about, that wears on it
        if (pet instanceof TamableAnimal tamable && !tamable.isInSittingPose()) {
            gain += Config.BROKEN_BONDS_FOLLOW_GAIN.get();
        }
        // being sat on is the fast track
        if (owner.getVehicle() == pet) {
            gain += Config.BROKEN_BONDS_RIDE_GAIN.get();
        }
        return jitter(gain, rng);
    }

    private static void decayAbsent(Map<UUID, Float> meters, List<Animal> present, RandomSource rng) {
        var presentIds = present.stream().map(Animal::getUUID).toList();
        Iterator<Map.Entry<UUID, Float>> it = meters.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Float> entry = it.next();
            if (presentIds.contains(entry.getKey())) {
                continue;
            }
            float cooled = entry.getValue() - jitter(Config.BROKEN_BONDS_DECAY.get(), rng);
            if (cooled <= 0.0F) {
                it.remove();
            } else {
                entry.setValue(cooled);
            }
        }
    }

    private static float jitter(double base, RandomSource rng) {
        double spread = Config.BROKEN_BONDS_RANDOMNESS.get();
        return (float) (base * (1.0 + (rng.nextDouble() * 2.0 - 1.0) * spread));
    }

    /** untame, dismount, drive it off, keep everything else */
    private void snap(ServerPlayer owner, ServerLevel level, Animal pet) {
        Vec3 from = owner.position();
        if (owner.getVehicle() == pet) {
            owner.stopRiding();
        }
        pet.ejectPassengers();

        // only the ownership goes, name tag, collar, saddle and chest stay
        if (pet instanceof TamableAnimal tamable) {
            tamable.setInSittingPose(false);
            tamable.setOrderedToSit(false);
            tamable.setTame(false, false);
            tamable.setOwnerUUID(null);
        } else if (pet instanceof AbstractHorse horse) {
            horse.setTamed(false);
            horse.setOwnerUUID(null);
        }
        pet.setTarget(null);

        if (pet instanceof PathfinderMob pathfinder) {
            pathfinder.goalSelector.addGoal(0,
                    new BrokenBondsFleeGoal(pathfinder, from, Config.BROKEN_BONDS_FLEE_TICKS.get()));
        }

        level.playSound(null, pet.blockPosition(), SoundEvents.WOLF_GROWL, SoundSource.NEUTRAL, 1.0F, 0.9F);
        level.sendParticles(ParticleTypes.ANGRY_VILLAGER,
                pet.getX(), pet.getEyeY() + 0.4, pet.getZ(), 8, 0.3, 0.2, 0.3, 0.0);
        markDiscoveredByVictim(owner);
    }

    /** a hint as the meter climbs so careful owners can notice */
    private static void sulk(ServerLevel level, Animal pet, float fraction) {
        if (fraction < 0.5F || pet.getRandom().nextInt(4) != 0) {
            return;  // only once it's actually stewing
        }
        level.sendParticles(ParticleTypes.ANGRY_VILLAGER,
                pet.getX(), pet.getEyeY() + 0.4, pet.getZ(), 1, 0.2, 0.1, 0.2, 0.0);
    }
}
