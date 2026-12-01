package com.oliver.witchmod.client;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;

import com.mojang.blaze3d.platform.Window;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import com.oliver.witchmod.Config;

/**
 * screensaver curse. every so often the game drops out of fullscreen, slowly shrinks, bounces round the monitor like a
 * dvd logo, then grows back. episodic, not constant, otherwise nobody would keep playing
 */
public final class ScreensaverState {
    private enum Phase { IDLE, SHRINKING, BOUNCING, GROWING }

    /** resizes only every other tick, each one rebuilds the framebuffer */
    private static final int RESIZE_EVERY = 2;

    private static Phase phase = Phase.IDLE;
    private static int phaseTicks;
    private static int phaseDuration;
    private static int idleTicks;
    private static int idleTarget = -1;

    private static boolean wasFullscreen;
    private static int originX;
    private static int originY;
    private static int originW;
    private static int originH;

    private static int targetX;
    private static int targetY;
    private static int targetW;
    private static int targetH;

    private static double bounceVx = 1.0;
    private static double bounceVy = 1.0;

    private ScreensaverState() {}

    public static void tick(Minecraft minecraft, RandomSource random) {
        Window window = minecraft.getWindow();
        GLFWVidMode mode = GLFW.glfwGetVideoMode(GLFW.glfwGetPrimaryMonitor());
        if (mode == null) {
            return;  // cant manipulate the window here, no-op
        }

        // forcing fullscreen mid-bounce just boots you back out
        if ((phase == Phase.SHRINKING || phase == Phase.BOUNCING) && window.isFullscreen()) {
            minecraft.options.fullscreen().set(false);  // vanilla's option callback does the toggle
        }

        switch (phase) {
            case IDLE -> tickIdle(minecraft, window, mode, random);
            case SHRINKING -> tickTransition(window, mode, true);
            case BOUNCING -> tickBouncing(window, mode);
            case GROWING -> tickTransition(window, mode, false);
        }
    }

    public static void reset(Minecraft minecraft) {
        if (phase != Phase.IDLE) {
            restoreOriginal(minecraft);
        }
        phase = Phase.IDLE;
        phaseTicks = 0;
        idleTicks = 0;
        idleTarget = -1;
    }

