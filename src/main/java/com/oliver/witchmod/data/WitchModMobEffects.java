package com.oliver.witchmod.data;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import com.oliver.witchmod.WitchMod;

/**
 * the wrapper status effects (cursed/blessed and some markers). they do nothing, they're just for show,
 * statuseffectsync keeps them matched
 */
public final class WitchModMobEffects {
    public static final DeferredRegister<MobEffect> MOB_EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, WitchMod.MODID);

    public static final DeferredHolder<MobEffect, MobEffect> CURSED =
            MOB_EFFECTS.register("cursed", () -> new SimpleMobEffect(MobEffectCategory.HARMFUL, 0x8B00FF));
    public static final DeferredHolder<MobEffect, MobEffect> BLESSED =
            MOB_EFFECTS.register("blessed", () -> new SimpleMobEffect(MobEffectCategory.BENEFICIAL, 0xFFD700));

    public static final DeferredHolder<MobEffect, MobEffect> DEHYDRATION =
            MOB_EFFECTS.register("dehydration", () -> new SimpleMobEffect(MobEffectCategory.HARMFUL, 0x4A90C2));

    public static final DeferredHolder<MobEffect, MobEffect> SOUL_BOUND =
            MOB_EFFECTS.register("soul_bound", () -> new SimpleMobEffect(MobEffectCategory.NEUTRAL, 0xFFC83C));

    public static final DeferredHolder<MobEffect, MobEffect> PROTECTED =
            MOB_EFFECTS.register("protected", () -> new SimpleMobEffect(MobEffectCategory.BENEFICIAL, 0x9B59D0));

    public static final DeferredHolder<MobEffect, MobEffect> UNSEEN =
            MOB_EFFECTS.register("unseen", () -> new SimpleMobEffect(MobEffectCategory.BENEFICIAL, 0x37374F));

    public static final DeferredHolder<MobEffect, MobEffect> ALLERGIC_REACTION =
            MOB_EFFECTS.register("allergic_reaction", com.oliver.witchmod.effects.curses.AllergicReaction::new);

    private WitchModMobEffects() {}

    public static void register(IEventBus modEventBus) {
        MOB_EFFECTS.register(modEventBus);
    }

    /** mobeffect's ctor is protected */
    private static final class SimpleMobEffect extends MobEffect {
        SimpleMobEffect(MobEffectCategory category, int color) {
            super(category, color);
        }
    }
}
