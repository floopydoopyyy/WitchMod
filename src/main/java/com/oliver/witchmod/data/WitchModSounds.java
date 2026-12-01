package com.oliver.witchmod.data;

import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import com.oliver.witchmod.WitchMod;

/** our sound events. definitions in sounds.json, oggs under sounds/ */
public final class WitchModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, WitchMod.MODID);

    public static final Supplier<SoundEvent> LOADING_MUSIC_1 = register("curse.loading.music_1");
    public static final Supplier<SoundEvent> LOADING_MUSIC_2 = register("curse.loading.music_2");
    public static final Supplier<SoundEvent> LOADING_MUSIC_3 = register("curse.loading.music_3");
    /** the rare one. deliberately awful, deliberately quiet */
    public static final Supplier<SoundEvent> LOADING_MUSIC_GOOFY = register("curse.loading.music_goofy");

    public static final Supplier<SoundEvent> PACING_THEME = register("curse.pacing.theme");
    public static final Supplier<SoundEvent> PACING_CLICK = register("curse.pacing.click");
    /** a 1 in n chance to replace a click with... a revelation */
    public static final Supplier<SoundEvent> PACING_THE_ONE_PIECE = register("curse.pacing.theonepiece");

    public static final Supplier<SoundEvent> UNHYGIENIC_FLIES = register("curse.unhygienic.flies");

    public static final Supplier<SoundEvent> SLIPPERY_SLIDE = register("curse.slippery.slide_whistle");

    public static final Supplier<SoundEvent> GASSY_FART_SMALL = register("curse.gassy.fart_small");
    public static final Supplier<SoundEvent> GASSY_FART_LARGE = register("curse.gassy.fart_large");

    /** a single file on purpose, a notification sounds the same every time */
    public static final Supplier<SoundEvent> ECHOES_PING = register("curse.echoes.ping");

    public static final Supplier<SoundEvent> TRUMPET_WALK_LOOP = register("curse.trumpet.walk_loop");

    public static final Supplier<SoundEvent> MAINCHAR_THEME = register("blessing.mainchar.theme");

    public static final Supplier<SoundEvent> GUARDIAN_ZAP = register("blessing.guardian.zap");

    public static final Supplier<SoundEvent> BRUTE_IMPACT = register("blessing.brute.impact");

    public static final Supplier<SoundEvent> BOUNCY_BOING = register("blessing.bouncy.boing");

    public static final Supplier<SoundEvent> LAUGHTRACK_LAUGH = register("blessing.laughtrack.laugh");
    public static final Supplier<SoundEvent> LAUGHTRACK_CHEER = register("blessing.laughtrack.cheer");

    public static final Supplier<SoundEvent> GLADIATOR_PARRY = register("blessing.gladiator.parry");
    public static final Supplier<SoundEvent> GLADIATOR_WHIFF = register("blessing.gladiator.whiff");
    public static final Supplier<SoundEvent> GLADIATOR_RIPOSTE = register("blessing.gladiator.riposte");
    public static final Supplier<SoundEvent> GLADIATOR_PERFECT = register("blessing.gladiator.perfect");
    public static final Supplier<SoundEvent> GLADIATOR_REFLECT = register("blessing.gladiator.reflect");

    public static final Supplier<SoundEvent> SNAIL_MUSIC = register("curse.snail.music");

    public static final Supplier<SoundEvent> SONAR_PING = register("blessing.sonar.ping");

    // cutaway gag
    public static final Supplier<SoundEvent> CUTAWAY_BALL_THROW = register("curse.cutaway.ball_throw");
    public static final Supplier<SoundEvent> CUTAWAY_BOWLING_STRIKE = register("curse.cutaway.bowling_strike");
    public static final Supplier<SoundEvent> CUTAWAY_DRIFTING = register("curse.cutaway.drifting");
    public static final Supplier<SoundEvent> CUTAWAY_HELICOPTER = register("curse.cutaway.helicopter");
    public static final Supplier<SoundEvent> CUTAWAY_TRAIN_WARNING = register("curse.cutaway.train_warning");
    public static final Supplier<SoundEvent> CUTAWAY_TRAIN_ROLL = register("curse.cutaway.train_roll");
    public static final Supplier<SoundEvent> CUTAWAY_TRACTORBEAM = register("curse.cutaway.tractorbeam");
    public static final Supplier<SoundEvent> CUTAWAY_UFO_ENTER = register("curse.cutaway.ufo_enter");
    public static final Supplier<SoundEvent> CUTAWAY_WEDDING = register("curse.cutaway.wedding");

    // the dweller
    public static final Supplier<SoundEvent> DWELLER_MOOD = register("curse.dweller.mood");
    public static final Supplier<SoundEvent> DWELLER_WIND = register("curse.dweller.wind");
    public static final Supplier<SoundEvent> DWELLER_LAUGH = register("curse.dweller.laugh");
    public static final Supplier<SoundEvent> DWELLER_SCREAM = register("curse.dweller.scream");
    public static final Supplier<SoundEvent> DWELLER_BREATH = register("curse.dweller.breath");
    public static final Supplier<SoundEvent> DWELLER_BREATHING = register("curse.dweller.breathing");
    public static final Supplier<SoundEvent> DWELLER_STEP = register("curse.dweller.step");
    public static final Supplier<SoundEvent> DWELLER_POP = register("curse.dweller.pop");
    public static final Supplier<SoundEvent> DWELLER_BANG = register("curse.dweller.bang");
    public static final Supplier<SoundEvent> DWELLER_SPLATTER = register("curse.dweller.splatter");
    public static final Supplier<SoundEvent> DWELLER_ENRAGED = register("curse.dweller.enraged");
    public static final Supplier<SoundEvent> DWELLER_KNOCK = register("curse.dweller.knock");

    // system / ritual / shared
    public static final Supplier<SoundEvent> AFFLICTED = register("system.afflicted");
    public static final Supplier<SoundEvent> BLESSED = register("system.blessed");
    public static final Supplier<SoundEvent> CURSED = register("system.cursed");
    public static final Supplier<SoundEvent> BIG_HIT = register("system.big_hit");
    /** legacy, fizzle and backfire replaced it */
    public static final Supplier<SoundEvent> RITUAL_FAIL = register("ritual.fail");
    public static final Supplier<SoundEvent> RITUAL_SUCCESS = register("ritual.success");
    public static final Supplier<SoundEvent> RITUAL_BACKFIRE = register("ritual.backfire");
    public static final Supplier<SoundEvent> RITUAL_FIZZLE = register("ritual.fizzle");
    public static final Supplier<SoundEvent> AMETHYST_BELL_RING = register("amethyst_bell.ring");
    public static final Supplier<SoundEvent> LEDGER_WRITE = register("ledger.write");

    public static final Supplier<SoundEvent> COIN_FLIP = register("item.coin_flip");
    public static final Supplier<SoundEvent> LASH_SPAWN = register("item.lash_spawn");
    public static final Supplier<SoundEvent> SPELL_GLINT = register("item.spell_glint");
    public static final Supplier<SoundEvent> SPELL_FAIL = register("system.spell_fail");
    public static final Supplier<SoundEvent> UNSEEN_CLOAK = register("blessing.unseen.cloak");

    // holy hand grenade
    public static final Supplier<SoundEvent> GRENADE_PIN = register("item.holy_grenade.pin");
    public static final Supplier<SoundEvent> GRENADE_THROW = register("item.holy_grenade.throw");
    public static final Supplier<SoundEvent> GRENADE_HALLELUJAH = register("item.holy_grenade.hallelujah");
    public static final Supplier<SoundEvent> GRENADE_HALLELUJAH_RARE = register("item.holy_grenade.hallelujah_rare");
    public static final Supplier<SoundEvent> GRENADE_EXPLODE = register("item.holy_grenade.explode");

    public static final Supplier<SoundEvent> HICCUPS_HICCUP = register("curse.hiccups.hiccup");

    public static final Supplier<SoundEvent> NARCOLEPSY_SNORE = register("curse.narcolepsy.snore");
    public static final Supplier<SoundEvent> CUTAWAY_PARADE_DRUM = register("curse.cutaway.parade_drum");
    public static final Supplier<SoundEvent> CUTAWAY_PARADE_MARCH = register("curse.cutaway.parade_march");

    private static Supplier<SoundEvent> register(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, name);
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }

    private WitchModSounds() {}

    public static void register(IEventBus modEventBus) {
        SOUND_EVENTS.register(modEventBus);
    }
}
