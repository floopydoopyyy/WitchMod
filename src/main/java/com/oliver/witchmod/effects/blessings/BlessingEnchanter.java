package com.oliver.witchmod.effects.blessings;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.effects.Blessings;
import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.EffectManager;
import net.neoforged.neoforge.event.enchanting.EnchantmentLevelSetEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEnchantItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import com.oliver.witchmod.WitchMod;

/** the enchanting table likes you. barely any xp cost, better offers, and the bad enchants never show up */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class BlessingEnchanter extends Effect {
    public BlessingEnchanter() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 28, () -> Items.LAPIS_LAZULI);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    /** the spec's bad ones, or any curse */
    public static boolean isBad(Holder<Enchantment> e) {
        return e.is(Enchantments.SMITE)
                || e.is(Enchantments.BANE_OF_ARTHROPODS)
                || e.is(Enchantments.BLAST_PROTECTION)
                || e.is(Enchantments.PROJECTILE_PROTECTION)
                || e.is(Enchantments.FIRE_PROTECTION)
                || e.is(Enchantments.PIERCING)
                || e.is(EnchantmentTags.CURSE);
    }

    public static void stripBadEnchants(ItemStack stack) {
        stripFrom(stack, DataComponents.ENCHANTMENTS);
        stripFrom(stack, DataComponents.STORED_ENCHANTMENTS);
    }

    private static void stripFrom(ItemStack stack, DataComponentType<ItemEnchantments> type) {
        ItemEnchantments current = stack.get(type);
        if (current == null || current.isEmpty()) {
            return;
        }
        List<Holder<Enchantment>> bad = new ArrayList<>();
        for (Holder<Enchantment> e : current.keySet()) {
            if (isBad(e)) {
                bad.add(e);
            }
        }
        if (bad.isEmpty()) {
            return;
        }
        ItemEnchantments.Mutable mutable = new ItemEnchantments.Mutable(current);
        for (Holder<Enchantment> e : bad) {
            mutable.set(e, 0);  // level 0 removes it
        }
        stack.set(type, mutable.toImmutable());
    }

    @Override
    public void onLevelChange(ServerPlayer self, PlayerXpEvent.LevelChange event) {
        if (event.getLevels() < 0 && self.containerMenu instanceof net.minecraft.world.inventory.EnchantmentMenu) {
            double keep = 1.0 - Config.ENCHANTER_XP_REDUCTION.get();
            event.setLevels((int) Math.ceil(event.getLevels() * keep));  // getlevels() < 0, ceil means less lost
            markDiscoveredByVictim(self);
        }
    }

    @Override
    public void onEnchant(ServerPlayer self, PlayerEnchantItemEvent event) {
        stripBadEnchants(event.getEnchantedItem());
        markDiscoveredByVictim(self);
    }

    /** the table's offer isn't player aware, so find an enchanter standing at it */
    @SubscribeEvent
    static void onEnchantLevels(EnchantmentLevelSetEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        for (ServerPlayer p : level.players()) {
            if (p.blockPosition().closerThan(event.getPos(), 8.0) && EffectManager.isActive(p, Blessings.ENCHANTER)) {
                event.setEnchantLevel(event.getEnchantLevel() + Config.ENCHANTER_LEVEL_BONUS.get());
                return;
            }
        }
    }
}
