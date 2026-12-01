package com.oliver.witchmod.effects.blessings;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.data.WitchModAttachments;

/** walk on water, crouch to sink. water only, not lava. the walking is client side off the synced flag */
public final class BlessingJesus extends Effect {
    private static final ResourceLocation SPEED_ID = EffectUtil.modifierId("blessing_jesus_depth_strider");

    public BlessingJesus() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 28, () -> Items.LILY_PAD);
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.JESUS_ACTIVE, 1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        AttributeInstance speed = target.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        int ds = depthStriderLevel(target);
        double want = ds > 0 && onWaterSurface(target)
                ? ds * Config.JESUS_DEPTH_STRIDER_SPEED_PER_LEVEL.get()
                : 0.0;
        AttributeModifier current = speed.getModifier(SPEED_ID);
        if (want > 0.0) {
            if (current == null || Math.abs(current.amount() - want) > 1.0E-6) {
                EffectUtil.removeModifier(target, Attributes.MOVEMENT_SPEED, SPEED_ID);
                EffectUtil.addModifier(target, Attributes.MOVEMENT_SPEED, SPEED_ID, want,
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            }
        } else if (current != null) {
            EffectUtil.removeModifier(target, Attributes.MOVEMENT_SPEED, SPEED_ID);
        }
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.JESUS_ACTIVE, -1);
        EffectUtil.removeModifier(target, Attributes.MOVEMENT_SPEED, SPEED_ID);
    }

    private static int depthStriderLevel(ServerPlayer player) {
        ItemStack boots = player.getItemBySlot(EquipmentSlot.FEET);
        if (boots.isEmpty()) {
            return 0;
        }
        Holder<Enchantment> depthStrider = player.level().registryAccess()
.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.DEPTH_STRIDER);
        return EnchantmentHelper.getItemEnchantmentLevel(depthStrider, boots);
    }

    /** doesnt check onground on purpose, standing on water never counts */
    private static boolean onWaterSurface(ServerPlayer player) {
        if (player.isShiftKeyDown() || player.getAbilities().flying || player.isUnderWater()) {
            return false;
        }
        return player.level().getFluidState(player.blockPosition()).is(FluidTags.WATER)
                || player.level().getFluidState(player.blockPosition().below()).is(FluidTags.WATER);
    }
}
