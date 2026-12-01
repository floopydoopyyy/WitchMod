package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * everything you're holding is stuck to you. you cant drop stuff or take armour off. containers still work, it's an
 * inconvenience not a lockout. armour gets put back on rather than locked, a lock fights too much of vanilla
 */
public final class CurseSticky extends Effect {
    /** so mashing drop doesnt machine gun the sound */
    private static final int SQUELCH_COOLDOWN_TICKS = 12;
    private static final Map<UUID, Long> NEXT_SQUELCH = EffectState.saved("sticky/next_squelch", Codec.LONG);

    public CurseSticky() {
        super(EffectCategory.CURSE, EffectCostTier.MODERATE, 30, () -> Items.HONEY_BOTTLE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.STICKY_ACTIVE, 1);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.STICKY_ACTIVE, -1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (target.getData(WitchModAttachments.STICKY_ACTIVE) < 0) {
            target.setData(WitchModAttachments.STICKY_ACTIVE, 1);  // self heal after relog
        }
    }

    public static void onArmourRemoved(ServerPlayer player, EquipmentSlot slot,
                                       ItemStack removed, ItemStack replacement) {
        if (!Config.STICKY_BLOCKS_ARMOUR.get() || removed.isEmpty()) {
            return;
        }
        if (slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
            return;  // hands are handled by the drop block
        }
        if (!player.isAlive() || player.isDeadOrDying()) {
            return;  // death drops are deliberately unaffected
        }
        // only give it back if we can find where it went, if it broke restoring it would dupe it
        if (!reclaim(player, removed)) {
            return;
        }
        // a swap is still taking it off, or a leather cap would beat the curse
        if (!replacement.isEmpty()) {
            player.containerMenu.setCarried(replacement);
        }
        player.setItemSlot(slot, removed);
        player.containerMenu.broadcastChanges();
        squelch(player);
    }

    public static void squelch(ServerPlayer player) {
        long now = player.level().getGameTime();
        Long allowed = NEXT_SQUELCH.get(player.getUUID());
        if (allowed != null && now < allowed) {
            return;
        }
        NEXT_SQUELCH.put(player.getUUID(), now + SQUELCH_COOLDOWN_TICKS);

        ServerLevel level = player.serverLevel();
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.PLAYERS,
                0.7F, 0.7F + player.getRandom().nextFloat() * 0.2F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SLIME_BLOCK_HIT, SoundSource.PLAYERS,
                0.4F, 0.8F + player.getRandom().nextFloat() * 0.2F);
        // a few drips, not a honey fountain
        level.sendParticles(ParticleTypes.FALLING_HONEY,
                player.getX(), player.getY() + 1.1, player.getZ(), 6, 0.35, 0.25, 0.35, 0.0);
        level.sendParticles(ParticleTypes.ITEM_SLIME,
                player.getX(), player.getY() + 1.0, player.getZ(), 3, 0.3, 0.2, 0.3, 0.01);
    }

    private static boolean reclaim(ServerPlayer player, ItemStack removed) {
        AbstractContainerMenu menu = player.containerMenu;
        if (ItemStack.isSameItemSameComponents(menu.getCarried(), removed)) {
            menu.setCarried(ItemStack.EMPTY);
            return true;
        }
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (ItemStack.isSameItemSameComponents(inventory.getItem(slot), removed)) {
                inventory.setItem(slot, ItemStack.EMPTY);
                return true;
            }
        }
        return false;
    }

    /** the client blocks the drop key too, this is the real gate */
    @Override
    public void onToss(ServerPlayer self, ItemTossEvent event) {
        if (!Config.STICKY_BLOCKS_DROPPING.get()) {
            return;
        }
        event.setCanceled(true);
        // cancelling alone deletes the item, neoforge already took it out, so put it back
        self.getInventory().placeItemBackInInventory(event.getEntity().getItem());
        squelch(self);
    }

    @Override
    public void onEquipmentChange(ServerPlayer self, LivingEquipmentChangeEvent event) {
        if (!event.getFrom().isEmpty()) {  // something was actually taken off
            onArmourRemoved(self, event.getSlot(), event.getFrom(), event.getTo());
        }
    }
}
