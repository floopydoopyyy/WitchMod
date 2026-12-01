package com.oliver.witchmod.effects.blessings;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.bus.api.SubscribeEvent;
import com.oliver.witchmod.synergy.Synergies;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * you're dressed as a cow, sheep or pig and hostiles just ignore you. getting close to one, getting hit or throwing a
 * punch blows it. synergies change the costume (bat, spider, villager, random player, fish)
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class BlessingDisguise extends Effect {
    private static final int BAT = 3;
    private static final int SPIDER = 4;
    private static final int VILLAGER = 5;
    private static final int PLAYER = 6;
    private static final int FISH = 7;
    private static final int COW = 0;

    private static final net.neoforged.neoforge.registries.DeferredHolder<?, ?>[] WATER_EFFECTS = {
            com.oliver.witchmod.effects.Curses.BAD_SWIMMER, com.oliver.witchmod.effects.Curses.SIRENS_CALL,
            com.oliver.witchmod.effects.Blessings.IRON_LUNG, com.oliver.witchmod.effects.Blessings.JESUS,
            com.oliver.witchmod.effects.Blessings.OCEANS_BLESSING
    };
    /** base type, stable for the whole blessing */
    private static final Map<UUID, Integer> BASE = EffectState.saved("disguise/base", Codec.INT);
    /** while broken they show their real model */
    private static final Map<UUID, Long> BROKEN_UNTIL = EffectState.saved("disguise/broken_until", Codec.LONG);
    private static final Map<UUID, Long> NEXT_SOUND = EffectState.saved("disguise/next_sound", Codec.LONG);

    public BlessingDisguise() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 42, () -> Items.ARMOR_STAND);
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        int type = baseFor(target);
        BASE.put(target.getUUID(), type);
        target.setData(WitchModAttachments.DISGUISE_TYPE, type);
        markDiscoveredByVictim(target);
    }

    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> scryingDetail(ServerPlayer target) {
        Integer base = BASE.get(target.getUUID());
        String mob = base == null ? "livestock" : (base == 1 ? "sheep" : base == 2 ? "pig" : "cow");
        net.minecraft.network.chat.Component mobName = net.minecraft.network.chat.Component.translatable("witchmod.scry.mob." + mob);
        boolean active = target.getData(WitchModAttachments.DISGUISE_TYPE) >= 0;
        return java.util.Optional.of(net.minecraft.network.chat.Component.translatable(
                active ? "witchmod.scry.disguise.active" : "witchmod.scry.disguise.broken", mobName));
    }

    @Override
    public void onRemove(ServerPlayer target) {
        BASE.remove(target.getUUID());
        BROKEN_UNTIL.remove(target.getUUID());
        NEXT_SOUND.remove(target.getUUID());
        target.setData(WitchModAttachments.DISGUISE_TYPE, -1);
        setBatFlight(target, false);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        UUID id = target.getUUID();
        long now = target.level().getGameTime();
        int base = BASE.computeIfAbsent(id, k -> baseFor(target));
        double radius = Config.DISGUISE_BREAK_RADIUS.get();

        // concealment synergy: being a prop wins over the animal
        if (com.oliver.witchmod.synergy.Synergies.CONCEALMENT.activeFor(target)
                && target.getData(WitchModAttachments.PROPHUNT_BLOCK) >= 0) {
            if (hostileWithin(target, radius)) {
                concealCascade(target);
            } else {
                if (target.getData(WitchModAttachments.DISGUISE_TYPE) != -1) {
                    target.setData(WitchModAttachments.DISGUISE_TYPE, -1);
                }
                setBatFlight(target, false);
            }
            return;
        }

        Long broken = BROKEN_UNTIL.get(id);
        boolean isBroken = broken != null && now < broken;

        // too close to a hostile blows your cover
        if (!isBroken && hostileWithin(target, radius)) {
            if (com.oliver.witchmod.synergy.Synergies.CONCEALMENT.activeFor(target)) {
                concealCascade(target);
            } else {
                breakDisguise(target);
            }
            isBroken = true;
        }

        if (isBroken) {
            if (target.getData(WitchModAttachments.DISGUISE_TYPE) != -1) {
                target.setData(WitchModAttachments.DISGUISE_TYPE, -1);
            }
            setBatFlight(target, false);  // flight goes the moment it breaks
            return;
        }

        // synergies reskin it, in strict priority order
        boolean player = com.oliver.witchmod.synergy.Synergies.UGLY_DISGUISE.activeFor(target);
        boolean bat = !player && com.oliver.witchmod.synergy.Synergies.VAMPIRE_BAT.activeFor(target);
        boolean villager = !player && !bat && com.oliver.witchmod.synergy.Synergies.SILVER_VILLAGER.activeFor(target);
        boolean spider = !player && !bat && !villager && com.oliver.witchmod.synergy.Synergies.SPIDER_DISGUISE.activeFor(target);
        boolean fish = !player && !bat && !villager && !spider && waterFishActive(target);
        boolean cow = !player && !bat && !villager && !spider && !fish && com.oliver.witchmod.synergy.Synergies.COW_COSTUME.activeFor(target);
        int shown = player ? PLAYER : bat ? BAT : villager ? VILLAGER : spider ? SPIDER : fish ? FISH : cow ? COW : base;
        if (target.getData(WitchModAttachments.DISGUISE_TYPE) != shown) {
            target.setData(WitchModAttachments.DISGUISE_TYPE, shown);
            poof(target, false);
        }
        setBatFlight(target, bat);
        clearHostileAggro(target, radius * 4.0);

        // a fish out of water flops, actually bounces you like a landed cod
        if (shown == FISH) {
            fishFlop(target);
        }

        // the costume sounds right too, occasional moos and stuff
        long next = NEXT_SOUND.getOrDefault(id, 0L);
        if (now >= next && shown != PLAYER && shown != FISH) {
            NEXT_SOUND.put(id, now + 60 + target.getRandom().nextInt(120));
            net.minecraft.sounds.SoundEvent amb = switch (shown) {
                case BAT -> net.minecraft.sounds.SoundEvents.BAT_AMBIENT;
                case SPIDER -> net.minecraft.sounds.SoundEvents.SPIDER_AMBIENT;
                case VILLAGER -> net.minecraft.sounds.SoundEvents.VILLAGER_AMBIENT;
                case 1 -> net.minecraft.sounds.SoundEvents.SHEEP_AMBIENT;
                case 2 -> net.minecraft.sounds.SoundEvents.PIG_AMBIENT;
                default -> net.minecraft.sounds.SoundEvents.COW_AMBIENT;
            };
            target.serverLevel().playSound(null, target.blockPosition(), amb,
                    net.minecraft.sounds.SoundSource.NEUTRAL, 1.0F, 0.9F + target.getRandom().nextFloat() * 0.2F);
        }
    }

    private static void fishFlop(ServerPlayer target) {
        if (target.isInWater() || !target.onGround() || target.getAbilities().flying) {
            return;
        }
        double power = Config.FISH_FLOP_POWER.get();
        target.setDeltaMovement(target.getDeltaMovement().add(
                (target.getRandom().nextFloat() * 2.0F - 1.0F) * 0.05, power,
                (target.getRandom().nextFloat() * 2.0F - 1.0F) * 0.05));
        target.hurtMarked = true;  // or the client never sees it
        target.serverLevel().playSound(null, target.blockPosition(), net.minecraft.sounds.SoundEvents.COD_FLOP,
                net.minecraft.sounds.SoundSource.NEUTRAL, 0.9F, 0.9F + target.getRandom().nextFloat() * 0.25F);
    }

    /** checked live so it follows the effects coming and going */
    @SuppressWarnings("unchecked")
    private static boolean waterFishActive(ServerPlayer target) {
        for (net.neoforged.neoforge.registries.DeferredHolder<?, ?> h : WATER_EFFECTS) {
            if (com.oliver.witchmod.data.EffectManager.isActive(target,
                    (net.minecraft.core.Holder<Effect>) h)) {
                return true;
            }
        }
        return false;
    }

    private static void setBatFlight(ServerPlayer p, boolean allow) {
        if (p.isCreative() || p.isSpectator()) {
            return;  // never touch a creative player's own flight
        }
        if (p.getAbilities().mayfly == allow) {
            return;
        }
        p.getAbilities().mayfly = allow;
        if (!allow) {
            p.getAbilities().flying = false;
        }
        p.onUpdateAbilities();
    }

    /** stable per player so reapplying looks the same */
    private static int baseFor(ServerPlayer target) {
        return Math.floorMod(target.getUUID().hashCode(), 3);
    }

    private static boolean hostileWithin(ServerPlayer target, double radius) {
        AABB box = target.getBoundingBox().inflate(radius);
        for (LivingEntity e : target.serverLevel().getEntitiesOfClass(LivingEntity.class, box,
                e -> e instanceof Enemy && e.isAlive())) {
            if (e.distanceToSqr(target) <= radius * radius) {
                return true;
            }
        }
        return false;
    }

    private static void clearHostileAggro(ServerPlayer target, double radius) {
        AABB box = target.getBoundingBox().inflate(radius);
        for (Mob m : target.serverLevel().getEntitiesOfClass(Mob.class, box,
                e -> e instanceof Enemy && e.getTarget() == target)) {
            m.setTarget(null);
        }
    }

    public static void breakDisguise(ServerPlayer player) {
        if (!BASE.containsKey(player.getUUID())) {
            return;
        }
        BROKEN_UNTIL.put(player.getUUID(), player.level().getGameTime() + Config.DISGUISE_RETURN_TICKS.get());
        if (player.getData(WitchModAttachments.DISGUISE_TYPE) >= 0) {
            player.setData(WitchModAttachments.DISGUISE_TYPE, -1);
            poof(player, true);
        }
        setBatFlight(player, false);  // a broken disguise drops you out of the sky
    }

    /** concealment cascade, one step down per hit: prop -> animal -> you */
    public static void concealCascade(ServerPlayer player) {
        if (player.getData(WitchModAttachments.PROPHUNT_BLOCK) >= 0) {
            BlessingPropHunt.actionTaken(player);
            BROKEN_UNTIL.remove(player.getUUID());
            player.setData(WitchModAttachments.DISGUISE_TYPE, BASE.computeIfAbsent(player.getUUID(), k -> baseFor(player)));
            flashConceal(player);
        } else if (player.getData(WitchModAttachments.DISGUISE_TYPE) >= 0) {
            breakDisguise(player);
            flashConceal(player);
        }
        // already just you, nothing left
    }

    /** a brief unrendered window and some smoke so a form change reads as a vanish */
    private static void flashConceal(ServerPlayer player) {
        player.setData(WitchModAttachments.CONCEAL_FLASH_END,
                player.level().getGameTime() + Config.CONCEAL_FLASH_TICKS.get());
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 0.9, player.getZ(),
                24, 0.35, 0.5, 0.35, 0.02);
        level.playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6F, 1.4F);
    }

    private static void poof(ServerPlayer player, boolean breaking) {
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.POOF, player.getX(), player.getY() + 0.9, player.getZ(),
                18, 0.4, 0.6, 0.4, 0.02);
        level.playSound(null, player.blockPosition(),
                breaking ? SoundEvents.CHICKEN_EGG : SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.7F, 1.2F);
    }

    public static boolean isDisguised(ServerPlayer player) {
        return player.getData(WitchModAttachments.DISGUISE_TYPE) >= 0;
    }

    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        if (Synergies.CONCEALMENT.activeFor(self)) {
            concealCascade(self);
        } else {
            breakDisguise(self);
        }
    }

    @Override
    public void onAttack(ServerPlayer self, Entity target, AttackEntityEvent event) {
        breakDisguise(self);
    }

    /** hostiles wont lock onto a disguised player */
    @SubscribeEvent
    static void onChangeTarget(LivingChangeTargetEvent event) {
        if (event.getNewAboutToBeSetTarget() instanceof ServerPlayer player
                && event.getEntity() instanceof net.minecraft.world.entity.monster.Enemy
                && player.getData(WitchModAttachments.DISGUISE_TYPE) >= 0) {
            event.setCanceled(true);
        }
    }
}
