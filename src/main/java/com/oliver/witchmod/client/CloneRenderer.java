package com.oliver.witchmod.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;

import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.entities.CloneEntity;

/**
 * draws confusion's doppelgangers as a real player model wearing the owner's actual skin, so they're convincing. with
 * disguise they wear the disguise instead
 */
public final class CloneRenderer extends MobRenderer<CloneEntity, PlayerModel<CloneEntity>> {
    /** cached dummy mobs so we're not building one every frame */
    private static final Map<UUID, Mob> DECOY_MOBS = new HashMap<>();

    public CloneRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
    }

    @Override
    public void render(CloneEntity clone, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        Player owner = ownerPlayer(clone);
        if (owner != null) {
            // owner's mid form change, decoys puff out with them
            long flash = owner.getData(WitchModAttachments.CONCEAL_FLASH_END);
            if (flash > 0 && owner.level().getGameTime() < flash) {
                return;
            }
            int prop = owner.getData(WitchModAttachments.PROPHUNT_BLOCK);
            if (prop >= 0) {
                poseStack.pushPose();
                poseStack.translate(-0.5, 0.0, -0.5);
                Minecraft.getInstance().getBlockRenderer().renderSingleBlock(Block.stateById(prop), poseStack,
                        buffer, packedLight, OverlayTexture.NO_OVERLAY);
                poseStack.popPose();
                return;
            }
            int type = owner.getData(WitchModAttachments.DISGUISE_TYPE);
            if (type >= 0 && renderAsMob(clone, type, entityYaw, partialTick, poseStack, buffer, packedLight)) {
                return;
            }
        }
        super.render(clone, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    private boolean renderAsMob(CloneEntity clone, int type, float yaw, float pt, PoseStack pose,
                                MultiBufferSource buffer, int light) {
        EntityType<?> want = switch (type) {
            case 1 -> EntityType.SHEEP;
            case 2 -> EntityType.PIG;
            case 3 -> EntityType.BAT;
            case 4 -> EntityType.SPIDER;
            case 5 -> EntityType.VILLAGER;
            case 7 -> EntityType.COD;
            default -> EntityType.COW;
        };
        if (DECOY_MOBS.size() > 64) {
            DECOY_MOBS.clear();  // stale decoys pile up, cheap periodic reset
        }
        Mob m = DECOY_MOBS.get(clone.getUUID());
        if (m == null || m.getType() != want) {
            if (!(want.create(clone.level()) instanceof Mob mob)) {
                return false;
            }
            m = mob;
            DECOY_MOBS.put(clone.getUUID(), m);
        }
        m.setYRot(yaw);
        m.yRotO = yaw;
        m.yBodyRot = yaw;
        m.yBodyRotO = yaw;
        m.yHeadRot = yaw;
        m.yHeadRotO = yaw;
        m.setXRot(clone.getXRot());
        m.xRotO = clone.getXRot();
        float dx = (float) (clone.getX() - clone.xOld);
        float dz = (float) (clone.getZ() - clone.zOld);
        m.walkAnimation.update(Math.min((float) Math.sqrt(dx * dx + dz * dz) * 4.0F, 1.0F), 0.4F);
        m.tickCount = clone.tickCount;
        if (m instanceof net.minecraft.world.entity.ambient.Bat bat) {
            // dummies never tick so the flap anim stays frozen otherwise
            bat.setResting(false);
            bat.flyAnimationState.animateWhen(true, bat.tickCount);
            bat.restAnimationState.stop();
        }
        boolean flop = m instanceof net.minecraft.world.entity.animal.AbstractFish && !clone.isInWater();
        if (m instanceof net.minecraft.world.entity.animal.AbstractFish) {
            DisguiseClient.mirrorWaterState(m, clone.isInWater());
        }
        EntityRenderer<? super Mob> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(m);
        if (flop) {
            float t = (clone.tickCount + pt) * 0.9F;
            pose.pushPose();
            pose.translate(0, 0.15, 0);
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(net.minecraft.util.Mth.sin(t) * 22.0F));
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(net.minecraft.util.Mth.cos(t * 1.3F) * 20.0F));
        }
        renderMob(renderer, m, yaw, pt, pose, buffer, light);
        if (flop) {
            pose.popPose();
        }
        return true;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void renderMob(EntityRenderer renderer, Mob m, float yaw, float pt, PoseStack pose,
                                  MultiBufferSource buffer, int light) {
        renderer.render(m, yaw, pt, pose, buffer, light);
    }

    private static Player ownerPlayer(CloneEntity clone) {
        UUID owner = clone.getOwnerId().orElse(null);
        if (owner == null || Minecraft.getInstance().level == null) {
            return null;
        }
        return Minecraft.getInstance().level.getPlayerByUUID(owner);
    }

    @Override
    public ResourceLocation getTextureLocation(CloneEntity entity) {
        UUID owner = entity.getOwnerId().orElse(null);
        if (owner != null && Minecraft.getInstance().getConnection() != null) {
            PlayerInfo info = Minecraft.getInstance().getConnection().getPlayerInfo(owner);
            if (info != null) {
                return info.getSkin().texture();
            }
        }
        return DefaultPlayerSkin.get(owner != null ? owner : entity.getUUID()).texture();
    }
}
