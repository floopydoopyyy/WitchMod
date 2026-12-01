package com.oliver.witchmod.effects.curses;

import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;

/** the munchies. food barely fills you so you graze constantly, but you wolf it down way faster */
public final class CurseMunchies extends Effect {
    public CurseMunchies() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 20, () -> Items.PUMPKIN_PIE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }
}
