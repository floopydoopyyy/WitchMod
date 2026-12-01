package com.oliver.witchmod.data;

import java.util.Set;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import com.oliver.witchmod.Config;

/**
 * the secrets' gate. one unlocks once you've discovered every other effect in its category. works on both sides, the
 * compendium reads the same synced set. turn gating off and everything's open
 */
public final class SpecialAttachments {
    private SpecialAttachments() {}

    public static boolean gated() {
        try {
            return Config.SPECIAL_ATTACHMENTS_GATED.get();
        } catch (IllegalStateException e) {
            return true;
        }
    }

    public static boolean unlockedFor(Player player, Effect effect) {
        if (!effect.special() || !gated() || !Config.discoveryEnabled()) {
            return true;
        }
        return allDiscovered(player, effect.category());
    }

    public static boolean allDiscovered(Player player, EffectCategory category) {
        Set<ResourceLocation> discovered = player.getData(WitchModAttachments.DISCOVERED_EFFECTS);
        for (Effect e : WitchModRegistries.EFFECT_REGISTRY) {
            if (e.selectable() && !e.special() && e.category() == category) {
                ResourceLocation id = WitchModRegistries.EFFECT_REGISTRY.getKey(e);
                if (id != null && !discovered.contains(id)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** can a random roll (redstone, coins, bell, backfire...) pick it */
    public static boolean inRandomPools(Effect effect) {
        return effect.selectable() && (!effect.special() || !gated());
    }

    /** true on the first unknowing try (just a warning), false after */
    public static boolean firstAttempt(ServerPlayer player, ResourceLocation id) {
        Set<ResourceLocation> attempts = player.getData(WitchModAttachments.SPECIAL_ATTEMPTS);
        if (!attempts.add(id)) {
            return false;
        }
        player.setData(WitchModAttachments.SPECIAL_ATTEMPTS, attempts);
        return true;
    }
}
