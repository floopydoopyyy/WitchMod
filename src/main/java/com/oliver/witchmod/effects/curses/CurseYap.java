package com.oliver.witchmod.effects.curses;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.effects.blessings.BlessingLaughTrack;
import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.YapMessages;
import com.oliver.witchmod.effects.Curses;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * you cannot stop talking. lines from yap.json go out in server chat as if you typed them, some ambient on a timer and
 * some as reactions (getting hit, opening chests, dying...). multi-message outbursts go out one after another like a
 * real yapper
 */
public final class CurseYap extends Effect {
    private static final Map<UUID, Long> NEXT_YAP = EffectState.saved("yap/next_yap", Codec.LONG);
    private static final Map<UUID, Deque<String>> QUEUE = EffectState.session("yap/queue");
    private static final Map<UUID, Long> NEXT_LINE = EffectState.saved("yap/next_line", Codec.LONG);
    /** keyed "uuid|event" */
    private static final Map<String, Long> EVENT_COOLDOWN = new HashMap<>();

    private static final int PROXIMITY_CHECK_INTERVAL = 20;

    public CurseYap() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 20, () -> Items.PAPER);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        scheduleNext(target);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        UUID id = target.getUUID();
        NEXT_YAP.remove(id);
        QUEUE.remove(id);
        NEXT_LINE.remove(id);
        EVENT_COOLDOWN.keySet().removeIf(k -> k.startsWith(id + "|"));
    }

    @Override
    public String debugForce(ServerPlayer target, @Nullable String arg) {
        beginOutburst(target, YapMessages.pickOutburst(target.getRandom()));
        return "yapped an outburst";
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        UUID id = target.getUUID();
        long now = target.serverLevel().getGameTime();

        // self heal, the schedule's transient
        if (!NEXT_YAP.containsKey(id)) {
            scheduleNext(target);
        }

        // mid-outburst: next line when it's due
        Deque<String> queue = QUEUE.get(id);
        if (queue != null && !queue.isEmpty()) {
            if (now >= NEXT_LINE.getOrDefault(id, 0L)) {
                say(target, queue.poll());
                if (queue.isEmpty()) {
                    QUEUE.remove(id);
                } else {
                    NEXT_LINE.put(id, now + Config.YAP_MESSAGE_GAP_TICKS.get());
                }
            }
            return;  // dont start anything new mid-outburst
        }

        // a nearby player is its own rare reaction
        if (now % PROXIMITY_CHECK_INTERVAL == 0 && hasPlayerNearby(target)) {
            triggerEvent(target, "proximity");
        }

        // the streamer brain synergy (with chat) sometimes swaps in a stream line
        if (now >= NEXT_YAP.getOrDefault(id, Long.MAX_VALUE)) {
            String[] lines = null;
            if (com.oliver.witchmod.synergy.Synergies.STREAMER_BRAIN.activeFor(target)
                    && target.getRandom().nextInt(100) < Config.YAP_STREAMER_CHANCE.get()) {
                lines = YapMessages.pickEvent("streamer", target.getRandom());
            }
            beginOutburst(target, lines != null ? lines : YapMessages.pickOutburst(target.getRandom()));
            scheduleNext(target);
        }
    }

    // event reactions

    public static void triggerEvent(ServerPlayer target, String eventKey) {
        UUID id = target.getUUID();
        long now = target.serverLevel().getGameTime();
        Deque<String> queue = QUEUE.get(id);
        if (queue != null && !queue.isEmpty()) {
            return;
        }
        String cdKey = id + "|" + eventKey;
        if (now < EVENT_COOLDOWN.getOrDefault(cdKey, 0L)) {
            return;
        }
        String[] lines = YapMessages.pickEvent(eventKey, target.getRandom());
        if (lines == null) {
            return;
        }
        EVENT_COOLDOWN.put(cdKey, now + Config.YAP_EVENT_COOLDOWN_TICKS.get());
        beginOutburst(target, lines);
    }

    // shared helpers

    private static void beginOutburst(ServerPlayer target, String[] lines) {
        if (lines == null || lines.length == 0) {
            return;
        }
        say(target, lines[0]);
        if (lines.length > 1) {
            Deque<String> rest = new ArrayDeque<>(lines.length - 1);
            for (int i = 1; i < lines.length; i++) {
                rest.add(lines[i]);
            }
            QUEUE.put(target.getUUID(), rest);
            NEXT_LINE.put(target.getUUID(), target.serverLevel().getGameTime() + Config.YAP_MESSAGE_GAP_TICKS.get());
        }
        Curses.YAP.value().markDiscoveredByVictim(target);
    }

    private static boolean hasPlayerNearby(ServerPlayer target) {
        double r = Config.YAP_PROXIMITY_RADIUS.get();
        return target.serverLevel().getPlayers(p -> p != target && p.isAlive()
                && p.distanceToSqr(target) <= r * r).size() > 0;
    }

    private static void scheduleNext(ServerPlayer target) {
        int min = Config.YAP_INTERVAL_MIN_TICKS.get();
        int max = Math.max(min, Config.YAP_INTERVAL_MAX_TICKS.get());
        long delay = min + target.getRandom().nextInt(max - min + 1);
        NEXT_YAP.put(target.getUUID(), target.serverLevel().getGameTime() + delay);
    }

    private static void say(ServerPlayer target, String line) {
        MinecraftServer server = target.getServer();
        if (server == null) {
            return;
        }
        Component chat = Component.translatable("chat.type.text", target.getDisplayName(), Component.literal(line));
        server.getPlayerList().broadcastSystemMessage(chat, false);
        // comedic timing synergy: a yapped line gets the laugh track
        if (com.oliver.witchmod.synergy.Synergies.COMEDIC_TIMING.activeFor(target)) {
            BlessingLaughTrack.trigger(target);
        }
    }

    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        triggerEvent(self, "hurt");
    }

    @Override
    public void onHurtOther(ServerPlayer self, LivingEntity victim, LivingIncomingDamageEvent event) {
        if (victim instanceof ServerPlayer) {
            triggerEvent(self, "attack");
        }
    }

    @Override
    public void onDeath(ServerPlayer self, LivingDeathEvent event) {
        triggerEvent(self, "death");
    }

    @Override
    public void onRightClickBlock(ServerPlayer self, PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().getBlockState(event.getPos()).getBlock() instanceof AbstractChestBlock) {
            triggerEvent(self, "chest");
        }
    }
}
