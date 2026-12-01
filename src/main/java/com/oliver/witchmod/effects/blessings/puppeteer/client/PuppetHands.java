package com.oliver.witchmod.effects.blessings.puppeteer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;

import com.mojang.blaze3d.vertex.PoseStack;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.blessings.puppeteer.PuppetGroup;
import com.oliver.witchmod.effects.blessings.puppeteer.PuppetType;
import com.oliver.witchmod.effects.blessings.puppeteer.mob.AllayBehaviour;

import static com.oliver.witchmod.effects.blessings.puppeteer.client.PuppetDummies.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.client.PuppeteerClient.*;

/** what a puppet holds in first person, since it has no hands of its own */
@EventBusSubscriber(modid = WitchMod.MODID, value = Dist.CLIENT)
public final class PuppetHands {
    private PuppetHands() {}

    @SubscribeEvent
    static void onRenderHand(RenderHandEvent event) {
        Player player = Minecraft.getInstance().player;
        if (player == null || typeOf(player).isEmpty()) {
            return;
        }
        PuppetType type = PuppetType.byId(typeOf(player));
        if (event.getHand() == InteractionHand.MAIN_HAND && !player.getMainHandItem().isEmpty()) {
            // the vindicator's axe is drawn by hand, vanilla's placement throws it off screen
            if (type != null && type.group() == PuppetGroup.VINDICATOR) {
                event.setCanceled(true);
                boolean winding = player.getData(WitchModAttachments.PUPPET_FUSE) > 0;
                renderHeldWeapon(player, player.getMainHandItem().copy(), event, winding);
                return;
            }
            return;  // bows and crossbows, let vanilla do it
        }
        event.setCanceled(true);  // a puppet otherwise has no hands
        // ...but a fox can see what's in its mouth
        if (event.getHand() == InteractionHand.MAIN_HAND && type == PuppetType.FOX) {
            net.minecraft.nbt.ListTag hands = player.getData(WitchModAttachments.PUPPET_DATA).getList("HandItems", net.minecraft.nbt.Tag.TAG_COMPOUND);
            ItemStack carried = hands.isEmpty() ? ItemStack.EMPTY : ItemStack.parseOptional(player.registryAccess(), hands.getCompound(0));
            if (!carried.isEmpty()) {
                PoseStack pose = event.getPoseStack();
                pose.pushPose();
                pose.translate(0.0, -0.42, -0.72);
                pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(20.0F));
                pose.scale(0.65F, 0.65F, 0.65F);
                Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(player, carried,
                        net.minecraft.world.item.ItemDisplayContext.GROUND, false, pose, event.getMultiBufferSource(), event.getPackedLight());
                pose.popPose();
            }
        }
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (type == PuppetType.DROWNED) {
            renderHeldWeapon(player, new ItemStack(Items.TRIDENT), event, player.getData(WitchModAttachments.PUPPET_FUSE) > 0);
        }
        if (type == PuppetType.IRON_GOLEM && player.getData(WitchModAttachments.PUPPET_FUSE) > 0) {
            PoseStack pose = event.getPoseStack();
            pose.pushPose();
            pose.translate(0.0, -0.55, -0.6);
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-25.0F));
            Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(player, new ItemStack(Items.POPPY),
                    net.minecraft.world.item.ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, false, pose,
                    event.getMultiBufferSource(), event.getPackedLight());
            pose.popPose();
        }
        if (type == PuppetType.ENDERMAN) {
            ItemStack block = endermanCarried(player);
            if (!block.isEmpty()) {
                renderFirstPersonItem(player, block, event, false);
            }
        }
        if (type == PuppetType.ALLAY) {
            ItemStack carried = AllayBehaviour.allayHeld(player);
            if (!carried.isEmpty()) {
                PoseStack pose = event.getPoseStack();
                pose.pushPose();
                pose.translate(0.0, -0.35, -0.6);
                pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-20.0F));
                pose.scale(0.7F, 0.7F, 0.7F);
                Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(player, carried,
                        net.minecraft.world.item.ItemDisplayContext.GROUND, false, pose, event.getMultiBufferSource(), event.getPackedLight());
                pose.popPose();
            }
        }
    }

    static void renderHeldWeapon(Player player, ItemStack stack, RenderHandEvent event, boolean raised) {
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        if (raised) {
            pose.translate(0.2, 0.2, -0.55);
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-75.0F));
        } else {
            double jab = Math.sin(player.getAttackAnim(event.getPartialTick()) * Math.PI);  // 0 at rest, peaks mid-swing
            pose.translate(0.32, -0.32 - jab * 0.08, -0.5 - jab * 0.45);
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-18.0F - (float) (jab * 38.0)));
        }
        Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(player, stack,
                net.minecraft.world.item.ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, false, pose,
                event.getMultiBufferSource(), event.getPackedLight());
        pose.popPose();
    }

    static void renderFirstPersonItem(Player player, ItemStack stack, RenderHandEvent event, boolean raised) {
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        if (raised) {
            pose.translate(0.2, 0.2, -0.55);
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-75.0F));
        } else {
            pose.translate(0.25, -0.3, -0.6);
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-15.0F));
        }
        Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(player, stack,
                net.minecraft.world.item.ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, false, pose,
                event.getMultiBufferSource(), event.getPackedLight());
        pose.popPose();
    }

    static ItemStack endermanCarried(Player player) {
        net.minecraft.nbt.CompoundTag data = player.getData(WitchModAttachments.PUPPET_DATA);
        if (!data.contains("carriedBlockState", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            return ItemStack.EMPTY;
        }
        try {
            net.minecraft.world.level.block.state.BlockState state = net.minecraft.nbt.NbtUtils.readBlockState(
                    player.level().holderLookup(net.minecraft.core.registries.Registries.BLOCK), data.getCompound("carriedBlockState"));
            net.minecraft.world.item.Item item = state.getBlock().asItem();
            return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
        } catch (RuntimeException e) {
            return ItemStack.EMPTY;
        }
    }
}
