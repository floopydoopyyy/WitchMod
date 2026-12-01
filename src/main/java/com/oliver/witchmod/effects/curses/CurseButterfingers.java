package com.oliver.witchmod.effects.curses;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.Curses;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * whatever's in your hands has a habit of slipping. randomly, when you get hit, or when you swing a tool. all share one
 * cooldown so a bad moment cant strip you bare
 */
public final class CurseButterfingers extends Effect {
    public CurseButterfingers() {
        super(EffectCategory.CURSE, EffectCostTier.MODERATE, 30, () -> Items.MILK_BUCKET);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public String debugForce(ServerPlayer target, String arg) {
        return dropSomething(target) ? "fumbled something out of your hands" : "nothing droppable in hand/hotbar";
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (EffectUtil.every(ticksRemaining, Config.BUTTERFINGERS_PASSIVE_INTERVAL_TICKS.get())) {
            tryFumble(target, Config.BUTTERFINGERS_PASSIVE_CHANCE_PERCENT.get());
        }
    }

    public static void onDamaged(ServerPlayer player) {
        tryFumble(player, Config.BUTTERFINGERS_ON_DAMAGE_CHANCE_PERCENT.get());
    }

    public static void onToolSwing(ServerPlayer player) {
        tryFumble(player, Config.BUTTERFINGERS_ON_SWING_CHANCE_PERCENT.get());
    }

    /** the cooldown only resets on an actual drop */
    private static void tryFumble(ServerPlayer player, int chancePercent) {
        long now = player.serverLevel().getGameTime();
        if (now < player.getData(WitchModAttachments.BUTTERFINGERS_NEXT_ALLOWED)) {
            return;
        }
        if (player.getRandom().nextInt(100) >= chancePercent) {
            return;
        }
        // stuck fingers synergy: sticky catches it, nothing leaves your hands
        if (com.oliver.witchmod.synergy.Synergies.STUCK_FINGERS.activeFor(player)) {
            player.swing(InteractionHand.MAIN_HAND, true);
            CurseSticky.squelch(player);
            player.setData(WitchModAttachments.BUTTERFINGERS_NEXT_ALLOWED,
                    now + Config.BUTTERFINGERS_COOLDOWN_TICKS.get());
            Curses.BUTTERFINGERS.value().markDiscoveredByVictim(player);
            return;
        }
        if (!dropSomething(player)) {
            return;  // nothing to lose, dont burn the cooldown
        }
        player.setData(WitchModAttachments.BUTTERFINGERS_NEXT_ALLOWED,
                now + Config.BUTTERFINGERS_COOLDOWN_TICKS.get());
        Curses.BUTTERFINGERS.value().markDiscoveredByVictim(player);
    }

    /** the most embarrassing thing first: your main hand, then offhand */
    private static boolean dropSomething(ServerPlayer player) {
        if (dropFromHand(player, InteractionHand.MAIN_HAND) || dropFromHand(player, InteractionHand.OFF_HAND)) {
            return true;
        }
        if (!Config.BUTTERFINGERS_DROP_FROM_HOTBAR.get()) {
            return false;
        }

        List<Integer> filled = new ArrayList<>();
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (!player.getInventory().getItem(slot).isEmpty()) {
                filled.add(slot);
            }
        }
        if (filled.isEmpty()) {
            return false;
        }
        int slot = filled.get(player.getRandom().nextInt(filled.size()));
        return dropStack(player, player.getInventory().getItem(slot));
    }

    private static boolean dropFromHand(ServerPlayer player, InteractionHand hand) {
        return dropStack(player, player.getItemInHand(hand));
    }

    /** mutates the real stack */
    private static boolean dropStack(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        int amount = Config.BUTTERFINGERS_DROPS_WHOLE_STACK.get() ? stack.getCount() : 1;
        player.drop(stack.split(amount), false);
        return true;
    }

    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        onDamaged(self);
    }

    @Override
    public void onLeftClickBlock(ServerPlayer self, PlayerInteractEvent.LeftClickBlock event) {
        if (isToolSwing(self)) {
            onToolSwing(self);
        }
    }

    @Override
    public void onAttack(ServerPlayer self, Entity target, AttackEntityEvent event) {
        if (isToolSwing(self)) {
            onToolSwing(self);
        }
    }

    /** anything with durability, mod stuff included */
    private static boolean isToolSwing(ServerPlayer player) {
        return player.getMainHandItem().isDamageableItem();
    }
}
