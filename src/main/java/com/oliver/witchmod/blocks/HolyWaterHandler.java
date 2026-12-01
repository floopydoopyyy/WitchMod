package com.oliver.witchmod.blocks;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.EffectManager;

/**
 * what happens when you stand in holy water. splashes, a bit of shine, and if you're carrying effects it slowly washes
 * them off, faster the longer you soak
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class HolyWaterHandler {
    /** so the entry splash only plays once */
    private static final Set<UUID> BATHING = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Integer> SOAK_TICKS = new ConcurrentHashMap<>();

    private HolyWaterHandler() {}

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!HolyWater.isProtecting(player)) {
            BATHING.remove(player.getUUID());
            SOAK_TICKS.remove(player.getUUID());
            return;
        }
        ServerLevel level = player.serverLevel();

        // holy water gives the protected shield while you're in it
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                com.oliver.witchmod.data.WitchModMobEffects.PROTECTED, 20, 0, true, false, true));

        if (BATHING.add(player.getUUID())) {
            level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.5F, 1.2F);
        }
        // swim sound even if the water tag misses it
        double horiz = player.getDeltaMovement().horizontalDistanceSqr();
        if (horiz > 0.004 && player.tickCount % 11 == 0) {
            level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_SWIM, SoundSource.PLAYERS, 0.4F, 1.0F);
        }
        if (player.tickCount % 15 == 0) {
            level.sendParticles(ParticleTypes.END_ROD,
                    player.getX(), player.getY() + player.getBbHeight() * 0.6, player.getZ(),
                    1, player.getBbWidth() * 0.5, player.getBbHeight() * 0.4, player.getBbWidth() * 0.5, 0.0);
        }

        // the longer you soak the harder it cleanses
        int soak = SOAK_TICKS.merge(player.getUUID(), 1, Integer::sum);

        if (EffectManager.activeCount(player) > 0) {
            int drain = Math.max(1, (int) Math.round(Config.PURIFY_DRAIN_TICKS_PER_TICK.get() * soakMultiplier(soak)));
            // reducealldurations resyncs so the visible timer drops too
            EffectManager.reduceAllDurations(player, drain);
            if (player.tickCount % 8 == 0) {
                drainMote(level, player);
            }
            if (player.tickCount % 14 == 0) {
                level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                        SoundSource.PLAYERS, 0.5F, 1.4F);
            }
            // the narrator points out you're washing off the curse it's riding on
            if (player.tickCount % 40 == 0) {
                com.oliver.witchmod.effects.curses.CurseNarrator.event(player, "holy_water");
            }
        }
    }

    private static double soakMultiplier(int soak) {
        double base = Config.PURIFY_RAMP_MIN_MULT.get();
        double peak = Config.PURIFY_RAMP_MAX_MULT.get();
        int ramp1 = Config.PURIFY_RAMP_TICKS.get();
        if (soak <= ramp1) {
            return base + (peak - base) * Math.min(1.0, (double) soak / ramp1);
        }
        int ramp2 = Config.PURIFY_RAMP2_TICKS.get();
        double frac2 = ramp2 <= 0 ? 1.0 : Math.min(1.0, (double) (soak - ramp1) / ramp2);
        return peak + peak * frac2;
    }

    private static void drainMote(ServerLevel level, ServerPlayer p) {
        double ang = level.random.nextDouble() * Math.PI * 2;
        double r = 1.0 + level.random.nextDouble() * 0.4;
        double px = p.getX() + Math.cos(ang) * r;
        double pz = p.getZ() + Math.sin(ang) * r;
        double py = p.getY() + 0.4 + level.random.nextDouble() * p.getBbHeight();
        double vx = (p.getX() - px) * 0.22;
        double vz = (p.getZ() - pz) * 0.22;
        level.sendParticles(ParticleTypes.END_ROD, px, py, pz, 0, vx, 0.02, vz, 1.0);
    }
}
