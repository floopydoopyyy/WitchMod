package com.oliver.witchmod.effects.blessings;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.effects.curses.CurseFarmhand;
import com.oliver.witchmod.synergy.Synergies;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * animals near you have no breeding cooldown, so you can breed a herd as fast as you hand out food. leave them alone a
 * while and they start going at it on their own
 */
public final class BlessingDrive extends Effect {
    /** last time they bred one themselves (spotted from a fresh lockout) */
    private static final Map<UUID, Long> LAST_MANUAL_BREED = EffectState.saved("drive/last_manual_breed", Codec.LONG);

    public BlessingDrive() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.GOLDEN_CARROT);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        // not discovered here, you find out the first time an animal breeds by itself
    }

    @Override
    public void onRemove(ServerPlayer target) {
        LAST_MANUAL_BREED.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        ServerLevel level = target.serverLevel();
        long now = level.getGameTime();
        double r = Config.DRIVE_RADIUS.get();
        for (Animal animal : level.getEntitiesOfClass(Animal.class, target.getBoundingBox().inflate(r),
                a -> a.isAlive() && a.getAge() > 0)) {  // age > 0 = post breed lockout on an adult
            animal.setAge(0);
            LAST_MANUAL_BREED.put(target.getUUID(), now);  // a fresh lockout means you just bred one
            markDiscoveredByVictim(target);
            heart(level, animal);
        }
        // villagers too, so a village booms
        for (Villager villager : level.getEntitiesOfClass(Villager.class, target.getBoundingBox().inflate(r),
                v -> v.isAlive() && v.getAge() > 0)) {
            villager.setAge(0);
            markDiscoveredByVictim(target);
            heart(level, villager);
        }

        // auto breed once you've left them alone a while (always, with farmhand)
        if (now % Config.DRIVE_AUTO_BREED_INTERVAL_TICKS.get() == 0) {
            boolean nature = Synergies.NATURE.activeFor(target);
            boolean idle = now - LAST_MANUAL_BREED.getOrDefault(target.getUUID(), Long.MIN_VALUE / 2)
                    >= Config.DRIVE_AUTO_BREED_IDLE_TICKS.get();
            if ((nature || idle) && level.random.nextInt(100) < Config.DRIVE_AUTO_BREED_CHANCE_PERCENT.get()) {
                autoBreedPair(target, level, r, nature);
            }
        }
    }

    private void autoBreedPair(ServerPlayer target, ServerLevel level, double r, boolean recruitBaby) {
        List<Animal> ready = level.getEntitiesOfClass(Animal.class, target.getBoundingBox().inflate(r),
                a -> a.isAlive() && !a.isBaby() && a.getAge() == 0 && a.canFallInLove());
        for (int i = 0; i < ready.size(); i++) {
            Animal a = ready.get(i);
            for (int j = i + 1; j < ready.size(); j++) {
                Animal b = ready.get(j);
                if (a.getType() != b.getType()) {
                    continue;
                }
                AgeableMob baby = a.getBreedOffspring(level, b);
                if (baby == null) {
                    continue;  // this species doesnt breed this way (mules)
                }
                baby.setBaby(true);
                baby.moveTo(a.getX(), a.getY(), a.getZ(), 0.0F, 0.0F);
                level.addFreshEntity(baby);
                a.setAge(0);
                b.setAge(0);
                a.resetLove();
                b.resetLove();
                heart(level, a);
                heart(level, b);
                markDiscoveredByVictim(target);
                if (recruitBaby && baby instanceof Animal babyAnimal) {
                    CurseFarmhand.recruit(babyAnimal, target);
                }
                return;  // one pair per go keeps it a trickle, not a population bomb
            }
        }
    }

    private static void heart(ServerLevel level, net.minecraft.world.entity.Entity e) {
        level.sendParticles(ParticleTypes.HEART, e.getX(), e.getY() + e.getBbHeight(), e.getZ(),
                1, 0.2, 0.2, 0.2, 0.0);
    }
}
