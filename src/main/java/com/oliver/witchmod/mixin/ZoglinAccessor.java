package com.oliver.witchmod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** puppeteer: a zoglin puppet's tusk swing, run by hand */
@Mixin(net.minecraft.world.entity.monster.Zoglin.class)
public interface ZoglinAccessor {
    @Accessor("attackAnimationRemainingTicks")
    void witchmodSetAttackAnimationTicks(int ticks);
}
