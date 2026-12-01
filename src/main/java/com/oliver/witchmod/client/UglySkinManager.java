package com.oliver.witchmod.client;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;

import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * client half of ugly, swaps cursed players' skins for one of ours. skins are found at runtime from
 * assets/witchmod/textures/entity/ugly, so drop a png in and it just works
 */
public final class UglySkinManager {
    private static final String SKIN_FOLDER = "textures/entity/ugly";

    private static final Field SKIN_LOOKUP = resolveSkinLookup();
    /** overridden players and how to give them back */
    private static final Map<UUID, Supplier<PlayerSkin>> ORIGINALS = new HashMap<>();

    private static List<PlayerSkin> skins = List.of();
    private static boolean scanned;
    private static boolean warnedNoSkins;

    private UglySkinManager() {}

    private static Field resolveSkinLookup() {
        try {
            Field field = PlayerInfo.class.getDeclaredField("skinLookup");
            field.setAccessible(true);
            return field;
        } catch (Exception e) {
            WitchMod.LOGGER.warn("[Ugly] Could not access PlayerInfo.skinLookup; the curse will do nothing.", e);
            return null;
        }
    }

    public static void clientTick(Minecraft minecraft) {
        if (SKIN_LOOKUP == null || minecraft.level == null || minecraft.getConnection() == null) {
            // disconnected, everything here is from a dead connection
            ORIGINALS.clear();
            return;
        }
        if (!scanned) {
            reload();
        }

        Set<UUID> overridden = new HashSet<>();
        for (AbstractClientPlayer player : minecraft.level.players()) {
            Supplier<PlayerSkin> desired = desiredSkin(minecraft, player);
            if (desired != null) {
                overridden.add(player.getUUID());
                apply(minecraft, player, desired);
            }
        }

        // give back anyone who shouldnt be overridden anymore
        ORIGINALS.keySet().removeIf(id -> {
            if (overridden.contains(id)) {
                return false;
            }
            restore(minecraft, id);
            return true;
        });
    }

    /** null = their own skin. the ugly + disguise synergy wins over both */
    @Nullable
    private static Supplier<PlayerSkin> desiredSkin(Minecraft minecraft, AbstractClientPlayer player) {
        if (player.getData(WitchModAttachments.DISGUISE_TYPE) == 6) {
            UUID target = DisguiseClient.playerDisguiseTargetId(player);
            if (target == null) {
                return null;  // alone: your real self, the ugly only shows once you're hit
            }
            PlayerInfo t = minecraft.getConnection().getPlayerInfo(target);
            return t == null ? null : t::getSkin;
        }
        int roll = player.getData(WitchModAttachments.UGLY_SKIN);
        if (roll < 0 || skins.isEmpty()) {
            // not ugly, but delusions might be making them look like someone else
            UUID as = DelusionMisidentify.impersonatedBy(player.getUUID());
            if (as != null) {
                PlayerInfo info = minecraft.getConnection().getPlayerInfo(as);
                return info == null ? null : info::getSkin;
            }
            return null;
        }
        PlayerSkin ugly = skins.get(Math.floorMod(roll, skins.size()));
        return () -> ugly;
    }

    private static void apply(Minecraft minecraft, AbstractClientPlayer player, Supplier<PlayerSkin> desired) {
        PlayerInfo info = minecraft.getConnection().getPlayerInfo(player.getUUID());
        if (info == null) {
            return;  // not in the tab list yet, next tick
        }
        try {
            // stash the real original only the first time
            if (!ORIGINALS.containsKey(player.getUUID())) {
                @SuppressWarnings("unchecked")
                Supplier<PlayerSkin> original = (Supplier<PlayerSkin>) SKIN_LOOKUP.get(info);
                ORIGINALS.put(player.getUUID(), original);
            }
            SKIN_LOOKUP.set(info, desired);
        } catch (Exception e) {
            WitchMod.LOGGER.warn("[Ugly] Could not swap the skin for {}.", player.getName().getString(), e);
        }
    }

    private static void restore(Minecraft minecraft, UUID id) {
        Supplier<PlayerSkin> original = ORIGINALS.get(id);
        PlayerInfo info = minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(id);
        if (original == null || info == null) {
            return;
        }
        try {
            SKIN_LOOKUP.set(info, original);
        } catch (Exception e) {
            WitchMod.LOGGER.warn("[Ugly] Could not restore a skin.", e);
        }
    }

    public static void reload() {
        scanned = true;
        List<ResourceLocation> found = new ArrayList<>(Minecraft.getInstance().getResourceManager()
                .listResources(SKIN_FOLDER, location -> location.getNamespace().equals(WitchMod.MODID)
                        && location.getPath().endsWith(".png"))
                .keySet());
        // sorted so every client agrees on the same roll
        found.sort(ResourceLocation::compareTo);

        List<PlayerSkin> loaded = new ArrayList<>(found.size());
        for (ResourceLocation texture : found) {
            String path = texture.getPath();
            boolean slim = path.endsWith("_slim.png");
            loaded.add(new PlayerSkin(texture, null, null, null,
                    slim ? PlayerSkin.Model.SLIM : PlayerSkin.Model.WIDE, false));
        }
        skins = List.copyOf(loaded);

        if (skins.isEmpty() && !warnedNoSkins) {
            warnedNoSkins = true;
            WitchMod.LOGGER.warn("[Ugly] No skins in assets/{}/{}/ - the curse will have nothing to show. "
                    + "Drop 64x64 player-skin PNGs in there (see readme.txt in that folder).",
                    WitchMod.MODID, SKIN_FOLDER);
        } else if (!skins.isEmpty()) {
            warnedNoSkins = false;
            // minecraft silently drops files with non-lowercase names, so the count's worth logging
            WitchMod.LOGGER.info("[Ugly] Loaded {} ugly skin(s).", skins.size());
        }
    }
}
