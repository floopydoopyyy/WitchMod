package com.oliver.witchmod.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.entities.WatcherEyesEntity;

/** the watcher's glowing eyes, the only bit you see */
@OnlyIn(Dist.CLIENT)
public final class WatcherEyesEyesLayer extends RenderLayer<WatcherEyesEntity, WatcherEyesModel<WatcherEyesEntity>> {
    private static final RenderType EYES = RenderType.eyes(
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "textures/entity/watcher_eyes_eyes.png"));

    public WatcherEyesEyesLayer(RenderLayerParent<WatcherEyesEntity, WatcherEyesModel<WatcherEyesEntity>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, WatcherEyesEntity entity,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        // they blink every few seconds, staggered per entity
        if (blinking(entity, ageInTicks)) {
            return;
        }
        this.getParentModel().renderToBuffer(poseStack, buffer.getBuffer(EYES), 15728640, OverlayTexture.NO_OVERLAY, -1);
    }

    private static boolean blinking(WatcherEyesEntity entity, float ageInTicks) {
        int period = 55 + (entity.getId() * 7 & 31);
        int phase = (entity.getId() * 13) % period;
        int t = ((int) ageInTicks + phase) % period;
        return t < 2;
    }
}
