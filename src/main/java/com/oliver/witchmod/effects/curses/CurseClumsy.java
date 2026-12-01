package com.oliver.witchmod.effects.curses;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.effects.Curses;
import net.neoforged.neoforge.event.level.BlockEvent;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * you keep getting it slightly wrong. sometimes a block you place faces the wrong way, lands one over, or turns out to
 * be a different block from your hotbar. the chance ramps up the longer you go without a slip
 */
public final class CurseClumsy extends Effect {
    /** clean placements since the last slip, drives the ramp */
    private static final Map<UUID, Integer> CLEAN_RUN = EffectState.saved("clumsy/clean_run", Codec.INT);

    /** properties that mean it has a facing worth messing up */
    private static final Property<?>[] ORIENTATION_PROPS = {
            BlockStateProperties.HORIZONTAL_FACING,
            BlockStateProperties.FACING,
            BlockStateProperties.AXIS,
            BlockStateProperties.ROTATION_16,
    };

    private enum Slip { ORIENTATION, LOCATION, WRONG_BLOCK }

    public CurseClumsy() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 20, () -> Items.EGG);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onRemove(ServerPlayer target) {
        CLEAN_RUN.remove(target.getUUID());
    }

    /** the block's already in the world here */
    public static void onBlockPlaced(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState placedState) {
        UUID id = player.getUUID();
        RandomSource rng = player.getRandom();

        int clean = CLEAN_RUN.getOrDefault(id, 0);
        double chance = Math.min(Config.CLUMSY_MAX_CHANCE.get(),
                Config.CLUMSY_BASE_CHANCE.get() + Config.CLUMSY_PER_BLOCK_CHANCE.get() * clean);
        if (rng.nextDouble() * 100.0 >= chance) {
            CLEAN_RUN.put(id, clean + 1);
            return;
        }
        CLEAN_RUN.put(id, 0);

        boolean oriental = isOriented(placedState);
        Slip slip = chooseSlip(rng, oriental);
        boolean handled = switch (slip) {
            case ORIENTATION -> wrongOrientation(level, pos, placedState, rng);
            case LOCATION -> wrongLocation(level, pos, placedState, rng);
            case WRONG_BLOCK -> wrongBlock(player, level, pos, placedState, rng);
        };
        // if the chosen slip cant apply, fall back to wrong location
        if (!handled && slip != Slip.LOCATION) {
            handled = wrongLocation(level, pos, placedState, rng);
        }
        if (handled) {
            level.playSound(null, pos, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.BLOCKS, 0.5F, 0.8F);
            Curses.CLUMSY.value().markDiscoveredByVictim(player);
        }
    }

    private static Slip chooseSlip(RandomSource rng, boolean oriental) {
        int roll = rng.nextInt(100);
        if (oriental) {
            int orient = Config.CLUMSY_ORIENTAL_ORIENTATION.get();
            int loc = Config.CLUMSY_ORIENTAL_LOCATION.get();
            if (roll < orient) {
                return Slip.ORIENTATION;
            }
            return roll < orient + loc ? Slip.LOCATION : Slip.WRONG_BLOCK;
        }
        return roll < Config.CLUMSY_PLAIN_LOCATION.get() ? Slip.LOCATION : Slip.WRONG_BLOCK;
    }

    private static boolean wrongOrientation(ServerLevel level, BlockPos pos, BlockState state, RandomSource rng) {
        Rotation[] turns = {Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};
        // random start so it's not always 90 clockwise
        int start = rng.nextInt(turns.length);
        for (int i = 0; i < turns.length; i++) {
            BlockState rotated = state.rotate(turns[(start + i) % turns.length]);
            if (rotated != state) {
                level.setBlock(pos, rotated, Block.UPDATE_ALL);
                return true;
            }
        }
        return false;
    }

    private static boolean wrongLocation(ServerLevel level, BlockPos pos, BlockState state, RandomSource rng) {
        List<Direction> dirs = new ArrayList<>(List.of(Direction.values()));
        java.util.Collections.shuffle(dirs, new java.util.Random(rng.nextLong()));
        for (Direction dir : dirs) {
            BlockPos moved = pos.relative(dir);
            if (level.getBlockState(moved).canBeReplaced()
                    && state.canSurvive(level, moved)) {
                level.removeBlock(pos, false);           // pick it back up, no drop
                level.setBlock(moved, state, Block.UPDATE_ALL);
                return true;
            }
        }
        return false;
    }

    private static boolean wrongBlock(ServerPlayer player, ServerLevel level, BlockPos pos,
                                      BlockState placedState, RandomSource rng) {
        Inventory inventory = player.getInventory();
        Block placedBlock = placedState.getBlock();

        List<Integer> candidates = new ArrayList<>();
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.getItem() instanceof BlockItem blockItem
                    && blockItem.getBlock() != placedBlock
                    && stack.getCount() > 0) {
                candidates.add(slot);
            }
        }
        if (candidates.isEmpty()) {
            return false;  // nothing else to fumble, fall back
        }
        int slot = candidates.get(rng.nextInt(candidates.size()));
        BlockItem wrong = (BlockItem) inventory.getItem(slot).getItem();

        level.removeBlock(pos, false);
        // refund the block you meant to place, vanilla already spent it
        inventory.add(new ItemStack(placedBlock));
        // and spend one of the block that went down
        inventory.getItem(slot).shrink(1);
        level.setBlock(pos, wrong.getBlock().defaultBlockState(), Block.UPDATE_ALL);
        return true;
    }

    private static boolean isOriented(BlockState state) {
        for (Property<?> property : ORIENTATION_PROPS) {
            if (state.hasProperty(property)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void onBlockPlace(ServerPlayer self, BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            onBlockPlaced(self, level, event.getPos(), event.getPlacedBlock());
        }
    }
}
