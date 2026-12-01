package com.oliver.witchmod.effects.curses;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.tags.BlockTags;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * please wait... loading region... every door, trapdoor or fence gate you open drops a full fake loading screen over
 * your view. no chance roll, no cooldown, it's completely avoidable since you choose to open doors. you just wont
 */
public final class CurseLoadingScreen extends Effect {
    public CurseLoadingScreen() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 15, () -> Items.GLISTERING_MELON_SLICE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    public static void trigger(ServerPlayer player) {
        long session = player.getRandom().nextLong();
        if (session == 0L) {
            session = 1L;  // 0 means nothing to show, never hand it out as a session id
        }
        player.setData(WitchModAttachments.LOADING_SCREEN_SESSION, session);
    }

    @Override
    public String debugForce(ServerPlayer target, String arg) {
        trigger(target);
        return "loading screen shown";
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.LOADING_SCREEN_SESSION, 0L);  // dismiss any screen in progress
    }

    @Override
    public void onRightClickBlock(ServerPlayer self, PlayerInteractEvent.RightClickBlock event) {
        BlockState state = event.getLevel().getBlockState(event.getPos());
        if (state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.FENCE_GATES)) {
            trigger(self);
            markDiscoveredByVictim(self);
        }
    }
}
