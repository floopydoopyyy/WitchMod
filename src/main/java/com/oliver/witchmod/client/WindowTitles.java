package com.oliver.witchmod.client;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

import com.oliver.witchmod.WitchMod;

/** minor inconvenience's silly window titles, from a writable list in assets since it's client only */
public final class WindowTitles {
    private static final ResourceLocation TITLES_FILE =
            ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "text/window_titles.json");
    private static final List<String> FALLBACK = List.of("Notepad");

    private static List<String> titles = FALLBACK;
    private static boolean loaded;

    private WindowTitles() {}

    /** reloaded when the curse turns on so edits show up without a restart */
    public static void reload() {
        titles = read();
        loaded = true;
    }

    public static String pick(RandomSource random) {
        if (!loaded) {
            reload();
        }
        return titles.get(random.nextInt(titles.size()));
    }

    private static List<String> read() {
        try (BufferedReader reader = Minecraft.getInstance().getResourceManager().openAsReader(TITLES_FILE)) {
            JsonArray array = JsonParser.parseReader(reader).getAsJsonArray();
            List<String> parsed = new ArrayList<>(array.size());
            for (JsonElement element : array) {
                parsed.add(element.getAsString());
            }
            return parsed.isEmpty() ? FALLBACK : List.copyOf(parsed);
        } catch (Exception e) {
            WitchMod.LOGGER.warn("[Minor Inconvenience] Could not read {}; falling back to one title.",
                    TITLES_FILE, e);
            return FALLBACK;
        }
    }
}
