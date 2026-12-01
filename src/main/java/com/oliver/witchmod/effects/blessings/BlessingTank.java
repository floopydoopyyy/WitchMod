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
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;

/**
 * a walking wall. a whole extra health bar, but natural regen's slower. a max health modifier, not health boost, so no
 * status icon
 */
public final class BlessingTank extends Effect {
    public static final ResourceLocation HEALTH_ID = EffectUtil.modifierId("blessing_tank_health");

    public BlessingTank() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.COBBLED_DEEPSLATE);
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        applyHealth(target);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        applyHealth(target);  // self heal after death/reload
    }

    @Override
    public void onRemove(ServerPlayer target) {
        EffectUtil.removeModifier(target, Attributes.MAX_HEALTH, HEALTH_ID);
        // max health drops, vanilla clamps current hp next tick
    }

    private static void applyHealth(ServerPlayer target) {
        AttributeInstance health = target.getAttribute(Attributes.MAX_HEALTH);
        if (health != null && !health.hasModifier(HEALTH_ID)) {
            health.addOrUpdateTransientModifier(new AttributeModifier(HEALTH_ID,
                    Config.TANK_BONUS_HEALTH.get(), AttributeModifier.Operation.ADD_VALUE));
        }
    }

    /** small heals are regen ticks, slow those. potions and food are left alone */
    @Override
    public void onHeal(ServerPlayer self, LivingHealEvent event) {
        if (event.getAmount() <= 1.0F) {
            event.setAmount(event.getAmount() * Config.TANK_REGEN_MULT.get().floatValue());
        }
    }
}
