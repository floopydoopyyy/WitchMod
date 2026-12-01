package com.oliver.witchmod.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.WitchModDamageTypes;
import com.oliver.witchmod.data.WitchModSounds;

/** the holy water block. the bathing stuff is per player in holywaterhandler, not here */
public final class PurifyingWaterBlock extends LiquidBlock {
    public PurifyingWaterBlock(FlowingFluid fluid, Properties properties) {
        super(fluid, properties);
    }

    /** a source being set means a bucket, sources never form on their own */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide() && state.getFluidState().isSource() && !oldState.is(this)) {
            level.playSound(null, pos, WitchModSounds.BLESSED.get(), SoundSource.BLOCKS, 0.45F, 1.6F);
        }
    }

    /** undead that wade in get burned, spaced out by vanilla's invuln frames */
    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        super.entityInside(state, level, pos, entity);
        if (level.isClientSide() || !(entity instanceof LivingEntity living) || !living.getType().is(EntityTypeTags.UNDEAD)) {
            return;
        }
        // holy damage type, the shared hook does the smiting
        if (living.hurt(WitchModDamageTypes.holy(level, null), (float) (double) Config.PURIFY_UNDEAD_DAMAGE.get())
                && level instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.END_ROD, living.getX(), living.getY() + living.getBbHeight() * 0.5, living.getZ(),
                    3, 0.2, 0.3, 0.2, 0.01);
            sl.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.3F, 1.6F);
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        // rare on purpose, just the odd glint
        if (!level.getBlockState(pos.above()).isAir() || random.nextInt(200) != 0) {
            return;
        }
        double x = pos.getX() + random.nextDouble();
        double y = pos.getY() + 0.9 + random.nextDouble() * 0.1;
        double z = pos.getZ() + random.nextDouble();
        level.addParticle(ParticleTypes.END_ROD, x, y, z, 0.0, 0.02 + random.nextDouble() * 0.02, 0.0);
        if (random.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.FIREWORK, x, y, z, 0.0, 0.03, 0.0);
        }
    }
}
