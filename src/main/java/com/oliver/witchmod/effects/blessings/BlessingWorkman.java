package com.oliver.witchmod.effects.blessings;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.effects.Blessings;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectState;

/**
 * nothing you use wears out, tools and armour. it watches the six slots that wear and heals any damage straight back,
 * rather than stamping items unbreakable (which would stick)
 */
public final class BlessingWorkman extends Effect {
    private record Tracked(Item item, int damage) {}

    private static final Map<UUID, Map<EquipmentSlot, Tracked>> LAST = EffectState.session("workman/last");

    private static final EquipmentSlot[] WATCHED = {
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    public BlessingWorkman() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 28, () -> Items.OBSIDIAN);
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
        Map<EquipmentSlot, Tracked> slots = LAST.computeIfAbsent(target.getUUID(), k -> new HashMap<>());

        for (EquipmentSlot slot : WATCHED) {
            ItemStack stack = target.getItemBySlot(slot);
            if (stack.isEmpty() || !stack.isDamageableItem()) {
                slots.remove(slot);
                continue;
            }
            Tracked previous = slots.get(slot);
            int damage = stack.getDamageValue();

            // same item, took wear, heal it back
            if (previous != null && previous.item() == stack.getItem() && damage > previous.damage()) {
                stack.setDamageValue(previous.damage());
                damage = previous.damage();
                Blessings.WORKMAN.get().markDiscoveredByVictim(target);
            }
            slots.put(slot, new Tracked(stack.getItem(), damage));
        }
    }
}
