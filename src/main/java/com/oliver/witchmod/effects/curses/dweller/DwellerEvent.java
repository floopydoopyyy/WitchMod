package com.oliver.witchmod.effects.curses.dweller;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * one dweller moment as its own class. the dread engine and state machine stay on the curse, each event just does its
 * thing
 */
public interface DwellerEvent {
    String id();

    /** false = precondition not met, try something else */
    boolean run(CurseTheDweller curse, ServerPlayer target, CurseTheDweller.State state, ServerLevel level);
}
