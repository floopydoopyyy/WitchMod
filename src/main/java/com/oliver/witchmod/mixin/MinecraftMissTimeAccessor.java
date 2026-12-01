package com.oliver.witchmod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.Minecraft;

/** puppeteer: lets pounce puppets clear vanilla's 10 tick miss cooldown, or swinging at air never pounces */
@Mixin(Minecraft.class)
public interface MinecraftMissTimeAccessor {
    @Accessor("missTime")
    void witchmodSetMissTime(int ticks);
}
