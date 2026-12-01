package com.oliver.witchmod.effects.blessings;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectState;

/**
 * use up a stack and it tops itself back up from your inventory. place torches all day without ever digging through
 * your bag
 */
public final class BlessingRestock extends Effect {
    /** what was in each watched slot last tick, hotbar then offhand at 9 */
    private static final Map<UUID, ItemStack[]> PREV = EffectState.session("restock/prev");
    private static final int OFFHAND = 9;

    public BlessingRestock() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 28, () -> Items.CHEST);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onRemove(ServerPlayer target) {
        PREV.remove(target.getUUID());
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        PREV.put(target.getUUID(), snapshot(target));
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        Inventory inv = target.getInventory();
        ItemStack[] prev = PREV.get(target.getUUID());
        if (prev == null) {
            PREV.put(target.getUUID(), snapshot(target));
            return;
        }
        boolean restocked = false;
        for (int i = 0; i <= OFFHAND; i++) {
            ItemStack now = slot(inv, i);
            ItemStack was = prev[i];
            // same item, lower count = a use, top it up
            if (!now.isEmpty() && !was.isEmpty() && now.getMaxStackSize() > 1
                    && ItemStack.isSameItemSameComponents(now, was)
                    && now.getCount() < was.getCount()) {
                int need = now.getMaxStackSize() - now.getCount();
                if (need > 0 && pullMatching(inv, now, need) > 0) {
                    restocked = true;
                }
            }
        }
        PREV.put(target.getUUID(), snapshot(target));
        if (restocked) {
            markDiscoveredByVictim(target);
        }
    }

    private static int pullMatching(Inventory inv, ItemStack dest, int need) {
        int moved = 0;
        for (int s = 9; s < 36 && need > 0; s++) {  // main storage only, not the hotbar
            ItemStack src = inv.getItem(s);
            if (src.isEmpty() || !ItemStack.isSameItemSameComponents(src, dest)) {
                continue;
            }
            int take = Math.min(need, src.getCount());
            src.shrink(take);
            dest.grow(take);
            if (src.isEmpty()) {
                inv.setItem(s, ItemStack.EMPTY);
            }
            need -= take;
            moved += take;
        }
        return moved;
    }

    private static ItemStack slot(Inventory inv, int i) {
        return i == OFFHAND ? inv.offhand.get(0) : inv.getItem(i);
    }

    private static ItemStack[] snapshot(ServerPlayer target) {
        Inventory inv = target.getInventory();
        ItemStack[] snap = new ItemStack[OFFHAND + 1];
        for (int i = 0; i <= OFFHAND; i++) {
            snap[i] = slot(inv, i).copy();
        }
        return snap;
    }
}
