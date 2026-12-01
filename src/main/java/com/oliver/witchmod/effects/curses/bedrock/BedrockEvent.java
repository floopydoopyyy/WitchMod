package com.oliver.witchmod.effects.curses.bedrock;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * one of bedrock moment's active bugs. the pool and the debug command both go through these, the actual logic still
 * lives on the curse
 */
public interface BedrockEvent {
    String id();

    /** false = precondition not met (no creeper to blitz, etc) */
    boolean run(CurseBedrockMoment curse, ServerPlayer target, CurseBedrockMoment.State state, ServerLevel level);
}
