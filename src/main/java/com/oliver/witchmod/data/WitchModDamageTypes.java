package com.oliver.witchmod.data;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.level.Level;

import com.oliver.witchmod.WitchMod;

/** our damage types. the actual entries are datapack json, this just holds the keys */
public final class WitchModDamageTypes {
    /** fatal on every difficulty, unlike vanilla starving */
    public static final ResourceKey<DamageType> DEHYDRATION = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "dehydration"));

    public static final ResourceKey<DamageType> SUNBURN = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "sunburn"));

    public static final ResourceKey<DamageType> CAVE_DREAD = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "cave_dread"));

    public static final ResourceKey<DamageType> SOUL_BOND = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "soul_bond"));

    public static final ResourceKey<DamageType> TRAIN = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "train"));

    public static final ResourceKey<DamageType> BOWLING = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "bowling"));

    public static final ResourceKey<DamageType> DREAM = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "dream"));

    /** bypasses invulnerability too, creative players die to it. it's not messing around */
    public static final ResourceKey<DamageType> THE_DWELLER = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "haunted"));

    public static final ResourceKey<DamageType> STOMP = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "stomp"));

    public static final ResourceKey<DamageType> RITUAL_BACKFIRE = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "ritual_backfire"));

    public static final ResourceKey<DamageType> PARADE = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "parade"));

    /** bypasses armour and scales with it, the more you wear the worse it is */
    public static final ResourceKey<DamageType> VOODOO = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "voodoo"));

    public static final ResourceKey<DamageType> GUARDIAN_ZAP = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "guardian_zap"));

    public static final ResourceKey<DamageType> HOLY = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "holy"));

    private WitchModDamageTypes() {}

    public static DamageSource holy(Level level, net.minecraft.world.entity.Entity thrower) {
        return level.damageSources().source(HOLY, thrower);
    }

    /** no direct entity = no knockback */
    public static DamageSource guardianZap(Level level, net.minecraft.world.entity.Entity owner) {
        return level.damageSources().source(GUARDIAN_ZAP, null, owner);
    }

    public static DamageSource voodoo(Level level, net.minecraft.world.entity.Entity caster) {
        return level.damageSources().source(VOODOO, caster);
    }

    public static DamageSource ritualBackfire(Level level) {
        return level.damageSources().source(RITUAL_BACKFIRE);
    }

    public static DamageSource parade(Level level) {
        return level.damageSources().source(PARADE);
    }

    public static DamageSource stomp(Level level, net.minecraft.world.entity.Entity giant) {
        return level.damageSources().source(STOMP, giant);
    }

    public static DamageSource theDweller(Level level) {
        return level.damageSources().source(THE_DWELLER);
    }

    public static DamageSource dream(Level level, net.minecraft.world.entity.Entity dream) {
        return level.damageSources().source(DREAM, dream);
    }

    public static DamageSource train(Level level) {
        return level.damageSources().source(TRAIN);
    }

    public static DamageSource bowling(Level level) {
        return level.damageSources().source(BOWLING);
    }

    public static final ResourceKey<DamageType> SHADOW = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "shadow"));

    public static DamageSource shadow(Level level) {
        return level.damageSources().source(SHADOW);
    }

    public static DamageSource dehydration(Level level) {
        return level.damageSources().source(DEHYDRATION);
    }

    public static DamageSource sunburn(Level level) {
        return level.damageSources().source(SUNBURN);
    }

    public static DamageSource caveDread(Level level) {
        return level.damageSources().source(CAVE_DREAD);
    }

    public static DamageSource soulBond(Level level, net.minecraft.world.entity.Entity caster) {
        return level.damageSources().source(SOUL_BOND, caster);
    }
}
