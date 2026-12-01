package com.oliver.witchmod.effects.blessings;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

/** you see in the dark and nothing dims your view. no fog, full bright, no blindness or darkness */
public final class BlessingNightowl extends Effect {
    public BlessingNightowl() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 21, () -> Items.GLOW_BERRIES);
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.NIGHTOWL_ACTIVE, 1);
        stripDarkening(target);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.NIGHTOWL_ACTIVE, -1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        // backstop if any slipped in, the applicable veto is the real guard
        if (target.hasEffect(MobEffects.BLINDNESS) || target.hasEffect(MobEffects.DARKNESS)) {
            stripDarkening(target);
        }
    }

    private static void stripDarkening(ServerPlayer target) {
        target.removeEffect(MobEffects.BLINDNESS);
        target.removeEffect(MobEffects.DARKNESS);
    }

    @Override
    public void onMobEffect(ServerPlayer self, MobEffectEvent.Applicable event) {
        var effect = event.getEffectInstance().getEffect();
        if (effect == MobEffects.BLINDNESS || effect == MobEffects.DARKNESS) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }
}
