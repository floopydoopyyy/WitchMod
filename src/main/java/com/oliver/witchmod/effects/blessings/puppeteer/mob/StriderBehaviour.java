package com.oliver.witchmod.effects.blessings.puppeteer.mob;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.blessings.puppeteer.*;

/**
 * the strider. no move, it's a lava walker: stands on lava and runs fast across it, fire cant touch it, and out of the
 * warm it shivers and slows. water hurts. ridden like a pig with warped fungus
 */
public final class StriderBehaviour implements PuppetBehaviour {
    public static final StriderBehaviour INSTANCE = new StriderBehaviour();

    private StriderBehaviour() {}

    private static final ResourceLocation STRIDER_WARMTH_ID = EffectUtil.modifierId("puppeteer_strider_warmth");

    /** dash power 1, synced for the cold look */
    public static boolean cold(Player player) {
        return PuppetType.byId(player.getData(WitchModAttachments.PUPPET_TYPE)) == PuppetType.STRIDER
                && player.getData(WitchModAttachments.PUPPET_DASH_POWER) == 1;
    }

    /** vanilla's warmth test */
    private static boolean warm(ServerPlayer player) {
        BlockPos at = player.blockPosition();
        return player.level().getBlockState(at).is(BlockTags.STRIDER_WARM_BLOCKS)
                || player.level().getBlockState(at.below()).is(BlockTags.STRIDER_WARM_BLOCKS)
                || player.getFluidHeight(FluidTags.LAVA) > 0.0;
    }

    @Override
    public void tick(ServerPlayer player, PuppetType type, int ticksRemaining) {
        boolean cold = !warm(player);
        if (cold != cold(player)) {
            player.setData(WitchModAttachments.PUPPET_DASH_POWER, cold ? 1 : 0);
        }
        // vanilla: 0.55 vs 0.35 of its speed
        double warmth = cold ? -Config.PUPPETEER_STRIDER_COLD_SLOW.get() : Config.PUPPETEER_STRIDER_LAVA_SPEED.get();
        net.minecraft.world.entity.ai.attributes.AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        AttributeModifier had = speed == null ? null : speed.getModifier(STRIDER_WARMTH_ID);
        if (had == null || had.amount() != warmth) {  // only on a change, or it'd resync every tick
            EffectUtil.addModifier(player, Attributes.MOVEMENT_SPEED, STRIDER_WARMTH_ID, warmth, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }
        if (player.isInWaterRainOrBubble()) {
            player.hurt(player.damageSources().drown(), 1.0F);
        }
        FarmAnimalBehaviour.lure(player, type);
        RideSteering.tick(player);
    }

    @Override
    public boolean interact(Player user, InteractionHand hand, ItemStack stack, ServerPlayer puppet, PuppetType type) {
        return RideSteering.interact(user, hand, stack, puppet, type);
    }

    @Override
    public void clear(ServerPlayer player, CompoundTag data) {
        EffectUtil.removeModifier(player, Attributes.MOVEMENT_SPEED, STRIDER_WARMTH_ID);
        RideSteering.clear(player);
    }

    @Override
    public boolean dealsMelee(ServerPlayer player, PuppetType type) {
        return false;
    }

    @Override
    public void controls(Player player, PuppetType type, PuppetControls out) {
    }
}
