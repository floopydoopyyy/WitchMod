package com.oliver.witchmod.effects.curses.dweller;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.effects.curses.dweller.CurseTheDweller.State;

/**
 * the dweller's moments and the registry /bewitch debug force goes through. some fire on their own, the rest are debug
 * or manual only
 */
public final class DwellerEvents {
    private DwellerEvents() {}

    // fully extracted, logic in its own file
    public static final DwellerEvent LIGHTS_OUT = new LightsOutEvent();
    public static final DwellerEvent WHISPER = new WhisperEvent();

    // the ones the state machine actually uses
    public static final DwellerEvent WATCHING_EYES = of("watching_eyes", (c, t, s, l) -> c.eyesEvent(t, s));
    public static final DwellerEvent DISTANT_WATCH = of("watch", (c, t, s, l) -> c.forceDistantWatch(t, s));
    public static final DwellerEvent WATCH_FAR = of("watch_far", (c, t, s, l) -> c.forceWatch(t, s, CurseTheDweller.WATCH_FAR));
    public static final DwellerEvent WATCH_MEDIUM = of("watch_medium", (c, t, s, l) -> c.forceWatch(t, s, CurseTheDweller.WATCH_MEDIUM));
    public static final DwellerEvent WATCH_CLOSE = of("watch_close", (c, t, s, l) -> c.forceWatch(t, s, CurseTheDweller.WATCH_CLOSE));
    public static final DwellerEvent WINDOW_WATCH = of("window_watch", (c, t, s, l) -> c.forceWindowWatch(t, s));
    public static final DwellerEvent MOB_STARE = of("mob_stare", (c, t, s, l) -> c.mobStare(t, s));
    public static final DwellerEvent EXPLODE_MOB = of("explode_mob", (c, t, s, l) -> c.explodeUntamedMob(t, l));
    public static final DwellerEvent LUNGE = of("lunge", (c, t, s, l) -> c.lungeScare(t, s));
    public static final DwellerEvent SIZEUP = of("sizeup", (c, t, s, l) -> c.enterSizeUp(t, s, CurseTheDweller.tier(s.anger)));
    public static final DwellerEvent BREAK = of("break", (c, t, s, l) -> c.breakShapeEvent(t, l));

    // the curated auto-fired set pieces
    public static final DwellerEvent SHADOW_PASS = of("shadow_pass", (c, t, s, l) -> { c.shadowPass(t, s); return true; });
    public static final DwellerEvent INTERACTION = of("interaction", (c, t, s, l) -> c.interactionEvent(t, s, l));
    public static final DwellerEvent KNOCK = of("knock", (c, t, s, l) -> c.knockEvent(t, s, l));
    public static final DwellerEvent ITEM_POLTERGEIST = of("item_poltergeist", (c, t, s, l) -> c.itemPoltergeist(t, l));

    // jumpscares kept for debug / manual
    public static final DwellerEvent BANG_BEHIND = of("bang_behind", (c, t, s, l) -> { c.startle(t); return true; });
    public static final DwellerEvent SNUFF_LIGHT = of("snuff_light", (c, t, s, l) -> {
        if (c.snuffNearbyLight(t, l)) {
            CurseTheDweller.playToVictim(t, SoundEvents.FIRE_EXTINGUISH, 0.8F, 0.5F);
            return true;
        }
        return false;
    });
    public static final DwellerEvent BREAK_BLOCK = of("break_block", (c, t, s, l) -> {
        if (t.getRandom().nextFloat() < Config.DWELLER_DOOR_BREAK_CHANCE.get() && c.breakNearbyBlock(t, l)) {
            CurseTheDweller.playToVictim(t, SoundEvents.WOOD_BREAK, 1.0F, 0.7F);
            return true;
        }
        return false;
    });
    public static final DwellerEvent MIMIC = of("mimic", (c, t, s, l) -> c.mimicEvent(t, s));
    public static final DwellerEvent POSSESSION = of("possession", (c, t, s, l) -> c.possessionEvent(t, s, l));
    public static final DwellerEvent BEHIND = of("behind", (c, t, s, l) -> c.behindGlimpse(t, s, l));

    public static final List<DwellerEvent> ALL = List.of(
            LIGHTS_OUT, WHISPER, WATCHING_EYES, DISTANT_WATCH, WATCH_FAR, WATCH_MEDIUM, WATCH_CLOSE, WINDOW_WATCH,
            MOB_STARE, EXPLODE_MOB, LUNGE, SIZEUP, BREAK, SHADOW_PASS, INTERACTION, KNOCK, ITEM_POLTERGEIST,
            BANG_BEHIND, SNUFF_LIGHT, BREAK_BLOCK, MIMIC, POSSESSION, BEHIND);

    public static DwellerEvent byId(String id) {
        for (DwellerEvent e : ALL) {
            if (e.id().equalsIgnoreCase(id)) {
                return e;
            }
        }
        return null;
    }

    @FunctionalInterface
    private interface Body {
        boolean run(CurseTheDweller curse, ServerPlayer target, State state, ServerLevel level);
    }

    private static DwellerEvent of(String id, Body body) {
        return new DwellerEvent() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public boolean run(CurseTheDweller curse, ServerPlayer target, State state, ServerLevel level) {
                return body.run(curse, target, state, level);
            }
        };
    }
}
