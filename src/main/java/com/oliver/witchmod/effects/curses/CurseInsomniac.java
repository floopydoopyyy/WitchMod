package com.oliver.witchmod.effects.curses;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.InsomniacMessages;
import net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent;
import net.minecraft.world.entity.player.Player;

/**
 * you cant sleep. getting into bed just gives you a silly excuse instead, and since you never sleep vanilla's phantom
 * counter keeps climbing like you stayed up all night. phantoms say hi
 */
public final class CurseInsomniac extends Effect {
    public CurseInsomniac() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 17, () -> Items.PHANTOM_MEMBRANE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    public void onSleepDenied(ServerPlayer target) {
        String line = InsomniacMessages.pick(target.getRandom());
        if (line != null) {
            target.displayClientMessage(Component.literal(line), true);  // above the hotbar, not chat spam
        }
        markDiscoveredByVictim(target);
    }

    /** only overrides when vanilla would've let you sleep, so daytime messages stay vanilla's */
    @Override
    public void onSleep(ServerPlayer self, CanPlayerSleepEvent event) {
        if (event.getProblem() == null) {
            event.setProblem(Player.BedSleepingProblem.OTHER_PROBLEM);
            onSleepDenied(self);
        }
    }
}
