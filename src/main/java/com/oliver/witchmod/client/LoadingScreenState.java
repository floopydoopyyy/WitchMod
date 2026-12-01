package com.oliver.witchmod.client;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.data.WitchModSounds;

/**
 * the loading screen curse, all client side. how long it loads, when it stutters, when it cruelly starts over, and the
 * input lock that lasts exactly as long. the server only sends a session id, the rest is decided here so it lines up
 * with the animation
 */
public final class LoadingScreenState {
    private static final ResourceLocation TIPS_FILE = ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "text/loading_tips.json");
    private static final List<String> FALLBACK_TIPS = List.of("TIP: Loading...");
    private static final int SLIDE_BACK_TICKS = 6;
    private static final int DOT_CYCLE_TICKS = 8;

    private static long currentSession;
    private static boolean active;

    private static Random rng = new Random();
    private static List<String> tips = FALLBACK_TIPS;

    private static int phaseTicks;
    private static int phaseTarget;
    private static int totalTicks;
    private static int stutterLeft;
    private static int slideBackLeft;
    private static boolean restartPending;
    private static float progress;
    private static float progressAtSlideStart;

    private static int tipIndex;
    private static float tipScroll = Float.NaN;

    @Nullable
    private static SoundInstance music;

    private LoadingScreenState() {}

    public static boolean isActive() {
        return active;
    }

    public static float progress() {
        return progress;
    }

    public static String currentTip() {
        return tips.isEmpty() ? "" : tips.get(Math.floorMod(tipIndex, tips.size()));
    }

    public static float tipScroll() {
        return tipScroll;
    }

    public static void setTipScroll(float value) {
        tipScroll = value;
    }

    public static void nextTip() {
        tipIndex++;
    }

    /** off wall clock ticks so it keeps spinning through stutters */
    public static int animationFrame() {
        return (totalTicks / Config.LOADING_SCREEN_FRAME_TICKS.get()) % Config.LOADING_SCREEN_FRAME_COUNT.get();
    }

    public static int loadingDots() {
        return 1 + (totalTicks / DOT_CYCLE_TICKS) % 3;
    }

    public static void tick(LocalPlayer player) {
        long session = player.getData(WitchModAttachments.LOADING_SCREEN_SESSION);

        if (session != currentSession) {
            currentSession = session;
            if (session == 0L) {
                finish();  // cured mid-screen
            } else {
                begin(session);
            }
        }
        if (!active) {
            return;
        }

        totalTicks++;
        if (totalTicks >= Config.LOADING_SCREEN_MAX_TOTAL_TICKS.get()) {
            finish();  // safety valve, never lock input longer than this
            return;
        }

        if (slideBackLeft > 0) {
            slideBackLeft--;
            progress = progressAtSlideStart * (slideBackLeft / (float) SLIDE_BACK_TICKS);
            if (slideBackLeft == 0) {
                phaseTicks = 0;
                phaseTarget = randomBetween(Config.LOADING_SCREEN_RESTART_MIN_TICKS.get(),
                        Config.LOADING_SCREEN_RESTART_MAX_TICKS.get());
                progress = 0.0F;
            }
            return;
        }

        if (stutterLeft > 0) {
            stutterLeft--;  // frozen, like it's hung
            return;
        }
        if (totalTicks % 20 == 0 && rng.nextInt(100) < Config.LOADING_SCREEN_STUTTER_CHANCE_PERCENT.get()) {
            stutterLeft = randomBetween(Config.LOADING_SCREEN_STUTTER_MIN_TICKS.get(),
                    Config.LOADING_SCREEN_STUTTER_MAX_TICKS.get());
            return;
        }

        phaseTicks++;
        progress = Math.min(1.0F, phaseTicks / (float) phaseTarget);

        if (phaseTicks >= phaseTarget) {
            if (restartPending) {
                restartPending = false;
                progressAtSlideStart = progress;
                slideBackLeft = SLIDE_BACK_TICKS;
            } else {
                finish();
            }
        }
    }

    private static void begin(long session) {
        stopMusic();  // a door opened mid-screen, never stack two tracks
        rng = new Random(session);
        tips = loadTips();

        active = true;
        phaseTicks = 0;
        totalTicks = 0;
        stutterLeft = 0;
        slideBackLeft = 0;
        progress = 0.0F;
        tipIndex = rng.nextInt(Math.max(1, tips.size()));
        tipScroll = Float.NaN;

        phaseTarget = randomBetween(Config.LOADING_SCREEN_MIN_TICKS.get(), Config.LOADING_SCREEN_MAX_TICKS.get());
        restartPending = rng.nextInt(100) < Config.LOADING_SCREEN_RESTART_CHANCE_PERCENT.get();

        startMusic();
    }

    private static void startMusic() {
        int w1 = Config.LOADING_SCREEN_MUSIC_1_WEIGHT.get();
        int w2 = Config.LOADING_SCREEN_MUSIC_2_WEIGHT.get();
        int w3 = Config.LOADING_SCREEN_MUSIC_3_WEIGHT.get();
        int wGoofy = Config.LOADING_SCREEN_MUSIC_GOOFY_WEIGHT.get();
        int total = w1 + w2 + w3 + wGoofy;
        if (total <= 0) {
            return;  // all four disabled
        }

        int roll = rng.nextInt(total);
        SoundEvent track;
        float volume = (float) (double) Config.LOADING_SCREEN_MUSIC_VOLUME.get();
        if ((roll -= w1) < 0) {
            track = WitchModSounds.LOADING_MUSIC_1.get();
        } else if ((roll -= w2) < 0) {
            track = WitchModSounds.LOADING_MUSIC_2.get();
        } else if (roll - w3 < 0) {
            track = WitchModSounds.LOADING_MUSIC_3.get();
        } else {
            track = WitchModSounds.LOADING_MUSIC_GOOFY.get();
            volume = (float) (double) Config.LOADING_SCREEN_GOOFY_VOLUME.get();
        }

        music = SimpleSoundInstance.forUI(track, 1.0F, volume);
        Minecraft.getInstance().getSoundManager().play(music);
    }

    private static void stopMusic() {
        if (music != null) {
            Minecraft.getInstance().getSoundManager().stop(music);
            music = null;
        }
    }

    private static void finish() {
        active = false;
        stopMusic();
    }

    private static int randomBetween(int min, int max) {
        int low = Math.min(min, max);
        int high = Math.max(min, max);
        return low + rng.nextInt(high - low + 1);
    }

    private static List<String> loadTips() {
        try (BufferedReader reader = Minecraft.getInstance().getResourceManager().openAsReader(TIPS_FILE)) {
            JsonArray array = JsonParser.parseReader(reader).getAsJsonArray();
            List<String> loaded = new ArrayList<>(array.size());
            for (JsonElement element : array) {
                loaded.add(element.getAsString());
            }
            return loaded.isEmpty() ? FALLBACK_TIPS : List.copyOf(loaded);
        } catch (Exception e) {
            WitchMod.LOGGER.warn("[Loading Screen] Could not read {}; using the fallback tip.", TIPS_FILE, e);
            return FALLBACK_TIPS;
        }
    }
}
