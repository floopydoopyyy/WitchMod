package com.oliver.witchmod.data;

import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;

/**
 * funnel for who did what to who, blocked attempts included. pushed straight into nearby ledgers at cast time, no
 * global store, no scanning. names not uuids since it's just for display
 */
public final class LedgerLog {
    private LedgerLog() {}

    public record Entry(Optional<String> casterName, String targetName, ResourceLocation effectId, String result,
                        long gameTime, boolean scribbled, Optional<GlobalPos> pos, Optional<String> modifier) {}

    public static void log(Optional<String> casterName, String targetName, ResourceLocation effectId, String result, long gameTime) {
        log(casterName, targetName, effectId, result, gameTime, false);
    }

    /** scribbled (paper modifier) shows as scrawl */
    public static void log(Optional<String> casterName, String targetName, ResourceLocation effectId, String result,
                           long gameTime, boolean scribbled) {
        log(casterName, targetName, effectId, result, gameTime, scribbled, null, null);
    }

    public static void log(Optional<String> casterName, String targetName, ResourceLocation effectId, String result,
                           long gameTime, boolean scribbled, @Nullable GlobalPos pos, @Nullable String modifier) {
        com.oliver.witchmod.blocks.LedgerFeedback.record(new Entry(casterName, targetName, effectId, result,
                gameTime, scribbled, Optional.ofNullable(pos), Optional.ofNullable(modifier)));
    }
}
