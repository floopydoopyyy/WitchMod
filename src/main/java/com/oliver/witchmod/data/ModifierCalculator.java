package com.oliver.witchmod.data;

import org.jetbrains.annotations.Nullable;

import com.oliver.witchmod.Config;

/** the success/backfire maths in one place, so the table's preview and the actual cast always agree */
public final class ModifierCalculator {
    private ModifierCalculator() {}

    public static int applyCost(int baseCost, @Nullable Modifier modifier) {
        double delta = modifier == null ? 0.0 : modifier.costDeltaPercent() / 100.0;
        return Math.max(0, (int) Math.round(baseCost * (1 + delta) * Config.globalCostMultiplier()));
    }

    public static int applyDuration(int baseDurationTicks, @Nullable Modifier modifier,
                                    net.minecraft.util.RandomSource rng) {
        if (modifier == null) {
            return baseDurationTicks;
        }
        // compass and clock override the whole duration, everything else is a % plus any flat bonus
        if (modifier.fixedDurationTicks().isPresent()) {
            return modifier.fixedDurationTicks().getAsInt();
        }
        int scaled = Math.round(baseDurationTicks * (1 + modifier.durationDeltaPercent() / 100F));
        return scaled + modifier.flatDurationBonusTicks(rng);
    }

    public static float baseSuccessChance(int essenceSpent, int baseCost) {
        float ratio = baseCost <= 0 ? 1F : (float) essenceSpent / baseCost;
        // paying full guarantees success if the config wants it
        if (Config.guaranteedIfFullyPaid() && ratio >= 1.0F) {
            return 1.0F;
        }
        float floor = Config.SUCCESS_FLOOR_PERCENT.get() / 100F;
        float span = Config.SUCCESS_SPAN_PERCENT.get() / 100F;
        return Math.min(successCap(), floor + span * ratio);
    }

    public static float applySuccessChance(float baseSuccessChance, @Nullable Modifier modifier) {
        if (modifier == null) {
            return baseSuccessChance;
        }
        float withDelta = baseSuccessChance + modifier.successDeltaPercent() / 100F;
        float cap = modifier.successCapPercent().isPresent() ? modifier.successCapPercent().getAsInt() / 100F : successCap();
        return Math.min(cap, withDelta);
    }

    public static float baseBackfireChance(int essenceSpent, int baseCost) {
        float ratio = baseCost <= 0 ? 1F : (float) essenceSpent / baseCost;
        float start = Config.BACKFIRE_START_PERCENT.get() / 100F;
        return Math.max(0F, start - ratio * start);
    }

    private static float successCap() {
        return Config.SUCCESS_CAP_PERCENT.get() / 100F;
    }

    public static float applyBackfireChance(float baseBackfireChance, @Nullable Modifier modifier) {
        if (modifier == null) {
            return baseBackfireChance;
        }
        if (modifier.forcesBackfireZero()) {
            return 0F;
        }
        return Math.max(0F, baseBackfireChance + modifier.backfireDeltaPercent() / 100F);
    }

    /** tier clamp, keyed off raw cost since there's no real tier stat (placeholder) */
    public static float applyTierBackfire(float backfireChance, int rawBaseCost) {
        if (rawBaseCost <= Config.BACKFIRE_LOW_TIER_COST.get()) {
            return 0F;
        }
        if (rawBaseCost >= Config.BACKFIRE_HIGH_TIER_COST.get()) {
            return Math.max(Config.BACKFIRE_HIGH_TIER_FLOOR_PERCENT.get() / 100F, backfireChance);
        }
        return backfireChance;
    }
}
