package com.oliver.witchmod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.WitchModAttachments;

/** gladiator holds its weapon up in a guard while a parry window's open, first and third person */
@EventBusSubscriber(modid = WitchMod.MODID, value = Dist.CLIENT)
public final class GladiatorClientHandler {
    private GladiatorClientHandler() {}

    public static final IClientItemExtensions PARRY_POSE = new IClientItemExtensions() {
        @Override
        public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
            if (hand == InteractionHand.MAIN_HAND && entity instanceof Player player && isParrying(player)) {
                return HumanoidModel.ArmPose.BLOCK;
            }
            return null;
        }
    };

    private static boolean isParrying(Player player) {
        return player.getData(WitchModAttachments.GLADIATOR_PARRY_END) > player.level().getGameTime();
    }

    @SubscribeEvent
    static void onRenderHand(RenderHandEvent event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !isParrying(player)) {
            return;
        }
        Item item = event.getItemStack().getItem();
        if (!(item instanceof SwordItem) && !(item instanceof AxeItem)) {
            return;
        }
        // an approximation of the old 1.8 block pose
        PoseStack pose = event.getPoseStack();
        pose.translate(0.05, 0.02, -0.08);
        pose.mulPose(Axis.YP.rotationDegrees(-32));
        pose.mulPose(Axis.ZP.rotationDegrees(22));
        pose.mulPose(Axis.XP.rotationDegrees(-12));
    }
}
