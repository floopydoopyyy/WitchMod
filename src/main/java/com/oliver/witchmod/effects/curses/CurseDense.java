package com.oliver.witchmod.effects.curses;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;

/**
 * dense, the merger of heavy and heavyweight. you're crushingly heavy in every sense: fall faster and crater on a hard
 * landing, and floors with air under them give way if you hang about on them
 */
public final class CurseDense extends Effect {
    private final CurseHeavy heavy = new CurseHeavy();
    private final CurseHeavyweight heavyweight = new CurseHeavyweight();

    public CurseDense() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 30, () -> Items.IRON_BLOCK);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;  // both halves discover on their first trigger
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        heavy.onApply(target, caster, durationTicks);
        heavyweight.onApply(target, caster, durationTicks);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        heavy.onTick(target, ticksRemaining);
        heavyweight.onTick(target, ticksRemaining);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        heavy.onRemove(target);
        heavyweight.onRemove(target);
    }

    /** just the damage, the crater's fired from the tick */
    @Override
    public void onFall(ServerPlayer self, LivingFallEvent event) {
        event.setDamageMultiplier(event.getDamageMultiplier() * CurseHeavy.fallDamageMultiplier());
    }
}
