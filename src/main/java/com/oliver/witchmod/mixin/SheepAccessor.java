package com.oliver.witchmod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.entity.animal.Sheep;

/** puppeteer: the sheep puppet's grazing animation, counted down by hand */
@Mixin(Sheep.class)
public interface SheepAccessor {
    @Accessor("eatAnimationTick")
    int witchmodGetEatAnimationTick();

    @Accessor("eatAnimationTick")
    void witchmodSetEatAnimationTick(int ticks);
}
