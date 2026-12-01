package com.oliver.witchmod.effects.blessings;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;

/**
 * you run hot. a lit furnace you're looking at cooks way faster, we just run its cook logic a few extra times a tick so
 * fuel burns at the right rate too
 */
public final class BlessingHotStuff extends Effect {
    public BlessingHotStuff() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 21, () -> Items.COAL);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        ServerLevel level = target.serverLevel();
        double range = Config.HOTSTUFF_LOOK_RANGE.get();
        Vec3 eye = target.getEyePosition();
        Vec3 end = eye.add(target.getViewVector(1.0F).scale(range));
        BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, target));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return;
        }

        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        // lit only means it's actually burning fuel
        if (!state.hasProperty(BlockStateProperties.LIT) || !state.getValue(BlockStateProperties.LIT)
                || !(level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity furnace)) {
            return;
        }

        double mult = Config.HOTSTUFF_SPEED_MULT.get();
        // scorched forge synergy with floor is lava, scales it again
        if (com.oliver.witchmod.synergy.Synergies.SCORCHED_FORGE.activeFor(target)) {
            mult *= Config.HOTSTUFF_SCORCHED_MULT.get();
        }
        int extra = (int) Math.round(mult) - 1;  // it already ticks once itself
        for (int i = 0; i < extra; i++) {
            BlockState now = level.getBlockState(pos);
            if (!(level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity f)) {
                break;
            }
            AbstractFurnaceBlockEntity.serverTick(level, pos, now, f);
        }
        markDiscoveredByVictim(target);

        level.sendParticles(ParticleTypes.FLAME, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5,
                2, 0.2, 0.1, 0.2, 0.01);
    }
}
