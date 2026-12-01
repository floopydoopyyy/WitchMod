package com.oliver.witchmod.effects.blessings.puppeteer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * what one kind of puppet does. every hook's optional, a puppet overrides what makes it different and the shared stuff
 * (possession, holds, lunges, combat, events) calls in at the right time. one behaviour can run several types
 */
public interface PuppetBehaviour {
    // wearing it

    default void tick(ServerPlayer player, PuppetType type, int ticksRemaining) {}

    /** before the mob's weapon is copied onto the kit */
    default void giveKit(ServerPlayer player, PuppetType type) {}

    default void possess(ServerPlayer player, PuppetType type, Mob mob, CompoundTag data) {}

    /** called on every behaviour, a puppet can change type while worn */
    default void clear(ServerPlayer player, CompoundTag data) {}

    /** after your inventory's back, called on every behaviour */
    default void released(ServerPlayer player) {}

    // moves

    /** held moves go through releaseheld instead */
    default void rightClick(ServerPlayer player, PuppetType type, @Nullable Entity target) {
        if (type.move() != PuppetMove.NONE && Puppets.ready(player)) {
            Puppets.countAction(player);
        }
    }

    /** true = cant move or step out (a piglin mid-barter) */
    default boolean stunned(ServerPlayer player, PuppetType type) {
        return false;
    }

    /** true if this puppet uses it, otherwise it steps out as usual */
    default boolean crouchUse(ServerPlayer player, PuppetType type) {
        return false;
    }

    default boolean canCharge(ServerPlayer player, PuppetType type) {
        return Puppets.ready(player);
    }

    default void chargeStarted(ServerPlayer player, PuppetType type) {}

    default void releaseHeld(ServerPlayer player, PuppetType type, int charge) {
        Puppets.countAction(player);
    }

    /** phase 0 = started, 1 = launched */
    default void chargedJump(ServerPlayer player, PuppetType type, int phase, int charge) {}

    /** reported even at thin air */
    default void swing(ServerPlayer player, PuppetType type) {}

    /** both sides */
    default boolean holdsAttack(PuppetType type) {
        return false;
    }

    default void releaseAttackHeld(ServerPlayer player, PuppetType type, int charge) {}

    /** both sides, the client reports a swing even at air */
    default boolean usesLeftClick(PuppetType type) {
        return false;
    }

    default void lungeContact(ServerPlayer player, PuppetType type, Lunges.Lunge lunge) {}

    default void lungeExpired(ServerPlayer player, PuppetType type) {}

    /** another player uses an item on this puppet (milking, shearing, feeding) */
    default boolean interact(Player user, InteractionHand hand, ItemStack stack, ServerPlayer puppet, PuppetType type) {
        return false;
    }

    // dealing damage

    /** both sides: true stops this swing outright */
    default boolean blocksMelee(Player player, PuppetType type, Entity target) {
        return false;
    }

    /** before vanilla resets the attack charge */
    default void meleeSwung(Player player, PuppetType type) {}

    /** after the victim's grudge is set, true if the puppet lands it its own way */
    default boolean takesOverMelee(ServerPlayer player, PuppetType type, Entity target) {
        return false;
    }

    /** false = a direct hit does nothing */
    default boolean dealsMelee(ServerPlayer player, PuppetType type) {
        return true;
    }

    /** before weapon enchantments */
    default float meleeDamage(ServerPlayer player, PuppetType type, @Nullable Float swingStrength) {
        return type.attackDamage();
    }

    default float finalMeleeDamage(ServerPlayer player, PuppetType type, float amount) {
        return amount;
    }

    default void dealtDamage(ServerPlayer player, PuppetType type, LivingDamageEvent.Post event) {}

    default void killed(ServerPlayer player, PuppetType type, LivingEntity victim) {}

    default void arrowFired(ServerPlayer player, PuppetType type, Arrow arrow) {}

    /** cancel to let it pass through */
    default void ownProjectileHit(ServerPlayer player, PuppetType type, net.minecraft.world.entity.projectile.Projectile projectile,
            @Nullable Entity struck, net.neoforged.neoforge.event.entity.ProjectileImpactEvent event) {}

    // taking damage

    /** cancel to bat it away */
    default void struckByProjectile(ServerPlayer player, PuppetType type, net.minecraft.world.entity.projectile.Projectile projectile,
            net.neoforged.neoforge.event.entity.ProjectileImpactEvent event) {}

    default void incomingDamage(ServerPlayer player, PuppetType type, LivingIncomingDamageEvent event) {}

    /** true if it carries on as something else (infected, split) */
    default boolean cheatsDeath(ServerPlayer player, PuppetType type, DamageSource source) {
        return false;
    }

    /** health already lowered, before flinch and knockback */
    default void damaged(ServerPlayer player, PuppetType type, DamageSource source) {}

    default void hurtBy(ServerPlayer player, PuppetType type, DamageSource source, LivingEntity attacker) {}

    default boolean untargetable(ServerPlayer player, PuppetType type) {
        return false;
    }

    default void struckByLightning(ServerPlayer player, PuppetType type) {}

    // the hud

    default void controls(Player player, PuppetType type, PuppetControls out) {
        out.addMove(player, type);
    }

    /** client: true if the wheel scrolls this puppet's belt instead of the hotbar */
    default boolean scrolls(PuppetType type) {
        return false;
    }

    default void scroll(ServerPlayer player, PuppetType type, int dir) {}

    // possession

    default int bindingTicks(PuppetType type) {
        return com.oliver.witchmod.Config.PUPPETEER_POSSESS_TICKS.get();
    }

    /** progress 0..1, the mob's own reaction if it has one */
    default void bindingTick(ServerPlayer player, net.minecraft.world.entity.Mob mob, float progress, long ticks) {}

    default void bindingEnded(net.minecraft.world.entity.Mob mob) {}

    // body

    default float bodyScale(Player player, PuppetType type) {
        return 1.0F;
    }

    default net.minecraft.world.entity.EntityDimensions size(Player player, PuppetType type, net.minecraft.world.entity.EntityDimensions dims) {
        return dims;
    }

    /** true = takes the mob's full width, not yours (a ghast's 4x4x4) */
    default boolean fullWidth(PuppetType type) {
        return false;
    }
}
