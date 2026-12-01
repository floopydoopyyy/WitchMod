package com.oliver.witchmod.items;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import com.oliver.witchmod.data.PlayerEssenceData;
import com.oliver.witchmod.data.WitchModDataComponents;

/**
 * player essence, a bottled trace of someone used to target rituals. bound to a uuid which also picks its colour. bound
 * ones shimmer
 */
public final class PlayerEssenceItem extends BoundPlayerItem {
    public PlayerEssenceItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        PlayerEssenceData bound = stack.get(WitchModDataComponents.BOUND_PLAYER);
        if (bound == null) {
            tooltip.add(Component.translatable("item.witchmod.player_essence.no_target")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return;
        }
        tooltip.add(Component.translatable("item.witchmod.player_essence.target",
                Component.literal(bound.playerName()).withStyle(ChatFormatting.WHITE)).withStyle(ChatFormatting.GRAY));

        // online status is a client only lookup, skip it server side
        if (FMLEnvironment.dist == Dist.CLIENT) {
            Boolean online = EssenceTooltipClient.isOnline(bound.playerId());
            if (online != null) {
                tooltip.add(online
                        ? Component.translatable("item.witchmod.player_essence.online").withStyle(ChatFormatting.GREEN)
                        : Component.translatable("item.witchmod.player_essence.offline").withStyle(ChatFormatting.RED));
            }
        }
    }

    /** an unbound one (creative menu only) binds itself to a random online player */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide() || stack.has(WitchModDataComponents.BOUND_PLAYER) || !(entity instanceof ServerPlayer holder)) {
            return;
        }
        List<ServerPlayer> online = holder.server.getPlayerList().getPlayers();
        Player chosen = online.isEmpty() ? holder : online.get(holder.getRandom().nextInt(online.size()));
        stack.set(WitchModDataComponents.BOUND_PLAYER, new PlayerEssenceData(chosen.getUUID(), chosen.getName().getString()));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return stack.has(WitchModDataComponents.BOUND_PLAYER);
    }
}
