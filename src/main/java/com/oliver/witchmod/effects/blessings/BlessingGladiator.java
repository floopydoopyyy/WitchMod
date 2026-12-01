package com.oliver.witchmod.effects.blessings;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.data.WitchModSounds;
import com.oliver.witchmod.effects.Blessings;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import com.oliver.witchmod.data.EffectState;

/**
 * a duellist's edge. right click a sword or axe for a short parry window, turn a frontal hit aside and hit back harder.
 * a bit of leeway after a hit lands, perfect parries for good timing, projectiles get reflected. whiff and you're
 * punished for it
 */
public final class BlessingGladiator extends Effect {
    private record Riposte(int attackerId, long tick, float damage, boolean perfect) {}
    private record PendingHit(int attackerId, float damage, long tick) {}

    private static final Map<UUID, Riposte> PENDING_RIPOSTE = EffectState.session("gladiator/pending_riposte");
    private static final Map<UUID, PendingHit> PENDING_HIT = EffectState.session("gladiator/pending_hit");
    /** when the window opened, projectiles use it for a wider catch */
    private static final Map<UUID, Long> WINDOW_OPEN = EffectState.session("gladiator/window_open");
    @Nullable private static Field attackTickerField;
    private static boolean attackTickerResolved;

    public BlessingGladiator() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 42, () -> Items.GOLDEN_SWORD);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.GLADIATOR_ACTIVE, 1);
        target.setData(WitchModAttachments.GLADIATOR_PARRY_END, 0L);
        target.setData(WitchModAttachments.GLADIATOR_COOLDOWN_END, 0L);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (target.getData(WitchModAttachments.GLADIATOR_ACTIVE) != 1) {
            target.setData(WitchModAttachments.GLADIATOR_ACTIVE, 1);  // self heal after respawn
        }
        long now = target.serverLevel().getGameTime();

        long parryEnd = target.getData(WitchModAttachments.GLADIATOR_PARRY_END);
        if (parryEnd > 0 && now >= parryEnd) {
            whiff(target, now);  // the hud carries the ready state, no ambient sparkle
        }

        Riposte r = PENDING_RIPOSTE.get(target.getUUID());
        if (r != null && now >= r.tick()) {
            PENDING_RIPOSTE.remove(target.getUUID());
            executeRiposte(target, r);
        }
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.GLADIATOR_ACTIVE, -1);
        target.setData(WitchModAttachments.GLADIATOR_PARRY_END, 0L);
        PENDING_RIPOSTE.remove(target.getUUID());
        PENDING_HIT.remove(target.getUUID());
        WINDOW_OPEN.remove(target.getUUID());
    }

    public static boolean isParryWeapon(ItemStack stack) {
        return stack.getItem() instanceof SwordItem || stack.getItem() instanceof AxeItem;
    }

    public static void recordLeewayHit(ServerPlayer player, int attackerId, float damage) {
        PENDING_HIT.put(player.getUUID(), new PendingHit(attackerId, damage, player.serverLevel().getGameTime()));
    }

    public static void tryStartParry(ServerPlayer player) {
        if (player.isBlocking() || !isParryWeapon(player.getMainHandItem())) {
            return;
        }
        long now = player.serverLevel().getGameTime();

        // leeway: caught a hit a moment ago? parry it retroactively
        PendingHit ph = PENDING_HIT.get(player.getUUID());
        if (ph != null && now - ph.tick() <= Config.GLADIATOR_LEEWAY_TICKS.get() && player.isAlive()) {
            Entity attacker = player.serverLevel().getEntity(ph.attackerId());
            if (attacker instanceof LivingEntity living && living.isAlive() && isFront(player, attacker.position())) {
                PENDING_HIT.remove(player.getUUID());
                player.heal(ph.damage());
                player.setDeltaMovement(0.0, player.getDeltaMovement().y, 0.0);
                player.hurtMarked = true;
                boolean perfect = now - ph.tick() <= Config.GLADIATOR_PERFECT_TICKS.get();
                succeedMeleeParry(player, living, perfect);
                return;
            }
        }

        if (now < player.getData(WitchModAttachments.GLADIATOR_COOLDOWN_END)
                || player.getData(WitchModAttachments.GLADIATOR_PARRY_END) > 0) {
            return;
        }
        long end = now + Config.GLADIATOR_WINDOW_TICKS.get();
        player.setData(WitchModAttachments.GLADIATOR_PARRY_END, end);
        player.setData(WitchModAttachments.GLADIATOR_LOCK_END, end);  // committed, no switching till it resolves
        WINDOW_OPEN.put(player.getUUID(), now);
        player.serverLevel().playSound(null, player.blockPosition(),
                WitchModSounds.GLADIATOR_WHIFF.get(), SoundSource.PLAYERS, 0.7F, 1.1F);
    }

    /** true = parried, caller cancels the damage */
    public static boolean tryParry(ServerPlayer player, Entity attacker) {
        if (player.isBlocking() || !(attacker instanceof LivingEntity living) || !isParryWeapon(player.getMainHandItem())) {
            return false;
        }
        long now = player.serverLevel().getGameTime();
        long parryEnd = player.getData(WitchModAttachments.GLADIATOR_PARRY_END);
        if (parryEnd <= 0 || now >= parryEnd || !isFront(player, attacker.position())) {
            return false;
        }
        // perfect if it landed in the first few ticks of the window
        boolean perfect = (parryEnd - now) >= (Config.GLADIATOR_WINDOW_TICKS.get() - Config.GLADIATOR_PERFECT_TICKS.get());
        succeedMeleeParry(player, living, perfect);
        return true;
    }

    /** an empty parry: a blockable non-melee hit (explosion etc) during the window */
    public static boolean tryEmptyParry(ServerPlayer player, net.minecraft.world.damagesource.DamageSource source) {
        if (player.isBlocking() || !isParryWeapon(player.getMainHandItem())
                || source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_SHIELD)) {
            return false;
        }
        long now = player.serverLevel().getGameTime();
        long parryEnd = player.getData(WitchModAttachments.GLADIATOR_PARRY_END);
        if (parryEnd <= 0 || now >= parryEnd) {
            return false;
        }
        Vec3 srcPos = source.getSourcePosition();
        if (srcPos != null && !isFront(player, srcPos)) {
            return false;  // must face it, like a shield
        }
        // no riposte, no swing cooldown, you didnt swing
        ServerLevel level = player.serverLevel();
        WINDOW_OPEN.remove(player.getUUID());
        player.setData(WitchModAttachments.GLADIATOR_PARRY_END, 0L);
        player.setData(WitchModAttachments.GLADIATOR_LOCK_END, now);
        player.setData(WitchModAttachments.GLADIATOR_COOLDOWN_END,
                now + Math.round(Config.GLADIATOR_COOLDOWN_SECONDS.get() * 20.0));
        level.playSound(null, player.blockPosition(), WitchModSounds.GLADIATOR_PARRY.get(), SoundSource.PLAYERS, 1.0F, 1.1F);
        parryFx(player, srcPos != null ? srcPos : player.position().add(player.getLookAngle()), false);
        shake(player, Config.GLADIATOR_SHAKE_STRENGTH.get(), now);
        Blessings.GLADIATOR.get().markDiscoveredByVictim(player);
        return true;
    }

    public static boolean tryParryProjectile(ServerPlayer player, Projectile projectile) {
        if (player.isBlocking() || !isParryWeapon(player.getMainHandItem())) {
            return false;
        }
        long now = player.serverLevel().getGameTime();
        // projectiles get a wider window than melee
        Long open = WINDOW_OPEN.get(player.getUUID());
        if (open == null) {
            return false;
        }
        int lenient = Config.GLADIATOR_PROJECTILE_LEEWAY_TICKS.get();
        if (now < open - lenient || now > open + Config.GLADIATOR_WINDOW_TICKS.get() + lenient) {
            return false;
        }
        Vec3 vel = projectile.getDeltaMovement();
        if (vel.lengthSqr() < 1.0e-6 || player.getLookAngle().dot(vel.normalize().scale(-1.0)) < Config.GLADIATOR_FRONT_DOT.get()) {
            return false;
        }

        ServerLevel level = player.serverLevel();
        WINDOW_OPEN.remove(player.getUUID());
        player.setData(WitchModAttachments.GLADIATOR_PARRY_END, 0L);
        player.setData(WitchModAttachments.GLADIATOR_LOCK_END, now);
        player.setData(WitchModAttachments.GLADIATOR_COOLDOWN_END,
                now + Math.round(Config.GLADIATOR_COOLDOWN_SECONDS.get() * 20.0));
        setWeaponCooldown(player, Config.GLADIATOR_SWORD_COOLDOWN_TICKS.get());

        // sends it where you're aiming, with a soft assist
        Vec3 look = player.getLookAngle();
        Vec3 aim = look;
        LivingEntity assist = coneTarget(player, look, Config.GLADIATOR_REFLECT_AIM_CONE.get(), Config.GLADIATOR_REFLECT_AIM_RANGE.get());
        if (assist != null) {
            Vec3 toTarget = assist.getEyePosition().subtract(player.getEyePosition()).normalize();
            double bias = Config.GLADIATOR_REFLECT_AIM_BIAS.get();
            aim = look.scale(1.0 - bias).add(toTarget.scale(bias)).normalize();
        }
        projectile.setOwner(player);
        projectile.shoot(aim.x, aim.y, aim.z, Config.GLADIATOR_REFLECT_SPEED.get().floatValue(), 0.0F);
        Vec3 nudge = projectile.getDeltaMovement().normalize().scale(0.6);
        projectile.setPos(projectile.getX() + nudge.x, projectile.getY() + nudge.y, projectile.getZ() + nudge.z);

        level.playSound(null, player.blockPosition(), WitchModSounds.GLADIATOR_REFLECT.get(), SoundSource.PLAYERS, 0.9F, 1.0F);
        reflectFx(player, look);
        shake(player, Config.GLADIATOR_SHAKE_STRENGTH.get() * 0.6, now);
        Blessings.GLADIATOR.get().markDiscoveredByVictim(player);
        return true;
    }

    private static void succeedMeleeParry(ServerPlayer player, LivingEntity attacker, boolean perfect) {
        long now = player.serverLevel().getGameTime();
        WINDOW_OPEN.remove(player.getUUID());
        player.setData(WitchModAttachments.GLADIATOR_PARRY_END, 0L);
        player.setData(WitchModAttachments.GLADIATOR_LOCK_END, now);
        player.setData(WitchModAttachments.GLADIATOR_COOLDOWN_END,
                now + Math.round(Config.GLADIATOR_COOLDOWN_SECONDS.get() * 20.0));
        setWeaponCooldown(player, Config.GLADIATOR_SWORD_COOLDOWN_TICKS.get());

        float weaponDamage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        PENDING_RIPOSTE.put(player.getUUID(),
                new Riposte(attacker.getId(), now + Config.GLADIATOR_RIPOSTE_DELAY_TICKS.get(), weaponDamage, perfect));

        ServerLevel level = player.serverLevel();
        level.playSound(null, player.blockPosition(), WitchModSounds.GLADIATOR_PARRY.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        if (perfect) {
            level.playSound(null, player.blockPosition(), WitchModSounds.GLADIATOR_PERFECT.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        }
        parryFx(player, attacker.position(), perfect);
        shake(player, Config.GLADIATOR_SHAKE_STRENGTH.get() * (perfect ? 1.7 : 1.0), now);
        Blessings.GLADIATOR.get().markDiscoveredByVictim(player);
        // parry frenzy synergy with berserker: clean parries bank stacks
        if (com.oliver.witchmod.synergy.Synergies.PARRY_FRENZY.activeFor(player)) {
            BlessingBerserker.addStacks(player, Config.BERSERKER_GLADIATOR_PARRY_STACKS.get());
        }
    }

    private static void whiff(ServerPlayer player, long now) {
        player.setData(WitchModAttachments.GLADIATOR_PARRY_END, 0L);
        player.setData(WitchModAttachments.GLADIATOR_LOCK_END, now + Config.GLADIATOR_WHIFF_LOCK_EXTRA_TICKS.get());
        player.setData(WitchModAttachments.GLADIATOR_COOLDOWN_END,
                now + Math.round(Config.GLADIATOR_WHIFF_COOLDOWN_SECONDS.get() * 20.0));
        setWeaponCooldown(player, Config.GLADIATOR_AXE_COOLDOWN_TICKS.get());
        ServerLevel level = player.serverLevel();
        level.playSound(null, player.blockPosition(), WitchModSounds.GLADIATOR_WHIFF.get(), SoundSource.PLAYERS, 0.8F, 0.9F);
        Vec3 c = player.position().add(player.getLookAngle().scale(0.5)).add(0, 1.1, 0);
        level.sendParticles(ParticleTypes.SMOKE, c.x, c.y, c.z, 6, 0.15, 0.15, 0.15, 0.02);
        level.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 4, 0.15, 0.15, 0.15, 0.05);
        shake(player, Config.GLADIATOR_SHAKE_STRENGTH.get() * 0.5, now);
    }

    private static void executeRiposte(ServerPlayer player, Riposte r) {
        ServerLevel level = player.serverLevel();
        player.swing(InteractionHand.MAIN_HAND, true);
        level.playSound(null, player.blockPosition(), WitchModSounds.GLADIATOR_WHIFF.get(), SoundSource.PLAYERS, 0.9F, 1.1F);

        Entity target = level.getEntity(r.attackerId());
        if (!(target instanceof LivingEntity victim) || !victim.isAlive()) {
            return;  // they got away, the swing flails
        }
        float mult = r.perfect() ? Config.GLADIATOR_PERFECT_DAMAGE_MULT.get().floatValue()
                : Config.GLADIATOR_RIPOSTE_DAMAGE_MULT.get().floatValue();
        if (r.perfect()) {
            // stun so the knockback isn't shrugged off
            int stun = Config.GLADIATOR_PERFECT_STUN_TICKS.get();
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, stun, 6, false, true));
            victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, stun, 1, false, true));
        }
        victim.invulnerableTime = 0;
        victim.hurt(player.damageSources().playerAttack(player), r.damage() * mult);
        double kb = Config.GLADIATOR_RIPOSTE_KNOCKBACK.get() * (r.perfect() ? 1.4 : 1.0);
        victim.knockback(kb, player.getX() - victim.getX(), player.getZ() - victim.getZ());

        level.playSound(null, victim.blockPosition(), WitchModSounds.GLADIATOR_RIPOSTE.get(), SoundSource.PLAYERS, 1.0F, r.perfect() ? 1.15F : 1.0F);
        riposteFx(victim, r.perfect());
    }

    private static void parryFx(ServerPlayer player, Vec3 attackerPos, boolean perfect) {
        ServerLevel level = player.serverLevel();
        Vec3 guard = player.position().add(0, 1.1, 0);
        level.sendParticles(ParticleTypes.CRIT, guard.x, guard.y, guard.z, perfect ? 8 : 5, 0.2, 0.2, 0.2, 0.2);

        Vec3 dir = attackerPos.subtract(player.position()).normalize();
        for (int i = 1; i <= 2; i++) {
            Vec3 p = guard.add(dir.scale(0.45 * i));
            level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0.04, 0.04, 0.04, 0.02);
        }
        if (perfect) {
            level.sendParticles(ParticleTypes.END_ROD, guard.x, guard.y, guard.z, 6, 0.25, 0.25, 0.25, 0.06);
            level.sendParticles(ParticleTypes.FLASH, guard.x, guard.y, guard.z, 1, 0, 0, 0, 0);
        }
    }

    private static void riposteFx(LivingEntity victim, boolean perfect) {
        ServerLevel level = (ServerLevel) victim.level();
        Vec3 c = victim.position().add(0, victim.getBbHeight() * 0.6, 0);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, perfect ? 12 : 7, 0.25, 0.25, 0.25, 0.25);
        if (perfect) {
            level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 6, 0.25, 0.25, 0.25, 0.08);
        }
    }

    private static void reflectFx(ServerPlayer player, Vec3 look) {
        ServerLevel level = player.serverLevel();
        Vec3 guard = player.getEyePosition().add(look.scale(0.4));
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, guard.x, guard.y, guard.z, 1, 0, 0, 0, 0);
        for (int i = 1; i <= 3; i++) {
            Vec3 p = guard.add(look.scale(0.55 * i));
            level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0.03, 0.03, 0.03, 0.02);
        }
    }

    @Nullable
    private static LivingEntity coneTarget(ServerPlayer player, Vec3 look, double coneDegrees, double range) {
        double minDot = Math.cos(Math.toRadians(coneDegrees));
        Vec3 eye = player.getEyePosition();
        LivingEntity best = null;
        double bestDot = minDot;
        AABB box = player.getBoundingBox().inflate(range);
        for (LivingEntity e : player.serverLevel().getEntitiesOfClass(LivingEntity.class, box,
                en -> en != player && en.isAlive() && en.attackable())) {
            Vec3 to = e.getEyePosition().subtract(eye);
            if (to.lengthSqr() < 1.0e-4) {
                continue;
            }
            double dot = look.dot(to.normalize());
            if (dot > bestDot) {
                bestDot = dot;
                best = e;
            }
        }
        return best;
    }

    private static boolean isFront(ServerPlayer player, Vec3 sourcePos) {
        Vec3 to = sourcePos.subtract(player.position());
        Vec3 flat = new Vec3(to.x, 0, to.z);
        if (flat.lengthSqr() < 1.0e-4) {
            return true;
        }
        Vec3 look = player.getLookAngle();
        return new Vec3(look.x, 0, look.z).normalize().dot(flat.normalize()) >= Config.GLADIATOR_FRONT_DOT.get();
    }

    private static void shake(ServerPlayer player, double strength, long now) {
        player.setData(WitchModAttachments.GLADIATOR_SHAKE_STRENGTH, strength);
        player.setData(WitchModAttachments.GLADIATOR_SHAKE_END, now + Config.GLADIATOR_SHAKE_TICKS.get());
    }

    /** a fixed swing cooldown whatever weapon you're holding */
    private static void setWeaponCooldown(ServerPlayer player, int cooldownTicks) {
        if (!attackTickerResolved) {
            attackTickerResolved = true;
            try {
                attackTickerField = LivingEntity.class.getDeclaredField("attackStrengthTicker");
                attackTickerField.setAccessible(true);
            } catch (ReflectiveOperationException | RuntimeException e) {
                WitchMod.LOGGER.warn("[Gladiator] Could not access attackStrengthTicker; the swing-cooldown effect is skipped.", e);
                attackTickerField = null;
            }
        }
        if (attackTickerField != null) {
            try {
                attackTickerField.setInt(player, (int) player.getCurrentItemAttackStrengthDelay() - cooldownTicks);
            } catch (ReflectiveOperationException ignored) {
                // non-fatal
            }
        }
        // the attack indicator reads the client's ticker, so sync the ready tick down
        player.setData(WitchModAttachments.GLADIATOR_WEAPON_READY, player.serverLevel().getGameTime() + cooldownTicks);
    }

    @Override
    public void onRightClickItem(ServerPlayer self, PlayerInteractEvent.RightClickItem event) {
        if (isParryWeapon(event.getItemStack())) {
            tryStartParry(self);
        }
    }

    /** melee = full parry + riposte, anything a shield could block = empty parry */
    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        if (event.getSource().getDirectEntity() != null && tryParry(self, event.getSource().getDirectEntity())) {
            event.setCanceled(true);
            return;
        }
        if (tryEmptyParry(self, event.getSource())) {
            event.setCanceled(true);
        }
    }

    /** unparried hit: remember it briefly for leeway */
    @Override
    public void onDamaged(ServerPlayer self, LivingDamageEvent.Post event) {
        if (event.getSource().getDirectEntity() instanceof LivingEntity attacker && attacker != self) {
            recordLeewayHit(self, attacker.getId(), event.getNewDamage());
        }
    }

    @Override
    public void onStruckByProjectile(ServerPlayer self, Projectile projectile, ProjectileImpactEvent event) {
        if (tryParryProjectile(self, projectile)) {
            event.setCanceled(true);
        }
    }
}
