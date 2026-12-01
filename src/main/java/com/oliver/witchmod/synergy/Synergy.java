package com.oliver.witchmod.synergy;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.registries.DeferredHolder;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectManager;

/** two effects that do something extra only while one player has both. checked live, nothing's stored */
public record Synergy(String id, DeferredHolder<Effect, ?> first, DeferredHolder<Effect, ?> second,
                      String description) {
    public boolean activeFor(ServerPlayer player) {
        return EffectManager.isActive(player, (Holder<Effect>) first)
                && EffectManager.isActive(player, (Holder<Effect>) second);
    }
}
