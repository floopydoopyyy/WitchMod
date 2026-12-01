package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectState;

/**
 * the ground remembers being lava and only notices you when you stop. stand still past a grace period and you burn,
 * worse the longer you stay. the grace makes it fair, the ramp makes standing still a bad idea
 */
public final class CurseFloorIsLava extends Effect {
    private static final Map<UUID, Vec3> ANCHOR = EffectState.session("floor_is_lava/anchor");
    private static final Map<UUID, Integer> STILL_TICKS = EffectState.session("floor_is_lava/still_ticks");
    private static final Map<UUID, Integer> BURNS = EffectState.session("floor_is_lava/burns");

    public CurseFloorIsLava() {
        super(EffectCategory.CURSE, EffectCostTier.MAJOR, 55, () -> Items.MAGMA_BLOCK);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        reset(target);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        ANCHOR.remove(target.getUUID());
        STILL_TICKS.remove(target.getUUID());
        BURNS.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        UUID id = target.getUUID();
        Vec3 anchor = ANCHOR.get(id);
        if (anchor == null) {
            reset(target);  // self heal after relog
            return;
        }

        double reset = Config.FIL_MOVEMENT_RESET_DISTANCE.get();
        if (target.position().distanceToSqr(anchor) >= reset * reset) {
            reset(target);
            return;
        }

        int still = STILL_TICKS.merge(id, 1, Integer::sum);
        int grace = Config.FIL_GRACE_TICKS.get();
        if (still <= grace) {
            return;
        }
        // warn just before the first burn so it reads as the floor heating up
        if (still % 5 == 0) {
            smoulder(target, still - grace);
        }
        if ((still - grace) % Config.FIL_DAMAGE_INTERVAL.get() != 0) {
            return;
        }
        burn(target, BURNS.merge(id, 1, Integer::sum));
    }

    private static void reset(ServerPlayer target) {
        ANCHOR.put(target.getUUID(), target.position());
        STILL_TICKS.put(target.getUUID(), 0);
        BURNS.put(target.getUUID(), 0);
    }

    private void burn(ServerPlayer target, int consecutiveBurns) {
        double damage = Math.min(
                Config.FIL_BASE_DAMAGE.get() + Config.FIL_RAMP_PER_BURN.get() * (consecutiveBurns - 1),
                Config.FIL_MAX_DAMAGE.get());

        ServerLevel level = target.serverLevel();
        target.hurt(level.damageSources().hotFloor(), (float) damage);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.GENERIC_BURN, SoundSource.PLAYERS, 0.5F, 1.6F + target.getRandom().nextFloat() * 0.2F);
        markDiscoveredByVictim(target);
    }

    private static void smoulder(ServerPlayer target, int ticksBurning) {
        int count = 2 + Math.min(10, ticksBurning / 20);
        target.serverLevel().sendParticles(ParticleTypes.FLAME,
                target.getX(), target.getY() + 0.05, target.getZ(),
                count, 0.3, 0.02, 0.3, 0.01);
        target.serverLevel().sendParticles(ParticleTypes.SMOKE,
                target.getX(), target.getY() + 0.05, target.getZ(),
                count, 0.3, 0.02, 0.3, 0.005);
    }
}
