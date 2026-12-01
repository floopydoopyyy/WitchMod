package com.oliver.witchmod.effects.blessings.puppeteer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;

/**
 * which mobs hunt which puppets, so a zombie puppet gets chased by golems and a villager one by zombies. as in vanilla
 */
public final class PuppetHunters {
    private PuppetHunters() {}

    /** what a village golem attacks: any monster except a creeper */
    private static boolean isHostilePuppet(@Nullable PuppetType type) {
        return type != null && type != PuppetType.CREEPER
                && type.entityType().getCategory() == net.minecraft.world.entity.MobCategory.MONSTER;
    }

    public static boolean hunts(Mob mob, @Nullable PuppetType type) {
        if (type == null) {
            return false;
        }
        boolean zombie = mob instanceof Zombie && !(mob instanceof net.minecraft.world.entity.monster.ZombifiedPiglin);
        boolean raider = mob instanceof net.minecraft.world.entity.monster.AbstractIllager
                || mob instanceof net.minecraft.world.entity.monster.Ravager;
        boolean golem = mob instanceof net.minecraft.world.entity.animal.IronGolem
                || mob instanceof net.minecraft.world.entity.animal.SnowGolem;
        boolean wildWolf = mob instanceof net.minecraft.world.entity.animal.Wolf w && !w.isTame();
        boolean fox = mob instanceof net.minecraft.world.entity.animal.Fox;
        boolean polarBear = mob instanceof net.minecraft.world.entity.animal.PolarBear bear && !bear.isBaby();
        boolean axolotl = mob instanceof net.minecraft.world.entity.animal.axolotl.Axolotl;
        if (type == PuppetType.VILLAGER || type == PuppetType.WANDERING_TRADER) {
            return zombie || raider;
        }
        if (type == PuppetType.IRON_GOLEM) {
            return zombie || raider || mob instanceof net.minecraft.world.entity.monster.AbstractSkeleton
                    || mob instanceof net.minecraft.world.entity.monster.Spider;
        }
        if (isHostilePuppet(type)) {
            return golem || (type.group() == PuppetGroup.SKELETON && wildWolf);
        }
        if (type == PuppetType.SHEEP || type == PuppetType.RABBIT) {
            return wildWolf || (type == PuppetType.RABBIT && fox);
        }
        if (type == PuppetType.FOX && polarBear) {
            return true;
        }
        if (type.group() == PuppetGroup.FISH && axolotl) {
            return true;
        }
        if (type == PuppetType.CHICKEN || type.group() == PuppetGroup.FISH) {
            return fox;
        }
        return false;
    }

    /** they pick you out like their target goals would the real mob */
    public static void drawHunters(ServerPlayer player, PuppetType type) {
        if (player.isCreative() || player.isSpectator()) {
            return;
        }
        for (Mob mob : player.serverLevel().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(16.0),
                m -> m.isAlive() && (m.getTarget() == null || !m.getTarget().isAlive()) && hunts(m, type)
                        && m.getSensing().hasLineOfSight(player))) {
            mob.setTarget(player);
        }
    }
}
