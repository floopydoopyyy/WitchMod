package com.oliver.witchmod.entities;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import com.oliver.witchmod.WitchMod;

/** entity registry. everything's misc so nothing ever spawns naturally */
public final class WitchModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, WitchMod.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<JarThrowEntity>> JAR_THROW =
            ENTITY_TYPES.register("jar_throw", () -> EntityType.Builder
                    .<JarThrowEntity>of(JarThrowEntity::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F)
                    .clientTrackingRange(4)
                    .updateInterval(10)
                    .build("jar_throw"));

    public static final DeferredHolder<EntityType<?>, EntityType<HolyHandGrenadeEntity>> HOLY_HAND_GRENADE =
            ENTITY_TYPES.register("holy_hand_grenade", () -> EntityType.Builder
                    .<HolyHandGrenadeEntity>of(HolyHandGrenadeEntity::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F)
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build("holy_hand_grenade"));

    public static final DeferredHolder<EntityType<?>, EntityType<TaxManEntity>> TAX_MAN =
            ENTITY_TYPES.register("tax_man", () -> EntityType.Builder
                    .of(TaxManEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.8F)
                    .clientTrackingRange(16)
                    .build("tax_man"));

    public static final DeferredHolder<EntityType<?>, EntityType<BodyguardEntity>> BODYGUARD =
            ENTITY_TYPES.register("bodyguard", () -> EntityType.Builder
                    .of(BodyguardEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.99F)
                    .clientTrackingRange(16)
                    .build("bodyguard"));

    public static final DeferredHolder<EntityType<?>, EntityType<SnailEntity>> SNAIL =
            ENTITY_TYPES.register("snail", () -> EntityType.Builder
                    .of(SnailEntity::new, MobCategory.MISC)
                    .sized(0.5F, 0.4F)
                    .clientTrackingRange(10)
                    .build("snail"));

    public static final DeferredHolder<EntityType<?>, EntityType<SpaghettiManEntity>> SPAGHETTI_MAN =
            ENTITY_TYPES.register("spaghetti_man", () -> EntityType.Builder
                    .of(SpaghettiManEntity::new, MobCategory.MISC)
                    .sized(0.6F, 2.5F)
                    .clientTrackingRange(12)
                    .build("spaghetti_man"));

    public static final DeferredHolder<EntityType<?>, EntityType<DreamEntity>> DREAM =
            ENTITY_TYPES.register("dream", () -> EntityType.Builder
                    .of(DreamEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.8F)
                    .clientTrackingRange(16)
                    .build("dream"));

    public static final DeferredHolder<EntityType<?>, EntityType<CloneEntity>> CLONE =
            ENTITY_TYPES.register("clone", () -> EntityType.Builder
                    .of(CloneEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.8F)
                    .clientTrackingRange(16)
                    .build("clone"));

    public static final DeferredHolder<EntityType<?>, EntityType<ExplosiveEggEntity>> EXPLOSIVE_EGG =
            ENTITY_TYPES.register("explosive_egg", () -> EntityType.Builder
                    .<ExplosiveEggEntity>of(ExplosiveEggEntity::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F)
                    .clientTrackingRange(4)
                    .updateInterval(10)
                    .build("explosive_egg"));

    public static final DeferredHolder<EntityType<?>, EntityType<ShadowEntity>> SHADOW =
            ENTITY_TYPES.register("shadow", () -> EntityType.Builder
                    .of(ShadowEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.8F)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("shadow"));

    public static final DeferredHolder<EntityType<?>, EntityType<WatcherEyesEntity>> WATCHER_EYES =
            ENTITY_TYPES.register("watcher_eyes", () -> EntityType.Builder
                    .of(WatcherEyesEntity::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F)
                    .clientTrackingRange(12)
                    .build("watcher_eyes"));

    private WitchModEntities() {}

    public static void register(IEventBus modEventBus) {
        ENTITY_TYPES.register(modEventBus);
    }
}
