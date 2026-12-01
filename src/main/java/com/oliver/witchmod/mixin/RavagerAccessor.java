package com.oliver.witchmod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** puppeteer: a ravager puppet's bite and roar, run by hand */
@Mixin(net.minecraft.world.entity.monster.Ravager.class)
public interface RavagerAccessor {
    @Accessor("attackTick")
    void witchmodSetAttackTick(int ticks);

    @Accessor("attackTick")
    int witchmodGetAttackTick();

    @Accessor("roarTick")
    void witchmodSetRoarTick(int ticks);

    @Accessor("roarTick")
    int witchmodGetRoarTick();
}
