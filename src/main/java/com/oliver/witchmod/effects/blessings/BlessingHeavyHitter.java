package com.oliver.witchmod.effects.blessings;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.effects.Blessings;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.bus.api.SubscribeEvent;
import com.oliver.witchmod.WitchMod;

/** double melee knockback, multiplied on the final strength so it stacks right */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class BlessingHeavyHitter extends Effect {
    /** entity -> tick it was hit, so the knockback hook on the same tick knows */
    private static final Map<Integer, Long> KNOCKBACK_MARK = new HashMap<>();

    public BlessingHeavyHitter() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 42, () -> Items.MACE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    public static void onMeleeHit(ServerPlayer attacker, LivingEntity victim) {
        KNOCKBACK_MARK.put(victim.getId(), victim.level().getGameTime());
        victim.level().playSound(null, victim.blockPosition(),
                com.oliver.witchmod.data.WitchModSounds.BIG_HIT.get(),
                net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 1.0F);
        Blessings.HEAVY_HITTER.get().markDiscoveredByVictim(attacker);
    }

    public static float knockbackMultiplier(LivingEntity victim) {
        Long tick = KNOCKBACK_MARK.get(victim.getId());
        if (tick == null) {
            return 1.0F;
        }
        if (tick == victim.level().getGameTime()) {
            return Config.HEAVY_HITTER_KNOCKBACK_MULT.get().floatValue();
        }
        KNOCKBACK_MARK.remove(victim.getId());  // stale, clean it up
        return 1.0F;
    }

    @Override
    public void onHurtOther(ServerPlayer self, LivingEntity victim, LivingIncomingDamageEvent event) {
        if (event.getSource().getDirectEntity() == self && victim != self) {
            onMeleeHit(self, victim);
            event.setAmount(event.getAmount() + Config.HEAVY_HITTER_FLAT_DAMAGE.get().floatValue());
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
