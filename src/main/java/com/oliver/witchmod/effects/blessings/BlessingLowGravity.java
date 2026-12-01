package com.oliver.witchmod.effects.blessings;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;

/**
 * you're constantly light, big floaty hops and slow falls. done with vanilla's gravity attribute instead of jump boost
 * / slow falling so it actually feels like the moon
 */
public final class BlessingLowGravity extends Effect {
    public static final ResourceLocation GRAVITY_ID = EffectUtil.modifierId("blessing_low_gravity");
    public static final ResourceLocation JUMP_ID = EffectUtil.modifierId("blessing_low_gravity_jump");

    public BlessingLowGravity() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.ENDER_EYE);
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        applyModifiers(target);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        applyModifiers(target);  // self heal after reload or respawn
    }

    @Override
    public void onRemove(ServerPlayer target) {
        EffectUtil.removeModifier(target, Attributes.GRAVITY, GRAVITY_ID);
        EffectUtil.removeModifier(target, Attributes.JUMP_STRENGTH, JUMP_ID);
    }

    private static void applyModifiers(ServerPlayer target) {
        AttributeInstance gravity = target.getAttribute(Attributes.GRAVITY);
        if (gravity != null && !gravity.hasModifier(GRAVITY_ID)) {
            gravity.addOrUpdateTransientModifier(new AttributeModifier(GRAVITY_ID,
                    Config.LOW_GRAVITY_GRAVITY_MULT.get() - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        AttributeInstance jump = target.getAttribute(Attributes.JUMP_STRENGTH);
        if (jump != null && !jump.hasModifier(JUMP_ID)) {
            jump.addOrUpdateTransientModifier(new AttributeModifier(JUMP_ID,
                    Config.LOW_GRAVITY_JUMP_MULT.get() - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    public static float fallDamageMultiplier() {
        return Config.LOW_GRAVITY_FALL_DAMAGE_MULT.get().floatValue();
    }

    @Override
    public void onFall(ServerPlayer self, LivingFallEvent event) {
        event.setDamageMultiplier(event.getDamageMultiplier() * fallDamageMultiplier());
    }
}
