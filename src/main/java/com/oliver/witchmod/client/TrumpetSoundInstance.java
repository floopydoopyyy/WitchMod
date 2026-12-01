package com.oliver.witchmod.client;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.WitchModAttachments;

/** trumpet's looping fat trumpet music, following one cursed player */
@OnlyIn(Dist.CLIENT)
public final class TrumpetSoundInstance extends AbstractTickableSoundInstance {
    private final Player player;

    public TrumpetSoundInstance(Player player) {
        super(com.oliver.witchmod.data.WitchModSounds.TRUMPET_WALK_LOOP.get(), SoundSource.PLAYERS,
                RandomSource.create());
        this.player = player;
        this.looping = true;
        this.delay = 0;
        this.volume = Config.TRUMPET_VOLUME.get().floatValue();
        this.pitch = 1.0F;
        this.attenuation = Attenuation.LINEAR;
        this.x = player.getX();
        this.y = player.getY();
        this.z = player.getZ();
    }

    static boolean shouldPlay(Player player) {
        return player.isAlive()
                && !player.isRemoved()
                && player.getData(WitchModAttachments.TRUMPET_ACTIVE) == 1
                && !player.isCrouching()                                        // crouch = quiet, that's the counterplay
                // extra gate on actual movement so a stuck walk animation cant loop it forever
                && TrumpetSoundManager.isMoving(player)
                && player.walkAnimation.speed() > Config.TRUMPET_WALK_THRESHOLD.get().floatValue();
    }

    @Override
    public void tick() {
        if (!shouldPlay(player)) {
            stop();
            return;
        }
        this.x = player.getX();
        this.y = player.getY();
        this.z = player.getZ();
        this.pitch = player.isSprinting() ? Config.TRUMPET_SPRINT_PITCH.get().floatValue() : 1.0F;
    }
}
