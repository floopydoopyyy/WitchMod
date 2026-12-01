package com.oliver.witchmod.recipe;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.conditions.ICondition;

import com.oliver.witchmod.Config;

/**
 * a datapack condition on every witchmod recipe, it only loads if the output isnt in the disabledrecipes config. read
 * on world load and /reload
 */
public record RecipeEnabledCondition(ResourceLocation recipe) implements ICondition {
    public static final MapCodec<RecipeEnabledCondition> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            ResourceLocation.CODEC.fieldOf("recipe").forGetter(RecipeEnabledCondition::recipe)
    ).apply(i, RecipeEnabledCondition::new));

    @Override
    public boolean test(IContext context) {
        return !Config.isRecipeDisabled(recipe);
    }

    @Override
    public MapCodec<? extends ICondition> codec() {
        return CODEC;
    }
}
