package com.oliver.witchmod.effects.blessings;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import org.joml.Vector3f;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.data.WitchModMobEffects;
import com.oliver.witchmod.data.WitchModSounds;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraft.world.entity.LivingEntity;
import com.oliver.witchmod.data.EffectState;

/**
 * slip out of sight. nobody can see you (armour and items included) and mobs cant lock on, unless they get within ~6
 * blocks. getting close is the counterplay. the hiding is client side
 */
public final class BlessingUnseen extends Effect {
    private static final Map<UUID, Boolean> VISIBLE = EffectState.session("unseen/visible");

    public static final DustParticleOptions BLACK = new DustParticleOptions(new Vector3f(0.03F, 0.03F, 0.03F), 0.7F);

    public BlessingUnseen() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 42, () -> Items.INK_SAC);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.UNSEEN_ACTIVE, 1);
        VISIBLE.put(target.getUUID(), true);  // assume seen at first so casting it fires the cloak feedback
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.UNSEEN_ACTIVE, -1);
        target.removeEffect(WitchModMobEffects.UNSEEN);
        VISIBLE.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        ServerLevel level = target.serverLevel();
        double reveal = Config.UNSEEN_REVEAL_DISTANCE.get();
        double revealSqr = reveal * reveal;

        // seen = any player or mob within reveal distance
        boolean seenByPlayer = !level.getPlayers(p -> p != target && p.isAlive() && !p.isSpectator()
                && p.distanceToSqr(target) <= revealSqr).isEmpty();
        boolean seenByMob = !level.getEntitiesOfClass(Mob.class, target.getBoundingBox().inflate(reveal),
                m -> m.isAlive() && m.distanceToSqr(target) <= revealSqr).isEmpty();
        boolean seen = seenByPlayer || seenByMob;

        // shake off mobs that locked on up close but are now out of range
        for (Mob mob : level.getEntitiesOfClass(Mob.class, target.getBoundingBox().inflate(48.0),
                m -> m.getTarget() == target)) {
            if (mob.distanceToSqr(target) > revealSqr) {
                mob.setTarget(null);
            }
        }

        // the icon shows while cloaked so you know where you stand
        if (!seen) {
            target.addEffect(new MobEffectInstance(WitchModMobEffects.UNSEEN, 40, 0, true, false, true));
        } else {
            target.removeEffect(WitchModMobEffects.UNSEEN);
        }

        boolean prev = VISIBLE.getOrDefault(target.getUUID(), true);
        if (seen == prev) {
            return;
        }
        VISIBLE.put(target.getUUID(), seen);

        double x = target.getX();
        double y = target.getY() + target.getBbHeight() * 0.5;
        double z = target.getZ();
        if (seen) {
            level.sendParticles(BLACK, x, y, z, 14, 0.3, 0.45, 0.3, 0.0);
            level.playSound(null, target.blockPosition(), WitchModSounds.SPELL_FAIL.get(), SoundSource.PLAYERS, 0.36F, 1.6F);
        } else {
            level.sendParticles(BLACK, x, y, z, 10, 0.25, 0.4, 0.25, 0.0);
            level.playSound(null, target.blockPosition(), WitchModSounds.UNSEEN_CLOAK.get(), SoundSource.PLAYERS, 0.36F, 1.6F);
            markDiscoveredByVictim(target);
        }
    }

    @Override
    public void onTargeted(ServerPlayer self, LivingEntity by, LivingChangeTargetEvent event) {
        double reveal = Config.UNSEEN_REVEAL_DISTANCE.get();
        if (by.distanceToSqr(self) > reveal * reveal) {
            event.setCanceled(true);
        }
    }
}
