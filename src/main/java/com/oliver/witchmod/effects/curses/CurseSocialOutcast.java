package com.oliver.witchmod.effects.curses;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.Curses;
import com.oliver.witchmod.data.EffectManager;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.bus.api.SubscribeEvent;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.EffectState;

/**
 * nobody's there. other players and villagers just arent drawn on your client, and you cant hear them either, unless
 * they're right next to you or recently hurt you. chat too, you only see messages from people nearby
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class CurseSocialOutcast extends Effect {
    private static final Map<UUID, Map<Integer, Long>> REVEALED = EffectState.session("social_outcast/revealed");
    /** ids inside reveal range, so the out -> in moment can be spotted */
    private static final Map<UUID, Set<Integer>> IN_RANGE = EffectState.session("social_outcast/in_range");

    public CurseSocialOutcast() {
        super(EffectCategory.CURSE, EffectCostTier.MODERATE, 35, () -> Items.WITHER_ROSE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.SOCIAL_OUTCAST_ACTIVE, 1);
        target.setData(WitchModAttachments.SOCIAL_OUTCAST_REVEALED, List.of());
        // deliberately not discovered here, nothing to notice till someone pops into view
    }

    @Override
    public void onRemove(ServerPlayer target) {
        REVEALED.remove(target.getUUID());
        IN_RANGE.remove(target.getUUID());
        target.setData(WitchModAttachments.SOCIAL_OUTCAST_ACTIVE, -1);
        target.setData(WitchModAttachments.SOCIAL_OUTCAST_REVEALED, List.of());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (target.getData(WitchModAttachments.SOCIAL_OUTCAST_ACTIVE) < 0) {
            target.setData(WitchModAttachments.SOCIAL_OUTCAST_ACTIVE, 1);  // self heal after relog
        }
        watchForReveals(target);
        expireReveals(target);
    }

    /** discovery fires the moment someone actually pops into view */
    private void watchForReveals(ServerPlayer target) {
        double reveal = Config.OUTCAST_REVEAL_DISTANCE.get();
        Set<Integer> nowInRange = new HashSet<>();
        for (LivingEntity nearby : target.serverLevel().getEntitiesOfClass(LivingEntity.class,
                target.getBoundingBox().inflate(reveal), CurseSocialOutcast::isHideable)) {
            if (nearby != target && nearby.distanceToSqr(target) <= reveal * reveal) {
                nowInRange.add(nearby.getId());
            }
        }
        Set<Integer> before = IN_RANGE.put(target.getUUID(), nowInRange);
        if (before == null) {
            return;  // first sweep, nothing to compare yet
        }
        for (int id : nowInRange) {
            if (!before.contains(id)) {
                markDiscoveredByVictim(target);
                return;
            }
        }
    }

    private static void expireReveals(ServerPlayer target) {
        Map<Integer, Long> reveals = REVEALED.get(target.getUUID());
        if (reveals == null || reveals.isEmpty()) {
            return;
        }
        long now = target.level().getGameTime();
        boolean changed = false;
        Iterator<Map.Entry<Integer, Long>> it = reveals.entrySet().iterator();
        while (it.hasNext()) {
            if (now >= it.next().getValue()) {
                it.remove();
                changed = true;
            }
        }
        if (changed) {
            push(target, reveals);
        }
    }

    /** the same rule the client uses so they never disagree */
    public static boolean isHideable(Entity entity) {
        return entity instanceof Player
                || (entity instanceof Villager && Config.OUTCAST_HIDES_VILLAGERS.get());
    }

    public static void onDamagedBy(ServerPlayer victim, Entity attacker) {
        if (!(attacker instanceof Player) && !(attacker instanceof Villager)) {
            return;
        }
        Map<Integer, Long> reveals = REVEALED.computeIfAbsent(victim.getUUID(), key -> new HashMap<>());
        long until = victim.level().getGameTime() + Config.OUTCAST_DAMAGE_REVEAL_TICKS.get();
        Long previous = reveals.put(attacker.getId(), until);
        if (previous == null) {
            push(victim, reveals);  // only resync when the set changes
        }
    }

    private static void push(ServerPlayer victim, Map<Integer, Long> reveals) {
        victim.setData(WitchModAttachments.SOCIAL_OUTCAST_REVEALED, new ArrayList<>(reveals.keySet()));
    }

    /** the source entity, so an arrow reveals the archer */
    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        if (event.getSource().getEntity() != null) {
            onDamagedBy(self, event.getSource().getEntity());
        }
    }

    /** an outcast only reads chat from people close by */
    @SubscribeEvent
    static void onAnyChat(ServerChatEvent event) {
        ServerPlayer sender = event.getPlayer();
        net.minecraft.server.MinecraftServer server = sender.getServer();
        if (server == null) {
            return;
        }
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.stream().noneMatch(p -> p != sender && EffectManager.isActive(p, Curses.SOCIAL_OUTCAST))) {
            return;  // nobody's outcast, let vanilla handle chat
        }
        event.setCanceled(true);
        net.minecraft.network.chat.Component normal =
                net.minecraft.network.chat.Component.translatable("chat.type.text", sender.getDisplayName(), event.getMessage());
        net.minecraft.network.chat.Component muffled = net.minecraft.network.chat.Component
                .literal("Someone says something...")
                .withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC);
        double reveal = Config.OUTCAST_REVEAL_DISTANCE.get();
        for (ServerPlayer recipient : players) {
            boolean muffle = recipient != sender
                    && EffectManager.isActive(recipient, Curses.SOCIAL_OUTCAST)
                    && (recipient.level() != sender.level() || recipient.distanceTo(sender) > reveal);
            recipient.sendSystemMessage(muffle ? muffled : normal);
        }
    }
}
