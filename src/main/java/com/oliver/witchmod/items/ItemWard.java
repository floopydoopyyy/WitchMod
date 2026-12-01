package com.oliver.witchmod.items;

import org.jetbrains.annotations.Nullable;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import com.oliver.witchmod.Config;

/**
 * the ward. blocks any curse or blessing someone else casts on you (yours still work), one durability per block.
 * effectmanager decides the block, this does the has-one check and the fx
 */
public final class ItemWard extends Item {
    public ItemWard(Properties properties) {
        super(properties);
    }

    public static boolean hasActiveWard(ServerPlayer player) {
        return findWard(player) != null;
    }

    /** carrying one shows the protected icon so you know it works */
    @Override
    public void inventoryTick(ItemStack stack, net.minecraft.world.level.Level level, net.minecraft.world.entity.Entity entity, int slot, boolean selected) {
        if (!level.isClientSide() && entity instanceof ServerPlayer player && player.tickCount % 20 == 0
                && findWard(player) == stack) {  // only the first ward applies it
            player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    com.oliver.witchmod.data.WitchModMobEffects.PROTECTED, 40, 0, true, false, true));
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.witchmod.ward.desc1").withStyle(ChatFormatting.GRAY));
    }

    public static void onBlock(ServerPlayer target, ServerPlayer caster, boolean curse) {
        ItemStack ward = findWard(target);
        if (ward == null) {
            return;
        }
        // feedback's purely visual, a lash from the caster then a shield block
        WardEffects.startLash(target, caster, curse);
        if (Config.WARD_DURABILITY_DECAYS.get()) {
            ward.hurtAndBreak(1, target.serverLevel(), target, item -> {
                ServerLevel level = target.serverLevel();
                level.playSound(null, target.blockPosition(), SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.8F, 1.0F);
            });
        }
    }

    @Nullable
    private static ItemStack findWard(ServerPlayer player) {
        for (ItemStack stack : player.getInventory().items) {
            if (stack.getItem() instanceof ItemWard) {
                return stack;
            }
        }
        ItemStack off = player.getOffhandItem();
        return off.getItem() instanceof ItemWard ? off : null;
    }
}
