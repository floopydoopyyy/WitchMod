package com.oliver.witchmod.effects.curses;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectState;

/**
 * you're rough with your gear, it wears down 4x as fast. no event to change a durability hit, so this watches what you
 * hold and wear and adds the extra wear on top
 */
public final class CurseHeavyHanded extends Effect {
    private record Tracked(Item item, int damage) {}

    private static final Map<UUID, Map<EquipmentSlot, Tracked>> LAST = EffectState.session("heavy_handed/last");

    private static final EquipmentSlot[] WATCHED = {
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    public CurseHeavyHanded() {
        super(EffectCategory.CURSE, EffectCostTier.MODERATE, 40, () -> Items.FLINT);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onRemove(ServerPlayer target) {
        LAST.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (!(target.level() instanceof ServerLevel level)) {
            return;
        }
        double extraFactor = Config.HEAVY_HANDED_DURABILITY_MULT.get() - 1.0;
        Map<EquipmentSlot, Tracked> slots = LAST.computeIfAbsent(target.getUUID(), k -> new HashMap<>());

        for (EquipmentSlot slot : WATCHED) {
            ItemStack stack = target.getItemBySlot(slot);
            if (stack.isEmpty() || !stack.isDamageableItem()) {
                slots.remove(slot);
                continue;
            }
            Tracked previous = slots.get(slot);
            int damage = stack.getDamageValue();

            // same item and it took wear, match it again times the extra
            if (previous != null && previous.item() == stack.getItem() && damage > previous.damage()) {
                int extra = (int) Math.round((damage - previous.damage()) * extraFactor);
                if (extra > 0) {
                    stack.hurtAndBreak(extra, level, target, item -> {});
                    markDiscoveredByVictim(target);
                }
            }
            // record after the top up so ours isnt mistaken for fresh damage
            slots.put(slot, new Tracked(stack.getItem(),
                    stack.isEmpty() ? 0 : stack.getDamageValue()));
        }
    }
}
