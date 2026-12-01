package com.oliver.witchmod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.WitchModSounds;
import com.oliver.witchmod.entities.SnailEntity;

/** the snail's looping dread music, following one snail. louder in steps as it gets closer */
@OnlyIn(Dist.CLIENT)
public final class SnailSoundInstance extends AbstractTickableSoundInstance {
    private final SnailEntity snail;

    private static final float PITCH = 1.1F;
    private static final double MID_DIST = 10.0;
    private static final double NEAR_DIST = 5.0;
    private static final float VOL_NEAR = 1.0F, VOL_MID = 0.85F, VOL_FAR = 0.7F;

    public SnailSoundInstance(SnailEntity snail) {
        super(WitchModSounds.SNAIL_MUSIC.get(), SoundSource.HOSTILE, RandomSource.create());
        this.snail = snail;
        this.looping = true;
        this.delay = 0;
        this.volume = Config.SNAIL_MUSIC_VOLUME.get().floatValue();
        this.pitch = PITCH;
        this.attenuation = Attenuation.NONE;  // we do the distance volume ourselves
        this.x = snail.getX();
        this.y = snail.getY();
        this.z = snail.getZ();
    }

    static boolean shouldPlay(SnailEntity snail) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || snail.isRemoved() || !snail.isAlive()) {
            return false;
        }
        double r = Config.SNAIL_MUSIC_DISTANCE.get();
        return snail.distanceToSqr(mc.player) <= r * r;
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !shouldPlay(snail)) {
            stop();
            return;
        }
        this.x = snail.getX();
        this.y = snail.getY();
        this.z = snail.getZ();

        double dist = Math.sqrt(snail.distanceToSqr(mc.player));
        float base = Config.SNAIL_MUSIC_VOLUME.get().floatValue();
        this.volume = base * volumeFactor(dist, Config.SNAIL_MUSIC_FULL_DISTANCE.get(),
                Math.max(Config.SNAIL_MUSIC_FULL_DISTANCE.get() + 0.01, Config.SNAIL_MUSIC_DISTANCE.get()));
        this.pitch = PITCH;
    }

    private static float volumeFactor(double dist, double full, double max) {
        if (dist <= NEAR_DIST) {
            return VOL_NEAR;
        }
        if (dist <= MID_DIST) {
            return lerp((dist - NEAR_DIST) / (MID_DIST - NEAR_DIST), VOL_NEAR, VOL_MID);
        }
        if (dist <= full) {
            return lerp((dist - MID_DIST) / (full - MID_DIST), VOL_MID, VOL_FAR);
        }
        return (float) Math.max(0.0, lerp((dist - full) / (max - full), VOL_FAR, 0.0F));
    }

    private static float lerp(double t, float a, float b) {
        return (float) (a + (b - a) * t);
    }
}
