package com.oliver.witchmod.effects.blessings;

import java.util.HashMap;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.data.WitchModAttachments;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import com.oliver.witchmod.effects.Blessings;
import com.oliver.witchmod.data.EffectManager;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.bus.api.SubscribeEvent;
import com.oliver.witchmod.WitchMod;

/**
 * shadow quick. faster, quieter, double jump, swing whoosh, smoke, and your hits barely knock back so you can keep at
 * them. the movement bits are client side
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class BlessingNinja extends Effect {
    public static final ResourceLocation SPEED_ID = EffectUtil.modifierId("blessing_ninja_speed");
    public static final ResourceLocation ATTACK_ID = EffectUtil.modifierId("blessing_ninja_attack");

    /** entity -> tick a ninja hit it, for the same tick knockback hook */
    private static final Map<Integer, Long> KNOCKBACK_MARK = new HashMap<>();

    public static void onMeleeHit(LivingEntity victim) {
        KNOCKBACK_MARK.put(victim.getId(), victim.level().getGameTime());
    }

    public static float knockbackMultiplier(LivingEntity victim) {
        Long tick = KNOCKBACK_MARK.get(victim.getId());
        if (tick == null) {
            return 1.0F;
        }
        if (tick == victim.level().getGameTime()) {
            return Config.NINJA_KNOCKBACK_MULT.get().floatValue();
        }
        KNOCKBACK_MARK.remove(victim.getId());
        return 1.0F;
    }

    public BlessingNinja() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 42, () -> Items.BLACK_DYE);
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.NINJA_ACTIVE, 1);
        applyModifiers(target);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (target.getData(WitchModAttachments.NINJA_ACTIVE) != 1) {
            target.setData(WitchModAttachments.NINJA_ACTIVE, 1);
        }
        applyModifiers(target);  // self heal after death/reload
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.NINJA_ACTIVE, -1);
        EffectUtil.removeModifier(target, Attributes.MOVEMENT_SPEED, SPEED_ID);
        EffectUtil.removeModifier(target, Attributes.ATTACK_SPEED, ATTACK_ID);
    }

    private static void applyModifiers(ServerPlayer target) {
        AttributeInstance speed = target.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && !speed.hasModifier(SPEED_ID)) {
            speed.addOrUpdateTransientModifier(new AttributeModifier(SPEED_ID,
                    Config.NINJA_SPRINT_SPEED.get(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        AttributeInstance attack = target.getAttribute(Attributes.ATTACK_SPEED);
        if (attack != null && !attack.hasModifier(ATTACK_ID)) {
            attack.addOrUpdateTransientModifier(new AttributeModifier(ATTACK_ID,
                    Config.NINJA_ATTACK_SPEED.get(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    /** unless you're boosting knockback too, then it's off */
    @Override
    public void onAttack(ServerPlayer self, Entity target, AttackEntityEvent event) {
        if (target instanceof LivingEntity victim
                && !EffectManager.isActive(self, Blessings.HEAVY_HITTER)
                && !EffectManager.isActive(self, Blessings.MAIN_CHARACTER)) {
            onMeleeHit(victim);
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
