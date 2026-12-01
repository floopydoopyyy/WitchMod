package com.oliver.witchmod.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;

/** holy water's fluids. lowest priority, it wont spread into any other fluid so it just stops at the edge */
public final class PurifyingWaterFluid {
    private PurifyingWaterFluid() {}

    private static boolean blockedByForeignFluid(BlockState target) {
        FluidState fs = target.getFluidState();
        if (fs.isEmpty()) {
            return false;
        }
        Fluid type = fs.getType();
        return type != WitchModFluids.PURIFYING_WATER.get() && type != WitchModFluids.PURIFYING_WATER_FLOWING.get();
    }

    public static final class Source extends BaseFlowingFluid.Source {
        public Source(BaseFlowingFluid.Properties properties) {
            super(properties);
        }

        @Override
        protected void spreadTo(LevelAccessor level, BlockPos pos, BlockState blockState, Direction direction, FluidState fluidState) {
            if (blockedByForeignFluid(blockState)) {
                return;
            }
            super.spreadTo(level, pos, blockState, direction, fluidState);
        }
    }

    public static final class Flowing extends BaseFlowingFluid.Flowing {
        public Flowing(BaseFlowingFluid.Properties properties) {
            super(properties);
        }

        @Override
        protected void spreadTo(LevelAccessor level, BlockPos pos, BlockState blockState, Direction direction, FluidState fluidState) {
            if (blockedByForeignFluid(blockState)) {
                return;
            }
            super.spreadTo(level, pos, blockState, direction, fluidState);
        }
    }
}
