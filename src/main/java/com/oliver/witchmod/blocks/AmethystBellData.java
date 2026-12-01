package com.oliver.witchmod.blocks;

import java.util.function.BiFunction;
import java.util.function.Supplier;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** per-dimension bell recharge clock. one saved tick, so ringing any bell locks them all and relogging wont dodge it */
public final class AmethystBellData extends SavedData {
    private static final String NAME = "witchmod_amethyst_bell";
    private static final String KEY = "until";

    private long until = 0L;

    public AmethystBellData() {}

    public static AmethystBellData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>((Supplier<AmethystBellData>) AmethystBellData::new,
                        (BiFunction<CompoundTag, HolderLookup.Provider, AmethystBellData>) AmethystBellData::load),
                NAME);
    }

    private static AmethystBellData load(CompoundTag tag, HolderLookup.Provider registries) {
        AmethystBellData data = new AmethystBellData();
        data.until = tag.getLong(KEY);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong(KEY, until);
        return tag;
    }

    public long until() {
        return until;
    }

    public boolean isInactive(ServerLevel level) {
        return level.getGameTime() < until;
    }

    public void set(ServerLevel level, long untilTick) {
        until = untilTick;
        setDirty();
    }
}
