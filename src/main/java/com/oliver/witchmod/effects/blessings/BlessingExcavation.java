package com.oliver.witchmod.effects.blessings;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.bus.api.SubscribeEvent;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * the more you dig the faster you dig. breaking blocks builds a mining speed bonus that decays when you stop. basically
 * haste without the icon
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class BlessingExcavation extends Effect {
    private static final Map<UUID, Long> LAST_MINE = EffectState.saved("excavation/last_mine", Codec.LONG);

    public BlessingExcavation() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 28, () -> Items.IRON_PICKAXE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.EXCAVATION_BONUS, 0.0F);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.EXCAVATION_BONUS, -1.0F);
        LAST_MINE.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        float bonus = target.getData(WitchModAttachments.EXCAVATION_BONUS);
        if (bonus <= 0.0F) {
            return;
        }
        long now = target.serverLevel().getGameTime();
        long idle = now - LAST_MINE.getOrDefault(target.getUUID(), 0L);
        if (idle > Config.EXCAVATION_DECAY_GRACE.get()) {
            target.setData(WitchModAttachments.EXCAVATION_BONUS,
                    Math.max(0.0F, bonus - Config.EXCAVATION_DECAY_PER_TICK.get().floatValue()));
        } else if (now % 3 == 0) {
            float frac = Math.min(1.0F, bonus / Config.EXCAVATION_MAX_BONUS.get().floatValue());
            ServerLevel level = target.serverLevel();
            level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() * 0.5,
                    target.getZ(), 1 + Math.round(frac * 5), 0.35, 0.4, 0.35, 0.05 + frac * 0.15);
        }
    }

    public void onBlockBroken(ServerPlayer player) {
        float bonus = Math.min(Config.EXCAVATION_MAX_BONUS.get().floatValue(),
                Math.max(0.0F, player.getData(WitchModAttachments.EXCAVATION_BONUS))
                        + Config.EXCAVATION_RAMP_PER_BLOCK.get().floatValue());
        player.setData(WitchModAttachments.EXCAVATION_BONUS, bonus);
        LAST_MINE.put(player.getUUID(), player.serverLevel().getGameTime());
        markDiscoveredByVictim(player);
    }

    @Override
    public void onBlockBreak(ServerPlayer self, BlockEvent.BreakEvent event) {
        onBlockBroken(self);
    }

    /** applied to break speed, reads the synced bonus so both sides agree */
    @SubscribeEvent
    static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        float bonus = event.getEntity().getData(WitchModAttachments.EXCAVATION_BONUS);
        if (bonus > 0.0F) {
            event.setNewSpeed(event.getNewSpeed() * (1.0F + bonus));
        }
    }
}
