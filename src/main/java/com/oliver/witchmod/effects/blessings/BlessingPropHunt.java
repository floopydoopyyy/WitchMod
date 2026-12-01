package com.oliver.witchmod.effects.blessings;

import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.Blessings;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.SubscribeEvent;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.EffectState;

/** prop hunt. crouch and hold still for a second to turn into the block you're standing on. any real action drops it */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class BlessingPropHunt extends Effect {
    private static final Map<UUID, Integer> STILL = EffectState.session("prop_hunt/still");
    private static final Map<UUID, Vec3> LAST_POS = EffectState.session("prop_hunt/last_pos");

    public BlessingPropHunt() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.FLOWER_POT);
    }

    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> scryingDetail(ServerPlayer target) {
        int id = target.getData(WitchModAttachments.PROPHUNT_BLOCK);
        if (id < 0) {
            return java.util.Optional.of(net.minecraft.network.chat.Component.translatable("witchmod.scry.prop_hunt.none"));
        }
        return java.util.Optional.of(net.minecraft.network.chat.Component.translatable("witchmod.scry.prop_hunt.active",
                net.minecraft.world.level.block.Block.stateById(id).getBlock().getName()));
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        UUID id = target.getUUID();
        ServerLevel level = target.serverLevel();
        Vec3 pos = target.position();
        Vec3 last = LAST_POS.put(id, pos);
        boolean crouching = target.isCrouching() && !target.isSwimming();
        boolean disguised = target.getData(WitchModAttachments.PROPHUNT_BLOCK) >= 0;

        if (!disguised) {
            boolean still = last != null && last.distanceToSqr(pos) < 0.0016;
            if (crouching && still) {
                if (STILL.merge(id, 1, Integer::sum) >= Config.PROPHUNT_STILL_TICKS.get()) {
                    anchor(target, level, true);
                }
            } else {
                STILL.put(id, 0);
            }
            return;
        }

        // already a prop: crouch grid aligns you but keeps the block
        if (crouching) {
            target.setData(WitchModAttachments.PROPHUNT_ANCHOR, supportPos(target).above().asLong());
        } else {
            target.setData(WitchModAttachments.PROPHUNT_ANCHOR, Long.MIN_VALUE);
        }
    }

    @Override
    public void onRemove(ServerPlayer target) {
        if (target.getData(WitchModAttachments.PROPHUNT_BLOCK) >= 0) {
            cancel(target);
        }
        STILL.remove(target.getUUID());
        LAST_POS.remove(target.getUUID());
    }

    public static void actionTaken(ServerPlayer player) {
        if (player.getData(WitchModAttachments.PROPHUNT_BLOCK) >= 0) {
            cancel(player);
        }
    }

    /** robust against feet sitting a hair below the block */
    private static BlockPos supportPos(ServerPlayer target) {
        return BlockPos.containing(target.getX(), target.getY() - 0.1, target.getZ());
    }

    private static void anchor(ServerPlayer target, ServerLevel level, boolean entering) {
        BlockPos support = supportPos(target);
        BlockState state = level.getBlockState(support);
        if (state.isAir() || state.getRenderShape() != RenderShape.MODEL) {
            return;  // nothing solid to become
        }
        int newId = Block.getId(state);
        int oldId = target.getData(WitchModAttachments.PROPHUNT_BLOCK);
        target.setData(WitchModAttachments.PROPHUNT_BLOCK, newId);
        target.setData(WitchModAttachments.PROPHUNT_ANCHOR, support.above().asLong());
        if (entering || newId != oldId) {
            level.playSound(null, target.blockPosition(), state.getSoundType().getPlaceSound(), SoundSource.PLAYERS, 0.8F, 1.5F);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF,
                    target.getX(), target.getY() + 0.5, target.getZ(), 10, 0.3, 0.4, 0.3, 0.02);
            if (entering) {
                Blessings.PROP_HUNT.get().markDiscoveredByVictim(target);
            }
        }
    }

    private static void cancel(ServerPlayer target) {
        int wasId = target.getData(WitchModAttachments.PROPHUNT_BLOCK);
        target.setData(WitchModAttachments.PROPHUNT_BLOCK, -1);
        target.setData(WitchModAttachments.PROPHUNT_ANCHOR, Long.MIN_VALUE);
        STILL.put(target.getUUID(), 0);
        ServerLevel level = target.serverLevel();
        if (wasId >= 0) {
            BlockState was = Block.stateById(wasId);
            level.playSound(null, target.blockPosition(), was.getSoundType().getBreakSound(), SoundSource.PLAYERS, 0.8F, 1.5F);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF,
                    target.getX(), target.getY() + 0.5, target.getZ(), 10, 0.3, 0.4, 0.3, 0.02);
        }
    }

    // listeners not hooks, they need cancel priority

    @SubscribeEvent
    static void onAttack(AttackEntityEvent event) {
        actionBy(event.getEntity());
    }

    @SubscribeEvent
    static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        actionBy(event.getEntity());
    }

    @SubscribeEvent
    static void onUseItem(PlayerInteractEvent.RightClickItem event) {
        actionBy(event.getEntity());
    }

    @SubscribeEvent
    static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        actionBy(event.getEntity());
    }

    @SubscribeEvent
    static void onInteract(PlayerInteractEvent.EntityInteract event) {
        actionBy(event.getEntity());
    }

    private static void actionBy(Entity entity) {
        if (entity instanceof ServerPlayer player) {
            actionTaken(player);
        }
    }
}
