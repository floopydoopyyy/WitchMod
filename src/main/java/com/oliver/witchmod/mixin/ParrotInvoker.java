package com.oliver.witchmod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;

/** puppeteer: the parrot's impression of a mob */
@Mixin(net.minecraft.world.entity.animal.Parrot.class)
public interface ParrotInvoker {
    @Invoker("getImitatedSound")
    static SoundEvent witchmodImitatedSound(EntityType<?> type) {
        throw new AssertionError();
    }
}
