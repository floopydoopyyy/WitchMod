package com.oliver.witchmod.items;

import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** client only, the essence tooltip's online/offline line from the tab list */
@OnlyIn(Dist.CLIENT)
final class EssenceTooltipClient {
    private EssenceTooltipClient() {}

    /** null if we cant tell */
    static Boolean isOnline(UUID id) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return null;
        }
        return connection.getPlayerInfo(id) != null;
    }
}
