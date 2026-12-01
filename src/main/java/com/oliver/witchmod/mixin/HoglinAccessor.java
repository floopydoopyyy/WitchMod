package com.oliver.witchmod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** puppeteer: a hoglin puppet's tusk swing, run by hand */
@Mixin(net.minecraft.world.entity.monster.hoglin.Hoglin.class)
public interface HoglinAccessor {
    @Accessor("attackAnimationRemainingTicks")
    void witchmodSetAttackAnimationTicks(int ticks);
}
