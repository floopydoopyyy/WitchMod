package com.oliver.witchmod.effects.blessings;

import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * master builder. vanilla's little place/break delays are gone so you build as fast as you can click. the delays are
 * client side so the client zeroes them off a synced flag
 */
public final class BlessingBuilder extends Effect {
    private static final TagKey<Item> PLANKS = ItemTags.PLANKS;

    public BlessingBuilder() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.OAK_PLANKS);
    }

    @Override
    public Optional<TagKey<Item>> sacrificialTag() {
        return Optional.of(PLANKS);  // any plank works
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.BUILDER_ACTIVE, 1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (target.getData(WitchModAttachments.BUILDER_ACTIVE) != 1) {
            target.setData(WitchModAttachments.BUILDER_ACTIVE, 1);  // self heal after respawn
        }
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.BUILDER_ACTIVE, -1);
    }
}
