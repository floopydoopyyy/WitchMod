package com.oliver.witchmod.effects.blessings;

import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import com.oliver.witchmod.Config;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.Tags;

/**
 * ores just give you more. a few extra drops on top of whatever you'd get, applied after enchantment fortune so they
 * stack without going silly
 */
public final class BlessingFortune extends Effect {
    public BlessingFortune() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 35, () -> Items.DIAMOND);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    /** fires after enchantment fortune */
    @Override
    public void onBlockDrops(ServerPlayer self, BlockDropsEvent event) {
        if (!event.getState().is(Tags.Blocks.ORES)) {
            return;
        }
        List<ItemEntity> drops = event.getDrops();
        if (drops.isEmpty()) {
            return;
        }
        int extra = rollExtraDrops(self.getRandom());
        if (extra <= 0) {
            return;
        }
        Item blockItem = event.getState().getBlock().asItem();
        for (ItemEntity entity : drops) {
            ItemStack stack = entity.getItem();
            if (stack.isEmpty() || stack.is(blockItem)) {
                continue;  // skip silk touched ore blocks, only the resource gets boosted
            }
            stack.grow(extra);
            markDiscoveredByVictim(self);
            return;
        }
    }

    /** triangular roll peaked at the mode */
    private static int rollExtraDrops(RandomSource random) {
        int min = Config.FORTUNE_EXTRA_MIN.get();
        int max = Config.FORTUNE_EXTRA_MAX.get();
        if (max <= min) {
            return Math.max(0, min);
        }
        int mode = Mth.clamp(Config.FORTUNE_EXTRA_MODE.get(), min, max);
        double range = max - min;
        double c = (mode - min) / range;
        double u = random.nextDouble();
        double x = u < c
                ? min + Math.sqrt(u * range * (mode - min))
                : max - Math.sqrt((1.0 - u) * range * (max - mode));
        return (int) Math.round(x);
    }
}
