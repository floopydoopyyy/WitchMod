package com.oliver.witchmod.effects.curses;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.effects.goals.FarmhandBlockGoal;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * you cant get a moment's peace. every untamed animal nearby makes it its life's mission to stand exactly where you're
 * building, and if there arent enough animals, more are spawned (where they naturally could)
 */
public final class CurseFarmhand extends Effect {
    private static final Map<UUID, Long> NEXT_SPAWN = EffectState.saved("farmhand/next_spawn", Codec.LONG);

    public CurseFarmhand() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 17, () -> Items.WHEAT);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onRemove(ServerPlayer target) {
        NEXT_SPAWN.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        ServerLevel level = target.serverLevel();

        // discovery: an animal actually planted in front of you
        if (animalInFront(target, level)) {
            markDiscoveredByVictim(target);
        }

        if (level.getGameTime() % Config.FARMHAND_RECRUIT_INTERVAL_TICKS.get() != 0) {
            return;
        }

        List<Animal> nearby = level.getEntitiesOfClass(Animal.class,
                area(target), CurseFarmhand::isRecruitable);
        for (Animal animal : nearby) {
            recruit(animal, target);
        }

        if (nearby.size() < Config.FARMHAND_MIN_ANIMALS.get()) {
            topUp(target, level);
        }
    }

    public static void recruit(Animal animal, ServerPlayer target) {
        if (!isRecruitable(animal)) {
            return;
        }
        FarmhandBlockGoal existing = findFarmhandGoal(animal);
        if (existing != null && existing.isTargeting(target)) {
            return;  // already working for you
        }
        if (existing != null) {
            // a stale goal bound to an old player instance (respawn swaps the object), swap it
            animal.goalSelector.removeGoal(existing);
        }
        // priority 1, getting in the way is its top job
        animal.goalSelector.addGoal(1, new FarmhandBlockGoal(animal, target));
    }

    private static boolean animalInFront(ServerPlayer target, ServerLevel level) {
        Vec3 look = target.getLookAngle();
        Vec3 lookFlat = new Vec3(look.x, 0.0, look.z);
        if (lookFlat.lengthSqr() < 1.0E-4) {
            return false;
        }
        lookFlat = lookFlat.normalize();
        double frontDist = 2.5;
        double cosCone = Math.cos(Math.toRadians(45.0));
        for (Animal mob : level.getEntitiesOfClass(Animal.class,
                target.getBoundingBox().inflate(frontDist), CurseFarmhand::isRecruitable)) {
            Vec3 to = new Vec3(mob.getX() - target.getX(), 0.0, mob.getZ() - target.getZ());
            if (to.lengthSqr() < 1.0E-4) {
                return true;  // standing on top of you counts
            }
            if (to.normalize().dot(lookFlat) >= cosCone) {
                return true;
            }
        }
        return false;
    }

    private static AABB area(ServerPlayer target) {
        return target.getBoundingBox().inflate(Config.FARMHAND_RADIUS.get());
    }

    /** passive and not tamed only, oliver's call */
    private static boolean isRecruitable(Animal animal) {
        return animal.isAlive() && !(animal instanceof TamableAnimal tam && tam.isTame());
    }

    /** checked instead of a saved tag, goals dont persist */
    private static FarmhandBlockGoal findFarmhandGoal(Mob mob) {
        return mob.goalSelector.getAvailableGoals().stream()
.map(w -> w.getGoal())
.filter(FarmhandBlockGoal.class::isInstance)
.map(FarmhandBlockGoal.class::cast)
.findFirst()
.orElse(null);
    }

    // top-up spawning, only where an animal would naturally spawn

    private void topUp(ServerPlayer target, ServerLevel level) {
        long now = level.getGameTime();
        if (now < NEXT_SPAWN.getOrDefault(target.getUUID(), 0L)) {
            return;
        }
        NEXT_SPAWN.put(target.getUUID(), now + Config.FARMHAND_SPAWN_COOLDOWN_TICKS.get());
        for (int i = 0; i < Config.FARMHAND_SPAWN_ATTEMPTS.get(); i++) {
            trySpawnAnimal(target, level);
        }
    }

    private void trySpawnAnimal(ServerPlayer target, ServerLevel level) {
        double min = Config.FARMHAND_SPAWN_RADIUS_MIN.get();
        double max = Config.FARMHAND_SPAWN_RADIUS_MAX.get();
        double angle = target.getRandom().nextDouble() * Math.PI * 2.0;
        double dist = min + target.getRandom().nextDouble() * (max - min);
        int x = (int) Math.floor(target.getX() + Math.cos(angle) * dist);
        int z = (int) Math.floor(target.getZ() + Math.sin(angle) * dist);

        // what belongs in this biome
        var creatures = level.getBiome(new BlockPos(x, target.blockPosition().getY(), z))
.value().getMobSettings().getMobs(MobCategory.CREATURE);
        if (creatures.isEmpty()) {
            return;
        }
        Optional<MobSpawnSettings.SpawnerData> pick = creatures.getRandom(target.getRandom());
        if (pick.isEmpty()) {
            return;
        }
        EntityType<?> type = pick.get().type;

        // only where vanilla would allow this animal
        for (int dy = 3; dy >= -6; dy--) {
            BlockPos pos = new BlockPos(x, target.blockPosition().getY() + dy, z);
            if (!SpawnPlacements.getPlacementType(type).isSpawnPositionOk(level, pos, type)) {
                continue;
            }
            if (!SpawnPlacements.checkSpawnRules(type, level, MobSpawnType.NATURAL, pos, target.getRandom())) {
                return;
            }
            Entity created = type.create(level);
            if (!(created instanceof Animal animal)) {
                if (created != null) {
                    created.discard();
                }
                return;
            }
            animal.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                    target.getRandom().nextFloat() * 360.0F, 0.0F);
            if (!level.noCollision(animal)) {
                animal.discard();
                return;
            }
            animal.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.NATURAL, null);
            animal.goalSelector.addGoal(1, new FarmhandBlockGoal(animal, target));
            level.addFreshEntity(animal);
            return;
        }
    }
}