    private static void tickIdle(Minecraft minecraft, Window window, GLFWVidMode mode, RandomSource random) {
        if (idleTarget < 0) {
            scheduleNextEpisode(random);
        }
        if (++idleTicks < idleTarget) {
            return;
        }
        idleTicks = 0;
        idleTarget = -1;

        long handle = window.getWindow();
        wasFullscreen = window.isFullscreen();
        if (GLFW.glfwGetWindowAttrib(handle, GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_TRUE) {
            GLFW.glfwRestoreWindow(handle);  // a maximised window cant be moved or resized
        }
        if (wasFullscreen) {
            // set the option, vanilla's callback toggles it for us
            minecraft.options.fullscreen().set(false);
        }

        int[] wx = new int[1];
        int[] wy = new int[1];
        int[] ww = new int[1];
        int[] wh = new int[1];
        GLFW.glfwGetWindowPos(handle, wx, wy);
        GLFW.glfwGetWindowSize(handle, ww, wh);
        originX = wx[0];
        originY = wy[0];
        originW = ww[0];
        originH = wh[0];

        double scale = Config.SCREENSAVER_WINDOW_SCALE_PERCENT.get() / 100.0;
        targetW = (int) (mode.width() * scale);
        targetH = (int) (mode.height() * scale);
        targetX = (mode.width() - targetW) / 2;       // shrink toward the middle so it doesnt lurch
        targetY = (mode.height() - targetH) / 2;

        bounceVx = random.nextBoolean() ? 1.0 : -1.0;
        bounceVy = random.nextBoolean() ? 1.0 : -1.0;

        phase = Phase.SHRINKING;
        phaseTicks = 0;
        phaseDuration = Config.SCREENSAVER_TRANSITION_TICKS.get();
    }

    private static void tickTransition(Window window, GLFWVidMode mode, boolean shrinking) {
        phaseTicks++;
        float raw = Mth.clamp(phaseTicks / (float) phaseDuration, 0.0F, 1.0F);
        float t = shrinking ? raw : 1.0F - raw;
        float eased = t * t * (3.0F - 2.0F * t);

        if (phaseTicks % RESIZE_EVERY == 0 || raw >= 1.0F) {
            applyGeometry(window, mode,
                    lerpInt(eased, originX, targetX),
                    lerpInt(eased, originY, targetY),
                    lerpInt(eased, originW, targetW),
                    lerpInt(eased, originH, targetH));
        }

        if (raw < 1.0F) {
            return;
        }
        if (shrinking) {
            phase = Phase.BOUNCING;
            phaseTicks = 0;
            phaseDuration = rollEpisodeLength();
        } else {
            finishEpisode(window);
        }
    }

    private static void tickBouncing(Window window, GLFWVidMode mode) {
        long handle = window.getWindow();
        int[] wx = new int[1];
        int[] wy = new int[1];
        int[] ww = new int[1];
        int[] wh = new int[1];
        GLFW.glfwGetWindowPos(handle, wx, wy);
        GLFW.glfwGetWindowSize(handle, ww, wh);

        int speed = Config.SCREENSAVER_SPEED_PX.get();
        int maxX = Math.max(0, mode.width() - ww[0]);
        int maxY = Math.max(0, mode.height() - wh[0]);
        int newX = wx[0] + (int) (bounceVx * speed);
        int newY = wy[0] + (int) (bounceVy * speed);

        if (newX <= 0 || newX >= maxX) {
            bounceVx = -bounceVx;
            newX = Mth.clamp(newX, 0, maxX);
        }
        if (newY <= 0 || newY >= maxY) {
            bounceVy = -bounceVy;
            newY = Mth.clamp(newY, 0, maxY);
        }
        GLFW.glfwSetWindowPos(handle, newX, newY);

        if (++phaseTicks >= phaseDuration) {
            // grow back from wherever it drifted to
            targetX = newX;
            targetY = newY;
            targetW = ww[0];
            targetH = wh[0];
            phase = Phase.GROWING;
            phaseTicks = 0;
            phaseDuration = Config.SCREENSAVER_TRANSITION_TICKS.get();
        }
    }

    private static void finishEpisode(Window window) {
        applyGeometry(window, null, originX, originY, originW, originH);
        if (wasFullscreen) {
            Minecraft.getInstance().options.fullscreen().set(true);
        }
        phase = Phase.IDLE;
        phaseTicks = 0;
        idleTicks = 0;
        idleTarget = -1;
    }

    private static void restoreOriginal(Minecraft minecraft) {
        applyGeometry(minecraft.getWindow(), null, originX, originY, originW, originH);
        if (wasFullscreen) {
            minecraft.options.fullscreen().set(true);
        }
    }

    private static void applyGeometry(Window window, GLFWVidMode mode, int x, int y, int width, int height) {
        long handle = window.getWindow();
        if (mode != null) {
            x = Mth.clamp(x, 0, Math.max(0, mode.width() - width));
            y = Mth.clamp(y, 0, Math.max(0, mode.height() - height));
        }
        GLFW.glfwSetWindowSize(handle, Math.max(1, width), Math.max(1, height));
        GLFW.glfwSetWindowPos(handle, x, y);
    }

    private static int lerpInt(float t, int from, int to) {
        return Math.round(from + (to - from) * t);
    }

    private static int rollEpisodeLength() {
        int min = Config.SCREENSAVER_EPISODE_MIN.get();
        int max = Math.max(min, Config.SCREENSAVER_EPISODE_MAX.get());
        return min + (int) (Math.random() * (max - min + 1));
    }

    /** the gap comes from the duty cycle so the ratio stays right */
    private static void scheduleNextEpisode(RandomSource random) {
        int episode = rollEpisodeLength();
        int duty = Config.SCREENSAVER_DUTY_PERCENT.get();
        int gap = (int) (episode * (100.0 - duty) / duty);
        // jitter so episodes dont arrive on a metronome
        idleTarget = Math.max(20, (int) (gap * (0.75 + random.nextDouble() * 0.5)));
    }
}
