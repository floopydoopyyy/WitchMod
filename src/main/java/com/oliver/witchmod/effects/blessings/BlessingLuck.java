package com.oliver.witchmod.effects.blessings;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * your luck attribute goes way up so loot rolls lean your way. barely noticeable moment to moment, worth it over a
 * session
 */
public final class BlessingLuck extends Effect {
    public static final ResourceLocation LUCK_MODIFIER_ID = EffectUtil.modifierId("blessing_luck");

    public BlessingLuck() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 28, () -> Items.RABBIT_FOOT);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        applyLuck(target);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        // self heal, reloads drop the transient modifier
        AttributeInstance luck = target.getAttribute(Attributes.LUCK);
        if (luck != null && !luck.hasModifier(LUCK_MODIFIER_ID)) {
            applyLuck(target);
        }
    }

    @Override
    public void onRemove(ServerPlayer target) {
        EffectUtil.removeModifier(target, Attributes.LUCK, LUCK_MODIFIER_ID);
    }

    private static void applyLuck(ServerPlayer target) {
        AttributeInstance luck = target.getAttribute(Attributes.LUCK);
        if (luck != null && !luck.hasModifier(LUCK_MODIFIER_ID)) {
            luck.addOrUpdateTransientModifier(new AttributeModifier(LUCK_MODIFIER_ID,
                    Config.LUCK_ATTRIBUTE_BONUS.get(), AttributeModifier.Operation.ADD_VALUE));
        }
    }

    @Override
    public void onFished(ServerPlayer self, ItemFishedEvent event) {
        markDiscoveredByVictim(self);
    }

    /** the loot table's still pending before it opens */
    @Override
    public void onRightClickBlock(ServerPlayer self, PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().getBlockEntity(event.getPos())
                instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity chest
                && chest.getLootTable() != null) {
            markDiscoveredByVictim(self);
        }
    }
}
