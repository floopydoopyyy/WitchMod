package com.oliver.witchmod.data;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

import java.util.List;

import com.mojang.serialization.Codec;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import com.oliver.witchmod.WitchMod;

/**
 * every per-player attachment. active effects, discovery, and loads of synced flags the client reads to draw stuff.
 * lots are synced to trackers, not just the owner, so other people's fx work. effect state copies on death since
 * effects dont expire on death
 */
public final class WitchModAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, WitchMod.MODID);

    public static final Supplier<AttachmentType<ActiveEffects>> ACTIVE_EFFECTS = ATTACHMENT_TYPES.register("active_effects",
            () -> AttachmentType.builder(ActiveEffects::empty)
                    .serialize(ActiveEffects.CODEC)
                    .copyOnDeath()
                    .build());

    private static final Codec<Set<ResourceLocation>> RESOURCE_LOCATION_SET_CODEC =
            ResourceLocation.CODEC.listOf().xmap(HashSet::new, ArrayList::new);

    public static final Supplier<AttachmentType<Set<ResourceLocation>>> SPECIAL_ATTEMPTS = ATTACHMENT_TYPES.register("special_attempts",
            () -> AttachmentType.builder((Supplier<Set<ResourceLocation>>) HashSet::new)
                    .serialize(RESOURCE_LOCATION_SET_CODEC)
                    .copyOnDeath()
                    .build());

    /** puppeteer: possessed entity type id, "" = none. synced so everyone draws you as it */
    public static final Supplier<AttachmentType<String>> PUPPET_TYPE = ATTACHMENT_TYPES.register("puppet_type",
            () -> AttachmentType.builder(() -> "").serialize(Codec.STRING).sync(ByteBufCodecs.STRING_UTF8).build());
    /** puppeteer: on the frozen mob, its own noai / invulnerable flags to give back */
    public static final Supplier<AttachmentType<Integer>> PUPPET_FROZEN = ATTACHMENT_TYPES.register("puppet_frozen",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).build());
    /** puppeteer: saved so a crash cant leave a survival player with a bat's flight */
    public static final Supplier<AttachmentType<Boolean>> PUPPET_GRANTED_FLIGHT = ATTACHMENT_TYPES.register("puppet_granted_flight",
            () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL).build());
    /** puppeteer: the possessed mob's saved data, it's restored from this */
    public static final Supplier<AttachmentType<net.minecraft.nbt.CompoundTag>> PUPPET_DATA = ATTACHMENT_TYPES.register("puppet_data",
            () -> AttachmentType.builder(() -> new net.minecraft.nbt.CompoundTag()).serialize(net.minecraft.nbt.CompoundTag.CODEC)
                    // synced so clients draw the puppet exactly how the mob looked
                    .sync(ByteBufCodecs.COMPOUND_TAG).build());
    public static final Supplier<AttachmentType<Long>> PUPPET_COOLDOWN_END = ATTACHMENT_TYPES.register("puppet_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());
    /** puppeteer: your stashed inventory while possessing */
    public static final Supplier<AttachmentType<net.minecraft.nbt.CompoundTag>> PUPPET_INVENTORY = ATTACHMENT_TYPES.register("puppet_inventory",
            () -> AttachmentType.builder(() -> new net.minecraft.nbt.CompoundTag()).serialize(net.minecraft.nbt.CompoundTag.CODEC).build());
    public static final Supplier<AttachmentType<Float>> PUPPET_HEALTH = ATTACHMENT_TYPES.register("puppet_health",
            () -> AttachmentType.builder(() -> 0.0F).sync(ByteBufCodecs.FLOAT).build());
    public static final Supplier<AttachmentType<Float>> PUPPET_MAX_HEALTH = ATTACHMENT_TYPES.register("puppet_max_health",
            () -> AttachmentType.builder(() -> 0.0F).sync(ByteBufCodecs.FLOAT).build());
    /** puppeteer: bumped every move so clients play the animation */
    public static final Supplier<AttachmentType<Integer>> PUPPET_ACTION_COUNT = ATTACHMENT_TYPES.register("puppet_action_count",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());
    /** puppeteer: ticks right click's been held for a held move */
    public static final Supplier<AttachmentType<Integer>> PUPPET_FUSE = ATTACHMENT_TYPES.register("puppet_fuse",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());
    public static final Supplier<AttachmentType<Boolean>> PUPPET_CHARGED = ATTACHMENT_TYPES.register("puppet_charged",
            () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());
    public static final Supplier<AttachmentType<Long>> PUPPET_BINDING_END = ATTACHMENT_TYPES.register("puppet_binding_end",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());
    public static final Supplier<AttachmentType<Long>> PUPPET_ACTION2_READY = ATTACHMENT_TYPES.register("puppet_action2_ready",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());
    /** puppeteer (phantom): hasnt slept for three nights */
    public static final Supplier<AttachmentType<Boolean>> PUPPET_INSOMNIAC = ATTACHMENT_TYPES.register("puppet_insomniac",
            () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());
    /** puppeteer: who your mark's on (entity id, or -1) */
    public static final Supplier<AttachmentType<Integer>> PUPPET_MARK = ATTACHMENT_TYPES.register("puppet_mark",
            () -> AttachmentType.builder(() -> -1).sync(ByteBufCodecs.VAR_INT).build());
    public static final Supplier<AttachmentType<Long>> PUPPET_ACTION3_READY = ATTACHMENT_TYPES.register("puppet_action3_ready",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());
    public static final Supplier<AttachmentType<Long>> PUPPET_ACTION_READY = ATTACHMENT_TYPES.register("puppet_action_ready",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());
    /** puppeteer (silverfish): hidden in a stone block */
    public static final Supplier<AttachmentType<Boolean>> PUPPET_HIDDEN = ATTACHMENT_TYPES.register("puppet_hidden",
            () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());
    /** puppeteer (wandering trader): drank invisibility, not drawn at all */
    public static final Supplier<AttachmentType<Boolean>> PUPPET_STEALTH = ATTACHMENT_TYPES.register("puppet_stealth",
            () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());
    /** puppeteer (enderman): when the rage ends, 0 = calm */
    public static final Supplier<AttachmentType<Long>> PUPPET_RAGE_END = ATTACHMENT_TYPES.register("puppet_rage_end",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());
    /** puppeteer (goat): ram power 0-100 */
    public static final Supplier<AttachmentType<Integer>> PUPPET_DASH_POWER = ATTACHMENT_TYPES.register("puppet_dash_power",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());
    public static final Supplier<AttachmentType<Integer>> PUPPET_TP_CHARGES = ATTACHMENT_TYPES.register("puppet_tp_charges",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());
    /** puppeteer (warden): one-off model animations as a counter, (sequence << 8) | vanilla event id */
    public static final Supplier<AttachmentType<Integer>> PUPPET_WARDEN_FX = ATTACHMENT_TYPES.register("puppet_warden_fx",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());
    /** puppeteer (warden): agitation 0-150, vanilla's anger scale. drives the heartbeat */
    public static final Supplier<AttachmentType<Integer>> PUPPET_WARDEN_ANGER = ATTACHMENT_TYPES.register("puppet_warden_anger",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());
    /** puppeteer (endermite): burrowing through blocks */
    public static final Supplier<AttachmentType<Boolean>> PUPPET_BURROWED = ATTACHMENT_TYPES.register("puppet_burrowed",
            () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());
    /** puppeteer (hoglin/zoglin): when the lunge started */
    public static final Supplier<AttachmentType<Long>> PUPPET_LUNGE_START = ATTACHMENT_TYPES.register("puppet_lunge_start",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());
    /** puppeteer (evoker): spell belt, 0 fangs ring, 1 line, 2 vexes */
    public static final Supplier<AttachmentType<Integer>> PUPPET_SPELL_SELECT = ATTACHMENT_TYPES.register("puppet_spell_select",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());
    /** puppeteer: blessing's on, synced for the hud's possess prompt */
    public static final Supplier<AttachmentType<Boolean>> PUPPETEER_ACTIVE = ATTACHMENT_TYPES.register("puppeteer_active",
            () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());

    public static final Supplier<AttachmentType<RouletteState>> ROULETTE_CURSES = ATTACHMENT_TYPES.register("roulette_curses",
            () -> AttachmentType.builder(() -> RouletteState.EMPTY).serialize(RouletteState.CODEC).build());
    public static final Supplier<AttachmentType<RouletteState>> ROULETTE_BLESSINGS = ATTACHMENT_TYPES.register("roulette_blessings",
            () -> AttachmentType.builder(() -> RouletteState.EMPTY).serialize(RouletteState.CODEC).build());

    public static final Supplier<AttachmentType<Set<ResourceLocation>>> DISCOVERED_EFFECTS = ATTACHMENT_TYPES.register("discovered_effects",
            () -> AttachmentType.builder((Supplier<Set<ResourceLocation>>) HashSet::new)
                    .serialize(RESOURCE_LOCATION_SET_CODEC)
                    // synced so the compendium knows what's discovered
                    .sync(ByteBufCodecs.collection((java.util.function.IntFunction<Set<ResourceLocation>>) HashSet::new,
                            ResourceLocation.STREAM_CODEC))
                    .copyOnDeath()
                    .build());

    public static final Supplier<AttachmentType<Set<ResourceLocation>>> DISCOVERED_MODIFIERS = ATTACHMENT_TYPES.register("discovered_modifiers",
            () -> AttachmentType.builder((Supplier<Set<ResourceLocation>>) HashSet::new)
                    .serialize(RESOURCE_LOCATION_SET_CODEC)
                    .sync(ByteBufCodecs.collection((java.util.function.IntFunction<Set<ResourceLocation>>) HashSet::new,
                            ResourceLocation.STREAM_CODEC))
                    .copyOnDeath()
                    .build());

    /** recovery compass casts, these dont persist past death */
    public static final Supplier<AttachmentType<Set<ResourceLocation>>> NON_PERSISTENT_EFFECTS = ATTACHMENT_TYPES.register("non_persistent_effects",
            () -> AttachmentType.builder((Supplier<Set<ResourceLocation>>) HashSet::new)
                    .serialize(RESOURCE_LOCATION_SET_CODEC)
                    .build());

    public static final Supplier<AttachmentType<Long>> FIRST_SEEN_TICK = ATTACHMENT_TYPES.register("first_seen_tick",
            () -> AttachmentType.builder(() -> -1L)
                    .serialize(Codec.LONG)
                    .copyOnDeath()
                    .build());

    /** 1 once the starter discoveries were handed out */
    public static final Supplier<AttachmentType<Integer>> STARTER_DISCOVERY_DONE = ATTACHMENT_TYPES.register("starter_discovery_done",
            () -> AttachmentType.builder(() -> 0)
                    .serialize(Codec.INT)
                    .copyOnDeath()
                    .build());

    /** -1 = curse off, otherwise thirst points */
    public static final Supplier<AttachmentType<Integer>> THIRST = ATTACHMENT_TYPES.register("thirst",
            () -> AttachmentType.builder(() -> -1)
                    .serialize(Codec.INT)
                    .sync(ByteBufCodecs.VAR_INT)
                    .build());

    public static final Supplier<AttachmentType<Integer>> GUARDIAN_GIFT_USED = ATTACHMENT_TYPES.register("guardian_gift_used",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).build());

    /** guardian angel marker on the allay: 0 = not a guardian, else mode + 1 */
    public static final Supplier<AttachmentType<Integer>> GUARDIAN_RENDER = ATTACHMENT_TYPES.register("guardian_render",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());

    /** gluttony's second stomach, -1 = off */
    public static final Supplier<AttachmentType<Integer>> GLUTTONY_HUNGER = ATTACHMENT_TYPES.register("gluttony_hunger",
            () -> AttachmentType.builder(() -> -1)
                    .serialize(Codec.INT)
                    .sync(ByteBufCodecs.VAR_INT)
                    .build());

    /** loading screen: a fresh nonzero value each time a door pranks you, 0 when done */
    public static final Supplier<AttachmentType<Long>> LOADING_SCREEN_SESSION = ATTACHMENT_TYPES.register("loading_screen_session",
            () -> AttachmentType.builder(() -> 0L)
                    .serialize(Codec.LONG)
                    .sync(ByteBufCodecs.VAR_LONG)
                    .build());

    public static final Supplier<AttachmentType<Integer>> CHAT_OVERLAY = ATTACHMENT_TYPES.register("chat_overlay",
            () -> AttachmentType.builder(() -> -1)
                    .serialize(Codec.INT)
                    .sync(ByteBufCodecs.VAR_INT)
                    .copyOnDeath()
                    .build());

    public static final Supplier<AttachmentType<Integer>> CHAT_SUBS = ATTACHMENT_TYPES.register("chat_subs",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).copyOnDeath().build());

    public static final Supplier<AttachmentType<Integer>> CHAT_HYPE = ATTACHMENT_TYPES.register("chat_hype",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<List<ItemStack>>> ORGANISED_ITEMS = ATTACHMENT_TYPES.register("organised_items",
            () -> AttachmentType.<List<ItemStack>>builder(() -> List.of())
                    .serialize(ItemStack.OPTIONAL_CODEC.listOf())
                    .copyOnDeath()
                    .build());

    // client flags from here: -1 off, 1 on, unless it says otherwise
    public static final Supplier<AttachmentType<Integer>> MOONWALKER_ACTIVE = ATTACHMENT_TYPES.register("moonwalker_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> BUILDER_ACTIVE = ATTACHMENT_TYPES.register("builder_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> BERSERKER_ACTIVE = ATTACHMENT_TYPES.register("berserker_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> OCEANS_ACTIVE = ATTACHMENT_TYPES.register("oceans_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> NINJA_ACTIVE = ATTACHMENT_TYPES.register("ninja_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    /** prop hunt: blockstate id you're disguised as, -1 = none */
    public static final Supplier<AttachmentType<Integer>> PROPHUNT_BLOCK = ATTACHMENT_TYPES.register("prophunt_block",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    /** prop hunt: the cell the disguise is anchored to while crouched */
    public static final Supplier<AttachmentType<Long>> PROPHUNT_ANCHOR = ATTACHMENT_TYPES.register("prophunt_anchor",
            () -> AttachmentType.builder(() -> Long.MIN_VALUE).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Integer>> SPIDER_ACTIVE = ATTACHMENT_TYPES.register("spider_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> FORGIVENESS_ACTIVE = ATTACHMENT_TYPES.register("forgiveness_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> SPEED_ACTIVE = ATTACHMENT_TYPES.register("speed_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> SPEED_DEMON_ACTIVE = ATTACHMENT_TYPES.register("speed_demon_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> CARELESSNESS_ACTIVE = ATTACHMENT_TYPES.register("carelessness_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Long>> NARCOLEPSY_SLEEP_END = ATTACHMENT_TYPES.register("narcolepsy_sleep_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    /** narcolepsy depth: low digit = tier, +10 = debug third person */
    public static final Supplier<AttachmentType<Integer>> NARCOLEPSY_DEPTH = ATTACHMENT_TYPES.register("narcolepsy_depth",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());

    /** dweller: -1 off, else the dread stage 0..3 */
    public static final Supplier<AttachmentType<Integer>> DWELLER_ACTIVE = ATTACHMENT_TYPES.register("dweller_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    /** dweller: dread 0..1 for the client */
    public static final Supplier<AttachmentType<Float>> DWELLER_DREAD = ATTACHMENT_TYPES.register("dweller_dread",
            () -> AttachmentType.builder(() -> 0.0F).sync(ByteBufCodecs.FLOAT).build());

    /** dweller: raw dread, saved so relogging doesnt reset it */
    public static final Supplier<AttachmentType<Double>> DWELLER_ANGER = ATTACHMENT_TYPES.register("dweller_anger",
            () -> AttachmentType.builder(() -> -1.0)
                    .serialize(Codec.DOUBLE)
                    .copyOnDeath()
                    .build());

    public static final Supplier<AttachmentType<Long>> DWELLER_FLICKER = ATTACHMENT_TYPES.register("dweller_flicker",
            () -> AttachmentType.builder(() -> Long.MIN_VALUE).sync(ByteBufCodecs.VAR_LONG).build());

    /** dweller mimic: 0 = none, else a session seed */
    public static final Supplier<AttachmentType<Long>> DWELLER_MIMIC = ATTACHMENT_TYPES.register("dweller_mimic",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Integer>> DWELLER_BREATHING = ATTACHMENT_TYPES.register("dweller_breathing",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> GLADIATOR_ACTIVE = ATTACHMENT_TYPES.register("gladiator_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Long>> GLADIATOR_PARRY_END = ATTACHMENT_TYPES.register("gladiator_parry_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> GLADIATOR_COOLDOWN_END = ATTACHMENT_TYPES.register("gladiator_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> GLADIATOR_LOCK_END = ATTACHMENT_TYPES.register("gladiator_lock_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> GLADIATOR_WEAPON_READY = ATTACHMENT_TYPES.register("gladiator_weapon_ready",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());
    public static final Supplier<AttachmentType<Integer>> WONKY_ACTIVE = ATTACHMENT_TYPES.register("wonky_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> LEFT_HANDED_ACTIVE = ATTACHMENT_TYPES.register("left_handed_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());
    public static final Supplier<AttachmentType<Integer>> ICE_SKATES_ACTIVE = ATTACHMENT_TYPES.register("ice_skates_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());
    public static final Supplier<AttachmentType<Integer>> VERTIGO_ACTIVE = ATTACHMENT_TYPES.register("vertigo_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());
    public static final Supplier<AttachmentType<Integer>> CHANNELS_ACTIVE = ATTACHMENT_TYPES.register("channels_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());
    public static final Supplier<AttachmentType<Long>> HICCUPS_FREEZE_END = ATTACHMENT_TYPES.register("hiccups_freeze_end",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());
    public static final Supplier<AttachmentType<Integer>> SPOTLIGHT_ACTIVE = ATTACHMENT_TYPES.register("spotlight_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());
    public static final Supplier<AttachmentType<Integer>> NARRATOR_ACTIVE = ATTACHMENT_TYPES.register("narrator_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> SIREN_PULL_ACTIVE = ATTACHMENT_TYPES.register("siren_pull_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());
    public static final Supplier<AttachmentType<Float>> SIREN_PULL_YAW = ATTACHMENT_TYPES.register("siren_pull_yaw",
            () -> AttachmentType.builder(() -> 0.0F).serialize(Codec.FLOAT).sync(ByteBufCodecs.FLOAT).build());
    public static final Supplier<AttachmentType<Float>> SIREN_SHADER = ATTACHMENT_TYPES.register("siren_shader",
            () -> AttachmentType.builder(() -> 0.0F).serialize(Codec.FLOAT).sync(ByteBufCodecs.FLOAT).build());

    // stick drift: mode and direction are rolled once and never change, sticks dont fix themselves
    /** -1 off, 0 camera, 1 movement */
    public static final Supplier<AttachmentType<Integer>> STICK_DRIFT_MODE = ATTACHMENT_TYPES.register("stick_drift_mode",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());
    /** radians */
    public static final Supplier<AttachmentType<Float>> STICK_DRIFT_ANGLE = ATTACHMENT_TYPES.register("stick_drift_angle",
            () -> AttachmentType.builder(() -> 0.0F).serialize(Codec.FLOAT).sync(ByteBufCodecs.FLOAT).build());
    public static final Supplier<AttachmentType<Float>> STICK_DRIFT_INTENSITY = ATTACHMENT_TYPES.register("stick_drift_intensity",
            () -> AttachmentType.builder(() -> 0.0F).serialize(Codec.FLOAT).sync(ByteBufCodecs.FLOAT).build());
    public static final Supplier<AttachmentType<Long>> STICK_DRIFT_END = ATTACHMENT_TYPES.register("stick_drift_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());
    public static final Supplier<AttachmentType<Integer>> SCREENSAVER_ACTIVE = ATTACHMENT_TYPES.register("screensaver_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());
    public static final Supplier<AttachmentType<Integer>> MINOR_INCONVENIENCE_ACTIVE = ATTACHMENT_TYPES.register("minor_inconvenience_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Long>> PACING_END_TICK = ATTACHMENT_TYPES.register("pacing_end_tick",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Integer>> PACING_FOCUS_ID = ATTACHMENT_TYPES.register("pacing_focus_id",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Long>> PACING_CHARGE_START = ATTACHMENT_TYPES.register("pacing_charge_start",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).build());

    public static final Supplier<AttachmentType<Integer>> ALLERGIC_DIET = ATTACHMENT_TYPES.register("allergic_diet",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).build());

    public static final Supplier<AttachmentType<Integer>> ALLERGY_TIER = ATTACHMENT_TYPES.register("allergy_tier",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Long>> BACKSEAT_EPISODE_END = ATTACHMENT_TYPES.register("backseat_episode_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> BACKSEAT_NEXT_ALLOWED = ATTACHMENT_TYPES.register("backseat_next_allowed",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).build());

    /** synced because a ridden mount takes client steering */
    public static final Supplier<AttachmentType<Float>> BACKSEAT_DRIVE_YAW = ATTACHMENT_TYPES.register("backseat_drive_yaw",
            () -> AttachmentType.builder(() -> 0.0F).serialize(Codec.FLOAT).sync(ByteBufCodecs.FLOAT).build());

    public static final Supplier<AttachmentType<Integer>> BAD_SWIMMER_ACTIVE = ATTACHMENT_TYPES.register("bad_swimmer_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    /** violence: only the impulsive urges ramp off this */
    public static final Supplier<AttachmentType<Long>> VIOLENCE_LAST_SWING = ATTACHMENT_TYPES.register("violence_last_swing",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).build());

    /** butterfingers: one shared cooldown on purpose */
    public static final Supplier<AttachmentType<Long>> BUTTERFINGERS_NEXT_ALLOWED = ATTACHMENT_TYPES.register("butterfingers_next_allowed",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).build());

    public static final Supplier<AttachmentType<Long>> FLAT_FOOTED_SHAKE_END = ATTACHMENT_TYPES.register("flat_footed_shake_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> AMETHYST_BELL_SHAKE_END = ATTACHMENT_TYPES.register("amethyst_bell_shake_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    /** vanilla has no screen shake so these jolt ticks all feed ours */
    public static final Supplier<AttachmentType<Long>> BRUTE_SHAKE_END = ATTACHMENT_TYPES.register("brute_shake_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> THICK_SKINNED_SHAKE_END = ATTACHMENT_TYPES.register("thick_skinned_shake_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> VOODOO_SHAKE_END = ATTACHMENT_TYPES.register("voodoo_shake_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> HEAVYWEIGHT_SHAKE_END = ATTACHMENT_TYPES.register("heavyweight_shake_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> DWELLER_SHAKE_END = ATTACHMENT_TYPES.register("dweller_shake_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> DWELLER_FLASH_END = ATTACHMENT_TYPES.register("dweller_flash_end",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> GLADIATOR_SHAKE_END = ATTACHMENT_TYPES.register("gladiator_shake_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());
    public static final Supplier<AttachmentType<Double>> GLADIATOR_SHAKE_STRENGTH = ATTACHMENT_TYPES.register("gladiator_shake_strength",
            () -> AttachmentType.builder(() -> 0.0).serialize(Codec.DOUBLE).sync(ByteBufCodecs.DOUBLE).build());

    public static final Supplier<AttachmentType<Integer>> STICKY_ACTIVE = ATTACHMENT_TYPES.register("sticky_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    /** ugly: -1 off, else a random roll picked when it lands */
    public static final Supplier<AttachmentType<Integer>> UGLY_SKIN = ATTACHMENT_TYPES.register("ugly_skin",
            () -> AttachmentType.builder(() -> -1)
                    .serialize(Codec.INT)
                    .sync(ByteBufCodecs.VAR_INT)
                    .copyOnDeath()
                    .build());

    public static final Supplier<AttachmentType<Integer>> SOCIAL_OUTCAST_ACTIVE = ATTACHMENT_TYPES.register("social_outcast_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> TRUMPET_ACTIVE = ATTACHMENT_TYPES.register("trumpet_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    /** social outcast: ids revealed because they hurt you recently */
    public static final Supplier<AttachmentType<List<Integer>>> SOCIAL_OUTCAST_REVEALED = ATTACHMENT_TYPES.register("social_outcast_revealed",
            // zero-arg lambda not list::of, the method ref's ambiguous
            () -> AttachmentType.<List<Integer>>builder(() -> List.of())
                    .serialize(Codec.INT.listOf())
                    .sync(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()))
                    .build());

    public static final Supplier<AttachmentType<Integer>> HEAVY_ACTIVE = ATTACHMENT_TYPES.register("heavy_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    /** delusions: 0 = off (client clears its fakes), else the signal */
    public static final Supplier<AttachmentType<Long>> DELUSIONS_SIGNAL = ATTACHMENT_TYPES.register("delusions_signal",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> IMMORTALITY_RECOVERY_START = ATTACHMENT_TYPES.register("immortality_recovery_start",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());
    public static final Supplier<AttachmentType<Long>> IMMORTALITY_RECOVERY_END = ATTACHMENT_TYPES.register("immortality_recovery_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Integer>> IMMORTALITY_USES = ATTACHMENT_TYPES.register("immortality_uses",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).copyOnDeath().build());

    public static final Supplier<AttachmentType<Integer>> LAST_STAND_USES = ATTACHMENT_TYPES.register("last_stand_uses",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).copyOnDeath().build());
    public static final Supplier<AttachmentType<Long>> LAST_STAND_COOLDOWN_END = ATTACHMENT_TYPES.register("last_stand_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build());

    /** on the item entities an immortality rebuild drops: owner uuid so only they can grab them */
    public static final Supplier<AttachmentType<String>> IMMORTALITY_DROP_OWNER = ATTACHMENT_TYPES.register("immortality_drop_owner",
            () -> AttachmentType.builder(() -> "").serialize(Codec.STRING).build());

    /** hawk guy: on the projectile, the target the shooter was looking at */
    public static final Supplier<AttachmentType<Integer>> HAWKGUY_TARGET = ATTACHMENT_TYPES.register("hawkguy_target",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).build());

    public static final Supplier<AttachmentType<Integer>> DEXTEROUS_ACTIVE = ATTACHMENT_TYPES.register("dexterous_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Long>> AMETHYST_CONSUME_END = ATTACHMENT_TYPES.register("amethyst_consume_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    /** bell: 1 = the ramp's a fizzle */
    public static final Supplier<AttachmentType<Integer>> AMETHYST_CONSUME_FIZZLE = ATTACHMENT_TYPES.register("amethyst_consume_fizzle",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Long>> GRENADE_CLEANSE_END = ATTACHMENT_TYPES.register("grenade_cleanse_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> GRENADE_SHAKE_END = ATTACHMENT_TYPES.register("grenade_shake_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Integer>> NIGHTOWL_ACTIVE = ATTACHMENT_TYPES.register("nightowl_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> AIM_ASSIST_ACTIVE = ATTACHMENT_TYPES.register("aim_assist_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> ORGANISED_ACTIVE = ATTACHMENT_TYPES.register("organised_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> FARMERS_SPIRIT_ACTIVE = ATTACHMENT_TYPES.register("farmers_spirit_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> LEADER_ACTIVE = ATTACHMENT_TYPES.register("leader_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> JESUS_ACTIVE = ATTACHMENT_TYPES.register("jesus_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> UNSEEN_ACTIVE = ATTACHMENT_TYPES.register("unseen_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> BOUNCY_ACTIVE = ATTACHMENT_TYPES.register("bouncy_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Integer>> COYOTE_ACTIVE = ATTACHMENT_TYPES.register("coyote_active",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    /** excavation: mining bonus, 0 = active but not built, -1 = off */
    public static final Supplier<AttachmentType<Float>> EXCAVATION_BONUS = ATTACHMENT_TYPES.register("excavation_bonus",
            () -> AttachmentType.builder(() -> -1.0F).serialize(Codec.FLOAT).sync(ByteBufCodecs.FLOAT).build());

    /** main character tier, 0 = off */
    public static final Supplier<AttachmentType<Integer>> MAINCHAR_TIER = ATTACHMENT_TYPES.register("mainchar_tier",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Long>> REVIVE_FLASH_END = ATTACHMENT_TYPES.register("revive_flash_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> BEDROCK_NIGHTCORE = ATTACHMENT_TYPES.register("bedrock_nightcore",
            () -> AttachmentType.builder(() -> Long.MIN_VALUE).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> BEDROCK_CHUNK_REJECT = ATTACHMENT_TYPES.register("bedrock_chunk_reject",
            () -> AttachmentType.builder(() -> Long.MIN_VALUE).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Integer>> BEDROCK_ACTIVE = ATTACHMENT_TYPES.register("bedrock_active",
            () -> AttachmentType.builder(() -> -1).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Long>> BEDROCK_MARKETPLACE = ATTACHMENT_TYPES.register("bedrock_marketplace",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> BEDROCK_SOUND_DELAY = ATTACHMENT_TYPES.register("bedrock_sound_delay",
            () -> AttachmentType.builder(() -> Long.MIN_VALUE).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> BEDROCK_PHANTOM_DUR = ATTACHMENT_TYPES.register("bedrock_phantom_dur",
            () -> AttachmentType.builder(() -> Long.MIN_VALUE).sync(ByteBufCodecs.VAR_LONG).build());

    public static final Supplier<AttachmentType<Long>> BEDROCK_PERSPECTIVE = ATTACHMENT_TYPES.register("bedrock_perspective",
            () -> AttachmentType.builder(() -> Long.MIN_VALUE).sync(ByteBufCodecs.VAR_LONG).build());

    // bedrock moment's newer bugs, each a synced tick its window ends
    private static Supplier<AttachmentType<Long>> bedrockWindow(String id) {
        return ATTACHMENT_TYPES.register(id, () -> AttachmentType.builder(() -> Long.MIN_VALUE).sync(ByteBufCodecs.VAR_LONG).build());
    }

    public static final Supplier<AttachmentType<Long>> BEDROCK_GHOST_ITEM = bedrockWindow("bedrock_ghost_item");
    public static final Supplier<AttachmentType<Long>> BEDROCK_INPUT_LAG = bedrockWindow("bedrock_input_lag");
    public static final Supplier<AttachmentType<Long>> BEDROCK_TEXTURE_FLICKER = bedrockWindow("bedrock_texture_flicker");
    public static final Supplier<AttachmentType<Long>> BEDROCK_SPRINT_RESET = bedrockWindow("bedrock_sprint_reset");
    public static final Supplier<AttachmentType<Long>> BEDROCK_LANGUAGE = bedrockWindow("bedrock_language");
    public static final Supplier<AttachmentType<Long>> BEDROCK_SPEEDBLITZ_FREEZE = bedrockWindow("bedrock_speedblitz_freeze");
    public static final Supplier<AttachmentType<Long>> BEDROCK_SPEEDBLITZ_END = bedrockWindow("bedrock_speedblitz_end");
    public static final Supplier<AttachmentType<Long>> BEDROCK_BSOD = bedrockWindow("bedrock_bsod");
    /** fake kick: a nonce, a change pops the screen */
    public static final Supplier<AttachmentType<Long>> BEDROCK_FAKE_KICK = ATTACHMENT_TYPES.register("bedrock_fake_kick",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());
    public static final Supplier<AttachmentType<Long>> BEDROCK_AIR_SWIM = bedrockWindow("bedrock_air_swim");
    public static final Supplier<AttachmentType<Long>> BEDROCK_HUNGRY = bedrockWindow("bedrock_hungry");

    // splitscreen
    public static final Supplier<AttachmentType<Integer>> SPLITSCREEN_PARTNER = ATTACHMENT_TYPES.register("splitscreen_partner",
            () -> AttachmentType.builder(() -> -1).sync(ByteBufCodecs.VAR_INT).build());
    /** 0 off, 1 entering, 2 split, 3 exiting */
    public static final Supplier<AttachmentType<Integer>> SPLITSCREEN_PHASE = ATTACHMENT_TYPES.register("splitscreen_phase",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());
    public static final Supplier<AttachmentType<Long>> SPLITSCREEN_LOAD_END = ATTACHMENT_TYPES.register("splitscreen_load_end",
            () -> AttachmentType.builder(() -> Long.MIN_VALUE).sync(ByteBufCodecs.VAR_LONG).build());
    public static final Supplier<AttachmentType<Integer>> SPLITSCREEN_SIGN_LOCK = ATTACHMENT_TYPES.register("splitscreen_sign_lock",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());
    /** nonce bumped to force-close a sign (someone took damage) */
    public static final Supplier<AttachmentType<Long>> SPLITSCREEN_SIGN_CLOSE = ATTACHMENT_TYPES.register("splitscreen_sign_close",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());

    // cutaway gag
    public static final Supplier<AttachmentType<Integer>> CUTAWAY_TARGET = ATTACHMENT_TYPES.register("cutaway_target",
            () -> AttachmentType.builder(() -> -1).sync(ByteBufCodecs.VAR_INT).build());

    public static final Supplier<AttachmentType<Long>> CUTAWAY_MUSIC_END = ATTACHMENT_TYPES.register("cutaway_music_end",
            () -> AttachmentType.builder(() -> Long.MIN_VALUE).sync(ByteBufCodecs.VAR_LONG).build());

    /** cutaway: saved return position while the watcher's moved to spectate */
    public static final Supplier<AttachmentType<net.minecraft.nbt.CompoundTag>> CUTAWAY_RETURN = ATTACHMENT_TYPES.register("cutaway_return",
            () -> AttachmentType.<net.minecraft.nbt.CompoundTag>builder(() -> new net.minecraft.nbt.CompoundTag()).serialize(net.minecraft.nbt.CompoundTag.CODEC).build());

    /** -1 none, 0 helicopter, 1 tractor beam, 2 music */
    public static final Supplier<AttachmentType<Integer>> CUTAWAY_LOOP = ATTACHMENT_TYPES.register("cutaway_loop",
            () -> AttachmentType.builder(() -> -1).sync(ByteBufCodecs.VAR_INT).build());

    /** what the camera aims at, overriding the victim */
    public static final Supplier<AttachmentType<Integer>> CUTAWAY_LOOK = ATTACHMENT_TYPES.register("cutaway_look",
            () -> AttachmentType.builder(() -> -1).sync(ByteBufCodecs.VAR_INT).build());

    // flight: -1 off / 1 on, energy 0..1, mode
    public static final Supplier<AttachmentType<Integer>> FLIGHT_ACTIVE = ATTACHMENT_TYPES.register("flight_active",
            () -> AttachmentType.builder(() -> -1).sync(ByteBufCodecs.VAR_INT).build());
    public static final Supplier<AttachmentType<Float>> FLIGHT_ENERGY = ATTACHMENT_TYPES.register("flight_energy",
            () -> AttachmentType.builder(() -> 1.0F).sync(ByteBufCodecs.FLOAT).build());
    public static final Supplier<AttachmentType<Long>> FLIGHT_LOCKOUT_END = ATTACHMENT_TYPES.register("flight_lockout_end",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());

    // thunder: -1 off / 0..4 charge tier
    public static final Supplier<AttachmentType<Integer>> THUNDER_TIER = ATTACHMENT_TYPES.register("thunder_tier",
            () -> AttachmentType.builder(() -> -1).sync(ByteBufCodecs.VAR_INT).build());

    // disguise: current form, -1 = real player
    public static final Supplier<AttachmentType<Integer>> DISGUISE_TYPE = ATTACHMENT_TYPES.register("disguise_type",
            () -> AttachmentType.builder(() -> -1).sync(ByteBufCodecs.VAR_INT).build());

    // concealment synergy: a form change keeps you hidden till this tick
    public static final Supplier<AttachmentType<Long>> CONCEAL_FLASH_END = ATTACHMENT_TYPES.register("conceal_flash_end",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());

    private WitchModAttachments() {}

    public static void register(IEventBus modEventBus) {
        ATTACHMENT_TYPES.register(modEventBus);
    }
}
