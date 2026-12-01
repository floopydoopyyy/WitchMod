package com.oliver.witchmod.blocks;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.network.PacketDistributor;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.DiscoveryManager;
import com.oliver.witchmod.network.WitchModNetwork;

/** a lectern that tattles. right click to see recent casts nearby, newest first */
public final class LedgerBlock extends Block implements EntityBlock {
    /** faces the reader like a lectern does */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public LedgerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LedgerBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }
        LedgerFeedback.register(level, pos);  // make sure it reacts to future casts this session

        int range = Config.LEDGER_RANGE.get();
        long now = level.getGameTime();

        List<WitchModNetwork.LedgerEntry> entries = new ArrayList<>();
        if (level.getBlockEntity(pos) instanceof LedgerBlockEntity be) {
            for (LedgerBlockEntity.Row r : be.newestFirst()) {
                String effect = DiscoveryManager.titleCase(r.effectId().getPath());
                String result = r.result() + " · " + ago(now - r.gameTime());
                entries.add(new WitchModNetwork.LedgerEntry(r.caster(), r.target(), effect, r.modifier(), result, r.scribbled()));
            }
        }
        PacketDistributor.sendToPlayer(serverPlayer, new WitchModNetwork.LedgerPayload(range, entries));
        return InteractionResult.SUCCESS;
    }

    private static String ago(long ticks) {
        if (ticks < 0) {
            ticks = 0;
        }
        long seconds = ticks / 20;
        if (seconds < 60) {
            return seconds + "s ago";
        }
        long minutes = seconds / 60;
        if (minutes < 60) {
            return minutes + "m ago";
        }
        long hours = minutes / 60;
        return hours + "h ago";
    }
}
