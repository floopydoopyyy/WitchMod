package com.oliver.witchmod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.player.Player;

import com.oliver.witchmod.effects.blessings.puppeteer.mob.EndermiteBehaviour;

/**
 * puppeteer: player.tick resets nophysics every tick, a burrowing endermite keeps it so the server doesnt reject it for
 * being in blocks
 */
@Mixin(Player.class)
public abstract class PlayerBurrowMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void witchmod$stayNoclip(CallbackInfo ci) {
        Player self = (Player) (Object) this;
        if (EndermiteBehaviour.phasing(self)) {
            self.noPhysics = true;
        }
    }
}
