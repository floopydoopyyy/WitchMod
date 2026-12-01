package com.oliver.witchmod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.player.LocalPlayer;

import com.oliver.witchmod.effects.blessings.puppeteer.client.PuppetSenses;

/**
 * puppeteer: vanilla nudges the local player out of blocks, skip that while a silverfish is hiding or an endermite's
 * burrowing
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerPushMixin {
    @Inject(method = "moveTowardsClosestSpace", at = @At("HEAD"), cancellable = true)
    private void witchmod$stayHidden(double x, double z, CallbackInfo ci) {
        if (PuppetSenses.inBlocksOnPurpose((LocalPlayer) (Object) this)) {
            ci.cancel();
        }
    }
}
