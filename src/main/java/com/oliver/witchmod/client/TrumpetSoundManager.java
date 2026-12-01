package com.oliver.witchmod.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import com.oliver.witchmod.WitchMod;

/** keeps a trumpet loop on each cursed player you can see while they move */
@EventBusSubscriber(modid = WitchMod.MODID, value = Dist.CLIENT)
public final class TrumpetSoundManager {
    /** so we never double up */
    private static final Map<UUID, TrumpetSoundInstance> ACTIVE = new HashMap<>();

    // real movement tracker, walkanimation.speed lies sometimes
    private static final Map<UUID, double[]> LAST_POS = new HashMap<>();
    private static final Map<UUID, Integer> STILL_TICKS = new HashMap<>();
    private static final double MOVE_EPSILON = 0.02;
    private static final int STILL_LIMIT = 4;

    private TrumpetSoundManager() {}

    static boolean isMoving(Player player) {
        return STILL_TICKS.getOrDefault(player.getUUID(), 99) <= STILL_LIMIT;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            ACTIVE.clear();
            LAST_POS.clear();
            STILL_TICKS.clear();
            return;
        }

        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (Player player : mc.level.players()) {
            UUID id = player.getUUID();
            seen.add(id);
            double[] last = LAST_POS.get(id);
            double dx = last == null ? 0 : player.getX() - last[0];
            double dz = last == null ? 0 : player.getZ() - last[1];
            boolean moved = last != null && (dx * dx + dz * dz) > MOVE_EPSILON * MOVE_EPSILON;
            STILL_TICKS.put(id, moved ? 0 : STILL_TICKS.getOrDefault(id, 99) + 1);
            LAST_POS.put(id, new double[]{player.getX(), player.getZ()});
        }
        LAST_POS.keySet().removeIf(id -> !seen.contains(id));
        STILL_TICKS.keySet().removeIf(id -> !seen.contains(id));

        // drop finished loops so they can restart
        ACTIVE.values().removeIf(TrumpetSoundInstance::isStopped);

        for (Player player : mc.level.players()) {
            UUID id = player.getUUID();
            if (ACTIVE.containsKey(id)) {
                continue;
            }
            if (TrumpetSoundInstance.shouldPlay(player)) {
                TrumpetSoundInstance instance = new TrumpetSoundInstance(player);
                mc.getSoundManager().play(instance);
                ACTIVE.put(id, instance);
            }
        }
    }
}
