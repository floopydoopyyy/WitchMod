package com.oliver.witchmod.items;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.oliver.witchmod.data.CapturedEffect;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.WitchModDataComponents;
import com.oliver.witchmod.data.WitchModRegistries;

/** the jar logic every jar shares. the variant comes from what's in it, max 3 */
public final class JarContents {
    public static final int MAX = 3;

    public static final int CURSED = 0, BLESSED = 1, MIXED = 2;

    private JarContents() {}

    public static List<CapturedEffect> contents(ItemStack jar) {
        return jar.getOrDefault(WitchModDataComponents.CAPTURED_EFFECTS, List.of());
    }

    public static boolean isFull(ItemStack jar) {
        return contents(jar).size() >= MAX;
    }

    public static ItemStack stackFor(List<CapturedEffect> list, int count) {
        ItemStack stack = new ItemStack(itemFor(list), Math.max(1, count));
        stack.set(WitchModDataComponents.CAPTURED_EFFECTS, List.copyOf(list));
        return stack;
    }

    public static ItemStack withAdded(ItemStack jar, ResourceLocation effectId, int remainingTicks) {
        List<CapturedEffect> list = new ArrayList<>(contents(jar));
        list.add(new CapturedEffect(effectId, remainingTicks));
        return stackFor(list, jar.getCount());
    }

    public static Item itemFor(List<CapturedEffect> list) {
        boolean curse = false;
        boolean bless = false;
        for (CapturedEffect e : list) {
            EffectCategory cat = categoryOf(e.effectId());
            if (cat == EffectCategory.CURSE) {
                curse = true;
            } else if (cat == EffectCategory.BLESSING) {
                bless = true;
            }
        }
        if (curse && bless) {
            return WitchModItems.MIXED_JAR.get();
        }
        if (bless) {
            return WitchModItems.BLESSED_JAR.get();
        }
        if (curse) {
            return WitchModItems.CURSED_JAR.get();
        }
        return WitchModItems.JAR.get();
    }

    public static int kind(List<CapturedEffect> list) {
        boolean curse = false;
        boolean bless = false;
        for (CapturedEffect e : list) {
            EffectCategory cat = categoryOf(e.effectId());
            if (cat == EffectCategory.CURSE) {
                curse = true;
            } else if (cat == EffectCategory.BLESSING) {
                bless = true;
            }
        }
        if (curse && bless) {
            return MIXED;
        }
        return bless ? BLESSED : CURSED;
    }

    public static EffectCategory categoryOf(ResourceLocation effectId) {
        return WitchModRegistries.EFFECT_REGISTRY.getOptional(effectId).map(Effect::category).orElse(null);
    }
}
