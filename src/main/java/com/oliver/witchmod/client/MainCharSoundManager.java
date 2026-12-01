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

/** keeps a main character theme playing for each powered up player you can see */
@EventBusSubscriber(modid = WitchMod.MODID, value = Dist.CLIENT)
public final class MainCharSoundManager {
    /** so we never double up */
    private static final Map<UUID, MainCharSoundInstance> ACTIVE = new HashMap<>();

    private MainCharSoundManager() {}

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            ACTIVE.clear();
            return;
        }
        ACTIVE.values().removeIf(MainCharSoundInstance::isStopped);

        for (Player player : mc.level.players()) {
            if (ACTIVE.containsKey(player.getUUID())) {
                continue;
            }
            if (MainCharSoundInstance.shouldPlay(player)) {
                MainCharSoundInstance instance = new MainCharSoundInstance(player);
                mc.getSoundManager().play(instance);
                ACTIVE.put(player.getUUID(), instance);
            }
        }
    }
}
