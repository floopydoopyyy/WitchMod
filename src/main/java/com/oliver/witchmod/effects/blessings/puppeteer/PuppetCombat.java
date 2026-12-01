package com.oliver.witchmod.effects.blessings.puppeteer;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.WitchModAttachments;

import static com.oliver.witchmod.effects.blessings.puppeteer.Possession.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.PuppetHunters.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.Puppets.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.mob.BreezeBehaviour.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.mob.EvokerBehaviour.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.mob.IronGolemBehaviour.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.mob.LlamaBehaviour.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.mob.SilverfishBehaviour.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.mob.SnowGolemBehaviour.*;
import com.oliver.witchmod.data.EffectState;

/**
 * damage in and out for puppets. the puppet's own base damage, what it shrugs off, its health instead of yours, and who
 * holds grudges against you
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class PuppetCombat {
    private PuppetCombat() {}

    /** puppet iframes like vanilla's so rapid sources dont shred it */
    private static final int PUPPET_IFRAMES = 10;

    public static final Map<UUID, Long> LAST_PUPPET_HIT = EffectState.sessionConcurrent("puppeteer/puppet_combat/last_puppet_hit");

    /** mid detonation, their own blast doesnt hurt them */
    public static final Set<UUID> EXPLODING = EffectState.sessionSet("puppeteer/puppet_combat/exploding");

    @SubscribeEvent
    public static void onProjectileImpact(net.neoforged.neoforge.event.entity.ProjectileImpactEvent event) {
        net.minecraft.world.entity.projectile.Projectile projectile = event.getProjectile();
        if (!(projectile.level() instanceof ServerLevel level)) {
            return;
        }
        net.minecraft.world.phys.HitResult result = event.getRayTraceResult();
        Entity struck = result instanceof net.minecraft.world.phys.EntityHitResult hit ? hit.getEntity() : null;
        if (struck instanceof ServerPlayer victim) {
            PuppetType type = possessed(victim);
            if (type != null) {
                type.behaviour().struckByProjectile(victim, type, projectile, event);
                if (event.isCanceled()) {
                    return;
                }
            }
        }
        if (projectile.getOwner() instanceof ServerPlayer owner) {
            PuppetType type = possessed(owner);
            if (type != null) {
                type.behaviour().ownProjectileHit(owner, type, projectile, struck, event);
                if (event.isCanceled()) {
                    return;
                }
            }
        }
        if (projectile instanceof net.minecraft.world.entity.projectile.windcharge.BreezeWindCharge charge && galeImpact(charge, result)) {
            event.setCanceled(true);
            return;
        }
        if (projectile instanceof net.minecraft.world.entity.projectile.LlamaSpit && projectile.getOwner() instanceof ServerPlayer
                && struck != null) {
            if (!projectile.getTags().add(HIT_TAG)) {
                event.setCanceled(true);  // one spit, one hit
                projectile.discard();
                return;
            }
        }
        if (projectile instanceof net.minecraft.world.entity.projectile.Snowball ball) {
            snowballLanded(level, ball, result, struck);
        }
    }

    @SubscribeEvent
    public static void onArrowSpawn(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof net.minecraft.world.entity.projectile.Arrow arrow)
                || !(arrow.getOwner() instanceof ServerPlayer shooter)) {
            return;
        }
        PuppetType type = possessed(shooter);
        if (type != null) {
            type.behaviour().arrowFired(shooter, type, arrow);
        }
    }

    /** runs first so your blessings then scale the mob's damage, not yours */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDamageFirst(LivingIncomingDamageEvent event) {
        DamageSource source = event.getSource();
        if (source.getDirectEntity() instanceof ServerPlayer attacker && source.getEntity() == attacker
                && !SPECIAL_DAMAGE.contains(attacker.getUUID())) {
            PuppetType type = possessed(attacker);
            if (type != null) {
                PuppetBehaviour behaviour = type.behaviour();
                if (!behaviour.dealsMelee(attacker, type)) {
                    event.setCanceled(true);
                    return;
                }
                float amount = behaviour.meleeDamage(attacker, type, SWING_STRENGTH.remove(attacker.getUUID()));
                ItemStack weapon = mobWeapon(attacker, attacker.getData(WitchModAttachments.PUPPET_DATA));
                if (!weapon.isEmpty() && attacker.level() instanceof ServerLevel weaponLevel) {
                    // the mob's weapon enchantments add on like they would for it
                    amount = net.minecraft.world.item.enchantment.EnchantmentHelper.modifyDamage(weaponLevel, weapon, event.getEntity(), source, amount);
                }
                event.setAmount(behaviour.finalMeleeDamage(attacker, type, amount));
            }
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean bypass = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
        if (EXPLODING.contains(player.getUUID()) || (BINDINGS.containsKey(player.getUUID()) && !bypass)) {
            event.setCanceled(true);
            return;
        }
        PuppetType type = possessed(player);
        if (type == null) {
            return;
        }
        type.behaviour().incomingDamage(player, type, event);
        if (!event.isCanceled() && source.is(DamageTypeTags.IS_FIRE) && type.entityType().fireImmune()) {
            event.setCanceled(true);  // only the truly fire-proof
        }
    }

    /** runs last, after everything else had its go, then it comes off the puppet's health */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamageLast(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        PuppetType type = possessed(player);
        if (type == null) {
            return;
        }
        event.setCanceled(true);
        if (event.getAmount() <= 0.0F) {
            return;
        }
        long now = player.level().getGameTime();
        Long last = LAST_PUPPET_HIT.get(player.getUUID());
        if (last != null && now - last < PUPPET_IFRAMES) {
            return;
        }
        LAST_PUPPET_HIT.put(player.getUUID(), now);
        DamageSource source = event.getSource();
        PuppetBehaviour behaviour = type.behaviour();
        float health = player.getData(WitchModAttachments.PUPPET_HEALTH) - event.getAmount();
        player.level().playSound(null, player.blockPosition(), hurtOf(type), SoundSource.PLAYERS, 1.0F, 1.0F);
        if (health <= 0.0F) {
            if (behaviour.cheatsDeath(player, type, source)) {
                return;  // not dead, carrying on as something else
            }
            release(player, source, false);
            return;
        }
        player.setData(WitchModAttachments.PUPPET_HEALTH, health);
        behaviour.damaged(player, type, source);
        // the hit has to look like a hit, the red flinch on the puppet for everyone and no player oof
        player.serverLevel().getChunkSource().broadcastAndSend(player,
                new net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket(player));
        if (source.getEntity() instanceof LivingEntity attacker && attacker != player) {
            player.knockback(0.4, attacker.getX() - player.getX(), attacker.getZ() - player.getZ());
            player.hurtMarked = true;
            behaviour.hurtBy(player, type, source, attacker);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHeal(LivingHealEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && possessed(player) != null) {
            scaleHeal(player, event.getAmount());
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onHit(LivingDamageEvent.Post event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer attacker)) {
            return;
        }
        PuppetType type = possessed(attacker);
        if (type == null) {
            return;
        }
        if (event.getSource().getDirectEntity() == attacker && event.getEntity() != attacker
                && !SPECIAL_DAMAGE.contains(attacker.getUUID()) && event.getEntity().level() instanceof ServerLevel hitLevel) {
            ItemStack weapon = mobWeapon(attacker, attacker.getData(WitchModAttachments.PUPPET_DATA));
            if (!weapon.isEmpty()) {
                net.minecraft.world.item.enchantment.EnchantmentHelper.doPostAttackEffectsWithItemSource(hitLevel, event.getEntity(), event.getSource(), weapon);
            }
        }
        // a shot or special move gives you away too
        if ((event.getSource().getDirectEntity() != attacker || SPECIAL_DAMAGE.contains(attacker.getUUID()))
                && event.getEntity() instanceof Mob victim && victim.isAlive()) {
            revealImposter(attacker, victim);
        }
        type.behaviour().dealtDamage(attacker, type, event);
    }

    private record Reveal(UUID imposter, long until) {}

    private static final Map<UUID, Reveal> REVEALED = EffectState.session("puppeteer/combat/revealed");

    private record Rally(UUID target, long until) {}

    private static final Map<UUID, Rally> RALLIES = EffectState.sessionConcurrent("puppeteer/combat/rallies");

    /** while it runs, hits on your own kind dont turn the rest */
    public static void rallied(ServerPlayer player, Entity target, int ticks) {
        RALLIES.put(player.getUUID(), new Rally(target.getUUID(), player.level().getGameTime() + Math.max(1, ticks)));
    }

    private static boolean rallying(ServerPlayer player) {
        Rally rally = RALLIES.get(player.getUUID());
        return rally != null && rally.until() >= player.level().getGameTime();
    }

    /** attack something and every mob of its type nearby clocks you as an imposter */
    static void revealImposter(ServerPlayer player, Mob victim) {
        double r = Config.PUPPETEER_IMPOSTER_RADIUS.get();
        if (r <= 0.0 || !(victim.level() instanceof ServerLevel level) || rallying(player)) {
            return;
        }
        long now = level.getGameTime();
        int memory = Config.PUPPETEER_IMPOSTER_MEMORY_TICKS.get();
        REVEALED.values().removeIf(reveal -> reveal.until() < now);
        for (Mob kin : level.getEntitiesOfClass(Mob.class, victim.getBoundingBox().inflate(r),
                m -> m != victim && m.isAlive() && m.getType() == victim.getType())) {
            REVEALED.put(kin.getUUID(), new Reveal(player.getUUID(), now + memory));
            turnOn(kin, player, memory);
        }
    }

    /** stepping out: everything after you goes after the mob you just left */
    public static void handOverGrudges(ServerPlayer player, LivingEntity body) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        double r = Config.PUPPETEER_GRUDGE_HANDOVER_RADIUS.get();
        int memory = Config.PUPPETEER_IMPOSTER_MEMORY_TICKS.get();
        REVEALED.values().removeIf(reveal -> reveal.imposter().equals(player.getUUID()));
        for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(r), m -> m.isAlive() && m != body)) {
            boolean after = mob.getTarget() == player || mob.getLastHurtByMob() == player
                    || mob instanceof net.minecraft.world.entity.NeutralMob neutral && player.getUUID().equals(neutral.getPersistentAngerTarget())
                    || mob.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET).orElse(null) == player
                    || mob.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ANGRY_AT).map(player.getUUID()::equals).orElse(false);
            if (!after) {
                continue;
            }
            if (mob.getLastHurtByMob() == player) {
                mob.setLastHurtByMob(body);
            }
            turnOn(mob, body, memory);
        }
    }

    /** target, lasting anger for neutrals, and memories for brain mobs */
    private static void turnOn(Mob mob, LivingEntity player, int ticks) {
        FORCED_TARGET.add(mob.getUUID());  // lets ontarget through for an enemy puppet's victim
        try {
            if (mob instanceof net.minecraft.world.entity.NeutralMob neutral) {
                neutral.setPersistentAngerTarget(player.getUUID());
                neutral.startPersistentAngerTimer();
            }
            mob.setTarget(player);
            // brain mobs fight from memories, not the target field
            if (mob.getBrain().checkMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET,
                    net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)) {
                mob.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET, player);
            }
            if (mob.getBrain().checkMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ANGRY_AT,
                    net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)) {
                mob.getBrain().setMemoryWithExpiry(net.minecraft.world.entity.ai.memory.MemoryModuleType.ANGRY_AT,
                        player.getUUID(), ticks);
            }
        } finally {
            FORCED_TARGET.remove(mob.getUUID());
        }
    }

    private static boolean revealed(Entity mob, LivingEntity player) {
        Reveal reveal = REVEALED.get(mob.getUUID());
        return reveal != null && reveal.imposter().equals(player.getUUID()) && reveal.until() >= mob.level().getGameTime();
    }

    @SubscribeEvent
    public static void onTarget(LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewAboutToBeSetTarget();
        PuppetType type = target instanceof ServerPlayer player ? possessed(player) : null;
        // monsters leave a puppet alone unless it attacked them
        if (type != null && event.getEntity() instanceof Enemy && Config.PUPPETEER_MONSTERS_IGNORE.get()
                && event.getEntity().getLastHurtByMob() != target
                && !FORCED_TARGET.contains(event.getEntity().getUUID())
                && !revealed(event.getEntity(), target)
                && !(event.getEntity() instanceof Mob mob && hunts(mob, type))) {
            event.setCanceled(true);
        }
        // an evoker's vexes only go for whoever it last hit
        if (event.getEntity() instanceof Mob vex && target != null && !vexAllowed(vex, target)) {
            event.setCanceled(true);
            return;
        }
        if (type != null && type.behaviour().untargetable((ServerPlayer) target, type)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onAttack(net.neoforged.neoforge.event.entity.player.AttackEntityEvent event) {
        Player player = event.getEntity();
        PuppetType type = PuppetType.byId(player.getData(WitchModAttachments.PUPPET_TYPE));
        if (type == null) {
            return;
        }
        PuppetBehaviour behaviour = type.behaviour();
        if (behaviour.blocksMelee(player, type, event.getTarget())) {
            event.setCanceled(true);
            return;
        }
        behaviour.meleeSwung(player, type);
        if (!(player instanceof ServerPlayer sp)) {
            return;
        }
        // anything you attack keeps the grudge after you step out
        if (event.getTarget() instanceof Mob victim) {
            turnOn(victim, sp, Config.PUPPETEER_IMPOSTER_MEMORY_TICKS.get());
            revealImposter(sp, victim);
        }
        if (behaviour.takesOverMelee(sp, type, event.getTarget())) {
            event.setCanceled(true);
        }
    }
}
