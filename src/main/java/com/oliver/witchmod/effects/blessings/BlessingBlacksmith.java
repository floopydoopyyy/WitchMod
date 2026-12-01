package com.oliver.witchmod.effects.blessings;

import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;

/** anvils are cheap and never too expensive. it's all in the anvil hook */
public final class BlessingBlacksmith extends Effect {
    public static final float ANVIL_COST_MULT = 0.4F;

    public BlessingBlacksmith() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.COPPER_BLOCK);
    }

    @Override
    public void onAnvil(ServerPlayer self, AnvilUpdateEvent event) {
        // lift the too expensive cap on the live menu
        if (self.containerMenu instanceof net.minecraft.world.inventory.AnvilMenu anvil) {
            anvil.setMaximumCost(Integer.MAX_VALUE);
        }
        // wipe the prior work penalty, that's what makes anvils get stupid
        clearPriorWork(event.getLeft());
        clearPriorWork(event.getRight());
        event.setCost(Math.max(1L, Math.round(event.getCost() * ANVIL_COST_MULT)));
    }

    private static void clearPriorWork(ItemStack stack) {
        if (!stack.isEmpty() && stack.getOrDefault(DataComponents.REPAIR_COST, 0) > 0) {
            stack.set(DataComponents.REPAIR_COST, 0);
        }
    }
}
