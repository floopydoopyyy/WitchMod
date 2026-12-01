package com.oliver.witchmod.effects.curses;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * your face isnt your own anymore. every client (yours too) draws you in one of the mod's ugly skins. the server picks
 * a number not a skin, since skins live in a client resource folder, and each client mods it by however many skins it
 * has
 */
public final class CurseUgly extends Effect {
    public CurseUgly() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 20, () -> Items.CARVED_PUMPKIN);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public String debugForce(ServerPlayer target, String arg) {
        target.setData(WitchModAttachments.UGLY_SKIN, target.getRandom().nextInt(1 << 20));
        return "rolled a new ugly face";
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        // non-negative, the client does the modulo
        target.setData(WitchModAttachments.UGLY_SKIN, target.getRandom().nextInt(1 << 20));
        markDiscoveredByVictim(target);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.UGLY_SKIN, -1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        // self heal, same face across a relog
        if (target.getData(WitchModAttachments.UGLY_SKIN) < 0) {
            target.setData(WitchModAttachments.UGLY_SKIN, target.getRandom().nextInt(1 << 20));
        }
    }
}
