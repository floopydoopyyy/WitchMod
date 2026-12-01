package com.oliver.witchmod.data;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;

import com.oliver.witchmod.items.WitchModItems;

/**
 * the three coins' gamble. blessed = 1-3 blessings, cursed = 1-3 curses (rarely a "bad day" of 3 strong ones),
 * executioner's = 1-3 of whatever. on you when used, on the target at the table
 */
public final class CoinGamble {
    private CoinGamble() {}

    public enum Type { CURSED, BLESSED, EXECUTIONER }

    /** they land multiple effects so they're pricey */
    public static final int BASE_COST = 55;
    public static final int BAD_DAY_PERCENT = 5;
    public static final int BAD_DAY_MIN_POWER = 80;
    private static final int[] FEWER_WEIGHTS = {60, 30, 10};    // biased to fewer
    private static final int[] UNIFORM_WEIGHTS = {1, 1, 1};

    @Nullable
    public static Type typeOf(Item item) {
        if (item == WitchModItems.CURSED_COIN.get()) {
            return Type.CURSED;
        }
        if (item == WitchModItems.BLESSED_COIN.get()) {
            return Type.BLESSED;
        }
        if (item == WitchModItems.EXECUTIONERS_COIN.get()) {
            return Type.EXECUTIONER;
        }
        return null;
    }

    public static List<Holder.Reference<Effect>> roll(Type type, RandomSource rng) {
        boolean badDay = type == Type.CURSED && rng.nextInt(100) < BAD_DAY_PERCENT;
        List<Holder.Reference<Effect>> pool = poolFor(type, badDay);
        if (pool.isEmpty()) {
            return List.of();
        }
        int count = badDay ? 3 : pickCount(type, rng);
        return pickDistinct(pool, count, type, badDay, rng);
    }

    public static List<Holder.Reference<Effect>> gamble(ServerPlayer target, Type type, int durationTicks,
                                                        @Nullable ServerPlayer caster, RandomSource rng) {
        List<Holder.Reference<Effect>> chosen = roll(type, rng);
        for (Holder.Reference<Effect> effect : chosen) {
            EffectManager.apply(target, effect, durationTicks, caster);
        }
        return chosen;
    }

    public static boolean isBadDay(List<Holder.Reference<Effect>> rolled) {
        return rolled.size() == 3 && rolled.stream().allMatch(h -> h.value().category() == EffectCategory.CURSE
                && h.value().powerLevel() >= BAD_DAY_MIN_POWER);
    }

    private static List<Holder.Reference<Effect>> poolFor(Type type, boolean badDay) {
        List<Holder.Reference<Effect>> all = WitchModRegistries.EFFECT_REGISTRY.holders().toList();
        List<Holder.Reference<Effect>> pool = new ArrayList<>();
        for (Holder.Reference<Effect> h : all) {
            if (!com.oliver.witchmod.data.SpecialAttachments.inRandomPools(h.value())) {
                continue;  // internal stuff like infectious is never rolled
            }
            EffectCategory cat = h.value().category();
            boolean ok = switch (type) {
                case CURSED -> cat == EffectCategory.CURSE;
                case BLESSED -> cat == EffectCategory.BLESSING;
                case EXECUTIONER -> true;
            };
            if (ok) {
                pool.add(h);
            }
        }
        if (badDay) {
            List<Holder.Reference<Effect>> strong = pool.stream()
                    .filter(h -> h.value().powerLevel() >= BAD_DAY_MIN_POWER).toList();
            if (!strong.isEmpty()) {
                return new ArrayList<>(strong);
            }
            // no 80+ curses yet (placeholder powers), a bad day's just 3 random curses
        }
        return pool;
    }

    private static int pickCount(Type type, RandomSource rng) {
        int[] weights = type == Type.EXECUTIONER ? UNIFORM_WEIGHTS : FEWER_WEIGHTS;
        int total = weights[0] + weights[1] + weights[2];
        int r = rng.nextInt(total);
        if (r < weights[0]) {
            return 1;
        }
        return r < weights[0] + weights[1] ? 2 : 3;
    }

    private static List<Holder.Reference<Effect>> pickDistinct(List<Holder.Reference<Effect>> pool, int count,
                                                               Type type, boolean badDay, RandomSource rng) {
        List<Holder.Reference<Effect>> avail = new ArrayList<>(pool);
        List<Holder.Reference<Effect>> chosen = new ArrayList<>();
        boolean uniform = badDay || type == Type.EXECUTIONER;
        for (int i = 0; i < count && !avail.isEmpty(); i++) {
            double total = 0;
            double[] w = new double[avail.size()];
            for (int k = 0; k < avail.size(); k++) {
                w[k] = uniform ? 1.0 : Math.max(1, 101 - avail.get(k).value().powerLevel());
                total += w[k];
            }
            double r = rng.nextDouble() * total;
            int idx = 0;
            for (; idx < avail.size() - 1; idx++) {
                r -= w[idx];
                if (r <= 0) {
                    break;
                }
            }
            chosen.add(avail.remove(idx));
        }
        return chosen;
    }
}
