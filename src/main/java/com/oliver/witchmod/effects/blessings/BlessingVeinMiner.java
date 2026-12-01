package com.oliver.witchmod.effects.blessings;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.effects.Blessings;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * break an ore or log and the whole vein or tree comes down. each extra block costs half the durability of breaking it
 * normally. fortune works too
 */
public final class BlessingVeinMiner extends Effect {
    /** stops the flood fill retriggering the break event on its own blocks */
    private static final ThreadLocal<Boolean> BUSY = ThreadLocal.withInitial(() -> false);

    public BlessingVeinMiner() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 42, () -> Items.IRON_ORE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    public static void onBreak(ServerPlayer player, ServerLevel level, BlockPos origin, BlockState state) {
        if (BUSY.get()) {
            return;
        }
        boolean log = state.is(BlockTags.LOGS);
        boolean ore = state.is(Tags.Blocks.ORES);
        if (!log && !ore) {
            return;
        }
        ItemStack tool = player.getMainHandItem();
        int cap = Config.VEIN_MINER_MAX.get();
        Set<BlockPos> found = new HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        found.add(origin);
        queue.add(origin);
        while (!queue.isEmpty() && found.size() < cap) {
            BlockPos p = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        BlockPos np = p.offset(dx, dy, dz);
                        if (found.contains(np) || found.size() >= cap) {
                            continue;
                        }
                        BlockState ns = level.getBlockState(np);
                        // trees connect through any log, veins through the same ore
                        boolean match = log ? ns.is(BlockTags.LOGS) : ns.is(state.getBlock());
                        if (match) {
                            found.add(np);
                            queue.add(np);
                        }
                    }
                }
            }
        }
        found.remove(origin);  // vanilla already breaks the one you hit
        if (found.isEmpty()) {
            return;
        }
        BUSY.set(true);
        try {
            int extra = 0;
            for (BlockPos p : found) {
                BlockState bs = level.getBlockState(p);
                // respects fortune/silk and fires blockdropsevent
                Block.dropResources(bs, level, p, level.getBlockEntity(p), player, tool);
                blockFx(level, bs, p);
                level.removeBlock(p, false);
                extra++;
            }
            if (extra > 0 && tool.isDamageableItem()) {
                tool.hurtAndBreak(Math.max(1, Math.round(extra * 0.5F)), player, EquipmentSlot.MAINHAND);
            }
        } finally {
            BUSY.set(false);
        }
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT,
                origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5, 30, 0.6, 0.6, 0.6, 0.6);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLASH,
                origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5, 1, 0, 0, 0, 0);
        Blessings.VEIN_MINER.get().markDiscoveredByVictim(player);
    }

    private static void blockFx(ServerLevel level, BlockState state, BlockPos p) {
        double x = p.getX() + 0.5, y = p.getY() + 0.5, z = p.getZ() + 0.5;
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(
                net.minecraft.core.particles.ParticleTypes.BLOCK, state), x, y, z, 10, 0.3, 0.3, 0.3, 0.02);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, x, y, z, 4, 0.25, 0.25, 0.25, 0.15);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, x, y, z, 2, 0.3, 0.3, 0.3, 0.0);
    }

    @Override
    public void onBlockBreak(ServerPlayer self, BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            onBreak(self, level, event.getPos(), event.getState());
        }
    }
}
