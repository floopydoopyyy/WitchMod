package com.oliver.witchmod.effects.blessings.puppeteer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import com.oliver.witchmod.ClientConfig;

/**
 * the warden's world, heard. the underwater loop pitched down so it sounds like everything's under a load of water.
 * fades in and out with the warden
 */
final class WardenAmbience extends AbstractTickableSoundInstance {
    private static WardenAmbience playing;

    private WardenAmbience() {
        super(SoundEvents.AMBIENT_UNDERWATER_LOOP, SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
        this.looping = true;
        this.delay = 0;
        this.volume = 0.01F;
        this.pitch = 0.62F;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        boolean on = mc.player != null && mc.level != null && WardenSenses.active();
        float want = on ? (float) ClientConfig.wardenAmbienceVolume() : 0.0F;
        this.volume += (want - this.volume) * (on ? 0.03F : 0.08F);
        if (!on && this.volume < 0.01F) {
            stop();
        }
    }

    static void keep(Minecraft mc) {
        if (ClientConfig.wardenAmbienceVolume() <= 0.0) {
            return;
        }
        if (playing == null || playing.isStopped() || !mc.getSoundManager().isActive(playing)) {
            playing = new WardenAmbience();
            mc.getSoundManager().play(playing);
        }
    }
}
