package com.oliver.witchmod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** puppeteer: a goat puppet's head tilt for the ram, run by hand */
@Mixin(net.minecraft.world.entity.animal.goat.Goat.class)
public interface GoatAccessor {
    @Accessor("lowerHeadTick")
    int witchmodGetLowerHeadTick();

    @Accessor("lowerHeadTick")
    void witchmodSetLowerHeadTick(int ticks);
}
