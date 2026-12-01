package com.oliver.witchmod.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * the other half of delusions: real players nearby sometimes look like the wrong person (skin and nametag) for a bit.
 * only the victim sees it
 */
public final class DelusionMisidentify {
    private record Fake(UUID impersonated, long endTick) {}
    private static final Map<UUID, Fake> MISID = new HashMap<>();
    private static long nextStartTick;

    private DelusionMisidentify() {}

    /** has to run before uglyskinmanager reads the mapping */
    public static void tick(Minecraft mc) {
        LocalPlayer victim = mc.player;
        if (victim == null || mc.getConnection() == null
                || victim.getData(WitchModAttachments.DELUSIONS_SIGNAL) == 0L
                || Config.DELUSIONS_MISID_MAX.get() <= 0) {
            if (!MISID.isEmpty()) {
                MISID.clear();  // curse off, everyone's themselves again
            }
            nextStartTick = 0;
            return;
        }
        long now = victim.level().getGameTime();
        MISID.entrySet().removeIf(e -> now >= e.getValue().endTick()
                || mc.getConnection().getPlayerInfo(e.getValue().impersonated()) == null);

        if (nextStartTick == 0L) {
            nextStartTick = now + interval(victim.getRandom());
            return;
        }
        if (now >= nextStartTick) {
            nextStartTick = now + interval(victim.getRandom());
            startOne(mc, victim, now);
        }
    }

    private static void startOne(Minecraft mc, LocalPlayer victim, long now) {
        if (MISID.size() >= Config.DELUSIONS_MISID_MAX.get()) {
            return;
        }
        List<UUID> present = new ArrayList<>();
        for (Entity e : mc.level.players()) {
            UUID id = e.getUUID();
            if (!id.equals(victim.getUUID()) && !MISID.containsKey(id)) {
                present.add(id);
            }
        }
        if (present.isEmpty()) {
            return;
        }
        // anyone online except who's being disguised, yourself included (a doppelganger, fun)
        List<UUID> online = new ArrayList<>();
        for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
            online.add(info.getProfile().getId());
        }
        RandomSource rng = victim.getRandom();
        UUID real = present.get(rng.nextInt(present.size()));
        online.remove(real);
        if (online.isEmpty()) {
            return;
        }
        UUID asWho = online.get(rng.nextInt(online.size()));
        MISID.put(real, new Fake(asWho, now + duration(rng)));
    }

    private static int interval(RandomSource rng) {
        int min = Config.DELUSIONS_MISID_INTERVAL_MIN.get();
        int max = Math.max(min, Config.DELUSIONS_MISID_INTERVAL_MAX.get());
        return min + rng.nextInt(max - min + 1);
    }

    private static int duration(RandomSource rng) {
        int min = Config.DELUSIONS_MISID_DURATION_MIN.get();
        int max = Math.max(min, Config.DELUSIONS_MISID_DURATION_MAX.get());
        return min + rng.nextInt(max - min + 1);
    }

    @Nullable
    public static UUID impersonatedBy(UUID realPlayerId) {
        Fake fake = MISID.get(realPlayerId);
        return fake == null ? null : fake.impersonated();
    }
}
