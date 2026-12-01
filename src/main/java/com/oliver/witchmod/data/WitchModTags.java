package com.oliver.witchmod.data;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

import com.oliver.witchmod.WitchMod;

/** our tags, json under data/witchmod/tags */
public final class WitchModTags {
    /** what the tax man takes. ores and their ingots/gems/blocks minus redstone and coal */
    public static final TagKey<Item> VALUABLES = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "valuables"));

    private WitchModTags() {}
}
