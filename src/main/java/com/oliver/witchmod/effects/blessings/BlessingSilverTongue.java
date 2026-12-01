package com.oliver.witchmod.effects.blessings;

import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.Config;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.minecraft.server.level.ServerPlayer;
import com.oliver.witchmod.synergy.Synergies;
import net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent;

/**
 * every villager thinks you're their best customer, trades are way cheaper. done by setting each offer's special price
 * when the screen opens so the ui shows it
 */
public final class BlessingSilverTongue extends Effect {
    public BlessingSilverTongue() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 35, () -> Items.EMERALD_BLOCK);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onContainerOpen(ServerPlayer self, PlayerContainerEvent.Open event) {
        if (!(event.getContainer() instanceof net.minecraft.world.inventory.MerchantMenu menu)) {
            return;
        }
        double discount = Config.SILVERTONGUE_DISCOUNT.get();
        net.minecraft.world.item.trading.MerchantOffers offers = menu.getOffers();
        for (MerchantOffer offer : offers) {
            int baseCount = offer.getBaseCostA().getCount();
            offer.setSpecialPriceDiff(-(int) Math.floor(baseCount * discount));  // roughly (1 - discount) of base, min 1
        }
        self.sendMerchantOffers(menu.containerId, offers, menu.getTraderLevel(), menu.getTraderXp(),
                readShowProgress(menu), menu.canRestock());
        markDiscoveredByVictim(self);
    }

    private static boolean readShowProgress(net.minecraft.world.inventory.MerchantMenu menu) {
        try {
            java.lang.reflect.Field f = net.minecraft.world.inventory.MerchantMenu.class.getDeclaredField("showProgressBar");
            f.setAccessible(true);
            return f.getBoolean(menu);
        } catch (ReflectiveOperationException e) {
            return true;  // villagers show the level bar, worst case a cosmetic bar on a wandering trader
        }
    }

    /** silver villager synergy with disguise: a villager shaped trader sometimes just waives the cost */
    @Override
    public void onTrade(ServerPlayer self, TradeWithVillagerEvent event) {
        if (!Synergies.SILVER_VILLAGER.activeFor(self)
                || self.getRandom().nextInt(100) >= Config.SILVER_VILLAGER_REFUND_CHANCE.get()) {
            return;
        }
        MerchantOffer offer = event.getMerchantOffer();
        refundCost(self, offer.getCostA());
        refundCost(self, offer.getCostB());
        self.displayClientMessage(net.minecraft.network.chat.Component.translatable("witchmod.silver_tongue.refund"), true);
        self.serverLevel().sendParticles(ParticleTypes.HAPPY_VILLAGER, self.getX(),
                self.getY() + 1.0, self.getZ(), 8, 0.3, 0.4, 0.3, 0.0);
    }

    private static void refundCost(ServerPlayer player, ItemStack cost) {
        if (cost.isEmpty()) {
            return;
        }
        ItemStack give = cost.copy();
        if (!player.getInventory().add(give)) {
            player.drop(give, false);
        }
    }
}
