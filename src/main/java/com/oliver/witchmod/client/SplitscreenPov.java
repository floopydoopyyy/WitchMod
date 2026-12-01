package com.oliver.witchmod.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;

import org.joml.Matrix4f;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import com.oliver.witchmod.ClientConfig;

/**
 * the experimental live partner pov for splitscreen. a real second world render from their camera into an offscreen
 * buffer, blitted into the panel. off by default and every step bails safely, because this is very much the kind of
 * thing that breaks
 */
public final class SplitscreenPov {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    /** it's a real second world render (~2x gpu), so it refreshes like a video feed not every frame */
    private static final long REFRESH_INTERVAL_MS = 50L;
    private static RenderTarget target;
    private static java.lang.reflect.Field mainTargetField;
    private static boolean failed;
    private static boolean hasContent;
    private static long lastRenderMs;
    private static boolean loggedOk;

    private SplitscreenPov() {}

    /** refused on fabulous, its translucency targets get trashed by a second pass */
    private static boolean graphicsAllowLivePov() {
        return Minecraft.getInstance().options.graphicsMode().get() != GraphicsStatus.FABULOUS;
    }

    static void renderPartnerView(int partnerId, DeltaTracker delta) {
        if (!ClientConfig.SPLITSCREEN_LIVE_POV.get() || failed || !graphicsAllowLivePov()) {
            return;
        }
        // throttled, the cached target gets reblitted between refreshes
        long now = System.currentTimeMillis();
        if (hasContent && now - lastRenderMs < REFRESH_INTERVAL_MS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(partnerId) instanceof LivingEntity partner)) {
            return;
        }
        lastRenderMs = now;
        RenderTarget realMain = mc.getMainRenderTarget();
        boolean swapped = false;
        try {
            if (mainTargetField == null) {
                mainTargetField = Minecraft.class.getDeclaredField("mainRenderTarget");
                mainTargetField.setAccessible(true);
            }
            // sized to the half screen it fills so the blit's 1:1
            int wantW = Math.max(1, mc.getWindow().getWidth() / 2);
            int wantH = Math.max(1, mc.getWindow().getHeight());
            if (target == null || target.width != wantW || target.height != wantH) {
                if (target != null) {
                    target.destroyBuffers();
                }
                target = new TextureTarget(wantW, wantH, true, Minecraft.ON_OSX);
            }
            target.setClearColor(0.0F, 0.0F, 0.0F, 1.0F);
            target.clear(Minecraft.ON_OSX);

            // renderlevel draws to getmainrendertarget() internally, so swap the field to our target for the pass and
            // swap it back
            mainTargetField.set(mc, target);
            swapped = true;
            target.bindWrite(true);

            Camera cam = new Camera();
            cam.setup(mc.level, (Entity) partner, false, false, delta.getGameTimeDeltaPartialTick(false));
            // projection at the half aspect, the full window one would squash it
            double fov = mc.options.fov().get();
            float far = Math.max(mc.options.getEffectiveRenderDistance() * 16.0F, 64.0F) * 4.0F;
            Matrix4f proj = new Matrix4f().perspective((float) (fov * Math.PI / 180.0), (float) wantW / (float) wantH, 0.05F, far);
            Matrix4f frustum = new Matrix4f()
                    .rotate(Axis.XP.rotationDegrees(cam.getXRot()))
                    .rotate(Axis.YP.rotationDegrees(cam.getYRot() + 180.0F));

            mc.levelRenderer.renderLevel(delta, false, cam, mc.gameRenderer, mc.gameRenderer.lightTexture(), frustum, proj);
            hasContent = true;
            if (!loggedOk) {
                loggedOk = true;
                LOG.info("[Splitscreen] live POV second render pass succeeded (partner id {})", partnerId);
            }
        } catch (Throwable t) {
            failed = true;
            LOG.error("[Splitscreen] live POV RENDER PASS failed — falling back to the static panel", t);
        } finally {
            if (swapped) {
                try {
                    mainTargetField.set(mc, realMain);
                } catch (Exception ignored) {
                    // extremely unlikely, game keeps its real target
                }
            }
            realMain.bindWrite(true);
        }
    }

    static boolean blit(GuiGraphics g, int x, int y, int w, int h) {
        if (!ClientConfig.SPLITSCREEN_LIVE_POV.get() || failed || target == null || !hasContent
                || !graphicsAllowLivePov()) {
            return false;
        }
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, target.getColorTextureId());
            RenderSystem.disableBlend();
            Matrix4f mat = g.pose().last().pose();
            // framebuffers are bottom up, so v runs 1 -> 0
            BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            bb.addVertex(mat, x, y + h, 0).setUv(0.0F, 0.0F);
            bb.addVertex(mat, x + w, y + h, 0).setUv(1.0F, 0.0F);
            bb.addVertex(mat, x + w, y, 0).setUv(1.0F, 1.0F);
            bb.addVertex(mat, x, y, 0).setUv(0.0F, 1.0F);
            BufferUploader.drawWithShader(bb.buildOrThrow());
            RenderSystem.disableBlend();
            return true;
        } catch (Throwable t) {
            failed = true;
            LOG.error("[Splitscreen] live POV BLIT failed — falling back to the static panel", t);
            return false;
        }
    }
}
