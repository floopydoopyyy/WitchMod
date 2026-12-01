package com.oliver.witchmod.loot;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

/**
 * one "jar of x" preset, a named jar with a fixed set of effects. rarity 1-10 only sets the pick weight, real drop
 * rates are in config
 */
public record NamedJar(ResourceLocation id, String translationKey, int defaultRarity,
                       List<ResourceLocation> effectIds, List<List<ResourceLocation>> variants) {
    public List<ResourceLocation> rollEffects(RandomSource rng) {
        return variants.isEmpty() ? effectIds : variants.get(rng.nextInt(variants.size()));
    }

    public Component displayName() {
        return Component.translatable(translationKey);
    }
}
