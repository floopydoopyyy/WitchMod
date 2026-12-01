package com.oliver.witchmod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import com.oliver.witchmod.effects.blessings.puppeteer.Puppets;

/**
 * puppeteer: puppets never drop into swimming mode (it drags the camera down), swimmers get their own dive instead.
 * both sides
 */
@Mixin(Entity.class)
public abstract class EntitySwimMixin {
    @Inject(method = "updateSwimming", at = @At("HEAD"), cancellable = true)
    private void witchmod$noPuppetSwimming(CallbackInfo ci) {
        if ((Object) this instanceof Player player && Puppets.isPuppetSafe(player)) {
            if (player.isSwimming()) {
                player.setSwimming(false);
            }
            ci.cancel();
        }
    }
}
