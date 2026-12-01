package com.oliver.witchmod.data;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import com.oliver.witchmod.Config;

/**
 * the tax man's shared server-wide pot of confiscated stuff. saved on the overworld, payday hands it back out, maybe
 * days later, maybe to someone else. never voids items, it just stops taking when full
 */
public final class TaxBank extends SavedData {
    private static final String NAME = "witchmod_tax_bank";
    private static final String KEY_ITEMS = "Items";

    private final List<ItemStack> held = new ArrayList<>();

    public TaxBank() {}

    public static TaxBank get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>((Supplier<TaxBank>) TaxBank::new,
                        (BiFunction<CompoundTag, HolderLookup.Provider, TaxBank>) TaxBank::load),
                NAME);
    }

    private static TaxBank load(CompoundTag tag, HolderLookup.Provider registries) {
        TaxBank bank = new TaxBank();
        ListTag list = tag.getList(KEY_ITEMS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            ItemStack.parse(registries, list.getCompound(i)).ifPresent(bank.held::add);
        }
        return bank;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (ItemStack stack : held) {
            if (!stack.isEmpty()) {
                list.add(stack.save(registries));
            }
        }
        tag.put(KEY_ITEMS, list);
        return tag;
    }

    /** false = full, and nothing was taken */
    public boolean deposit(ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        if (isFull()) {
            return false;  // caller must not take it, items are never voided
        }
        held.add(stack.copy());
        setDirty();
        return true;
    }

    /** this cap is for memory not balance, and it must never delete anything */
    public boolean isFull() {
        return held.size() >= Config.TAXES_BANK_CAPACITY.get();
    }

    public float fullness() {
        return held.size() / (float) Config.TAXES_BANK_CAPACITY.get();
    }

    public boolean shouldWarn() {
        return fullness() * 100.0F >= Config.TAXES_BANK_WARN_AT.get();
    }

    public List<ItemStack> contents() {
        return List.copyOf(held);
    }

    public List<ItemStack> withdrawAll() {
        List<ItemStack> payout = List.copyOf(held);
        held.clear();
        setDirty();
        return payout;
    }

    public int totalItems() {
        return held.stream().mapToInt(ItemStack::getCount).sum();
    }

    public boolean isEmpty() {
        return held.isEmpty();
    }
}
