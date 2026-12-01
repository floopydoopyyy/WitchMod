package com.oliver.witchmod.effects.blessings;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModSounds;
import com.oliver.witchmod.effects.Blessings;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.bus.api.SubscribeEvent;
import com.oliver.witchmod.WitchMod;

/** assassin's edge. hits from behind do a lot more and knock back less. more generous for mobs than players */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class BlessingBackstabbing extends Effect {
    /** entity -> tick a backstab landed, so the knockback hook on the same tick knows */
    private static final Map<Integer, Long> KNOCKBACK_MARK = new HashMap<>();

    public BlessingBackstabbing() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 40, () -> Items.NETHER_BRICK);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    public static float onMeleeHit(ServerPlayer attacker, LivingEntity victim) {
        if (!isBehind(attacker, victim)) {
            return 1.0F;
        }
        KNOCKBACK_MARK.put(victim.getId(), victim.level().getGameTime());
        victim.level().playSound(null, victim.blockPosition(), WitchModSounds.GLADIATOR_RIPOSTE.get(),
                SoundSource.PLAYERS, 0.8F, Config.BACKSTAB_SOUND_PITCH.get().floatValue());
        Vec3 c = victim.position().add(0, victim.getBbHeight() * 0.6, 0);
        ((net.minecraft.server.level.ServerLevel) victim.level()).sendParticles(
                net.minecraft.core.particles.ParticleTypes.CRIT, c.x, c.y, c.z, 12, 0.2, 0.2, 0.2, 0.3);
        Blessings.BACKSTABBING.get().markDiscoveredByVictim(attacker);
        return Config.BACKSTAB_DAMAGE_MULT.get().floatValue();
    }

    public static float knockbackMultiplier(LivingEntity victim) {
        Long tick = KNOCKBACK_MARK.remove(victim.getId());
        if (tick != null && tick == victim.level().getGameTime()) {
            return Config.BACKSTAB_KNOCKBACK_MULT.get().floatValue();
        }
        return 1.0F;
    }

    /** rear arc check, mobs get a wider one */
    private static boolean isBehind(ServerPlayer attacker, LivingEntity victim) {
        float yaw = victim instanceof Mob mob ? mob.yBodyRot : victim.getYRot();
        Vec3 facing = new Vec3(-Mth.sin(yaw * Mth.DEG_TO_RAD), 0, Mth.cos(yaw * Mth.DEG_TO_RAD));
        Vec3 toAttacker = attacker.position().subtract(victim.position());
        Vec3 flat = new Vec3(toAttacker.x, 0, toAttacker.z);
        if (flat.lengthSqr() < 1.0e-4) {
            return false;
        }
        double dot = facing.dot(flat.normalize());
        double threshold = victim instanceof Player ? Config.BACKSTAB_PLAYER_DOT.get() : Config.BACKSTAB_MOB_DOT.get();
        return dot <= threshold;
    }

    @Override
    public void onHurtOther(ServerPlayer self, LivingEntity victim, LivingIncomingDamageEvent event) {
        if (event.getSource().getDirectEntity() == self && victim != self) {
            float mult = onMeleeHit(self, victim);
            if (mult != 1.0F) {
                event.setAmount(event.getAmount() * mult);
            }
        }
    }

    @SubscribeEvent
    static void onKnockback(LivingKnockBackEvent event) {
        float mult = knockbackMultiplier(event.getEntity());
        if (mult != 1.0F) {
            event.setStrength(event.getStrength() * mult);
        }
    }
}
