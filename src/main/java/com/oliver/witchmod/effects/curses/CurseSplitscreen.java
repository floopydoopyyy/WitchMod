package com.oliver.witchmod.effects.curses;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.tags.TagKey;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.bus.api.SubscribeEvent;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.EffectState;

/**
 * splitscreen. drags the nearest player into a shared console style split screen with you, with fake loading in and
 * out. open a sign and you both freeze, like on a real console
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class CurseSplitscreen extends Effect {
    /** server's the authority, the entity id attachment is just for the client */
    private static final Map<UUID, UUID> PAIR = EffectState.session("splitscreen/pair");
    private static final Map<UUID, Boolean> SIGN_EDITING = EffectState.session("splitscreen/sign_editing");

    public CurseSplitscreen() {
        super(EffectCategory.CURSE, EffectCostTier.MODERATE, 35, () -> Items.OAK_SIGN);
    }

    @Override
    public Optional<TagKey<Item>> sacrificialTag() {
        return Optional.of(ItemTags.SIGNS);  // any sign works
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onRemove(ServerPlayer target) {
        endSplit(target, resolve(target, PAIR.remove(target.getUUID())));
        SIGN_EDITING.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer victim, int ticksRemaining) {
        long now = victim.serverLevel().getGameTime();
        int phase = victim.getData(WitchModAttachments.SPLITSCREEN_PHASE);
        ServerPlayer partner = resolve(victim, PAIR.get(victim.getUUID()));
        double range = Config.SPLITSCREEN_RANGE.get();

        switch (phase) {
            case 0 -> {
                ServerPlayer found = nearestEligible(victim, range);
                if (found != null) {
                    beginTransition(victim, found, now, 1);
                }
            }
            case 1, 3 -> {
                if (now >= victim.getData(WitchModAttachments.SPLITSCREEN_LOAD_END)) {
                    if (phase == 1) {
                        setBoth(victim, partner, WitchModAttachments.SPLITSCREEN_PHASE, 2);
                    } else {
                        endSplit(victim, partner);
                        PAIR.remove(victim.getUUID());
                    }
                }
            }
            case 2 -> {
                // liveness checked against the partner entity, so a debug villager works too
                int partnerId = victim.getData(WitchModAttachments.SPLITSCREEN_PARTNER);
                Entity partnerEntity = partnerId >= 0 ? victim.serverLevel().getEntity(partnerId) : null;
                boolean gone = partnerEntity == null || !partnerEntity.isAlive() || partnerEntity.isRemoved()
                        || partnerEntity.level() != victim.level() || partnerEntity.distanceTo(victim) > range;
                if (gone) {
                    beginTransition(victim, partner, now, 3);
                    return;
                }
                if (partner != null) {
                    // a real partner: keep their side synced, ids change on relog
                    victim.setData(WitchModAttachments.SPLITSCREEN_PARTNER, partner.getId());
                    partner.setData(WitchModAttachments.SPLITSCREEN_PARTNER, victim.getId());
                    int lock = editing(victim) || editing(partner) ? 1 : 0;
                    setBoth(victim, partner, WitchModAttachments.SPLITSCREEN_SIGN_LOCK, lock);
                }
            }
            default -> { }
        }
    }

    private static void beginTransition(ServerPlayer victim, @Nullable ServerPlayer partner, long now, int phase) {
        if (phase == 1) {
            if (partner == null) {
                return;
            }
            PAIR.put(victim.getUUID(), partner.getUUID());
            victim.setData(WitchModAttachments.SPLITSCREEN_PARTNER, partner.getId());
            partner.setData(WitchModAttachments.SPLITSCREEN_PARTNER, victim.getId());
        }
        int min = Config.SPLITSCREEN_LOAD_MIN_TICKS.get();
        int max = Math.max(min, Config.SPLITSCREEN_LOAD_MAX_TICKS.get());
        long end = now + min + victim.getRandom().nextInt(max - min + 1);
        setBoth(victim, partner, WitchModAttachments.SPLITSCREEN_PHASE, phase);
        setBothLong(victim, partner, WitchModAttachments.SPLITSCREEN_LOAD_END, end);
    }

    private static void endSplit(ServerPlayer victim, @Nullable ServerPlayer partner) {
        for (ServerPlayer p : new ServerPlayer[]{victim, partner}) {
            if (p == null) {
                continue;
            }
            p.setData(WitchModAttachments.SPLITSCREEN_PHASE, 0);
            p.setData(WitchModAttachments.SPLITSCREEN_PARTNER, -1);
            p.setData(WitchModAttachments.SPLITSCREEN_SIGN_LOCK, 0);
            p.setData(WitchModAttachments.SPLITSCREEN_LOAD_END, Long.MIN_VALUE);
        }
    }

    @Nullable
    private static ServerPlayer nearestEligible(ServerPlayer victim, double range) {
        ServerPlayer best = null;
        double bd = range * range;
        for (ServerPlayer p : victim.serverLevel().getPlayers(p -> p != victim && p.isAlive() && !p.isSpectator()
                && p.getData(WitchModAttachments.SPLITSCREEN_PHASE) == 0)) {
            double d = p.distanceToSqr(victim);
            if (d <= bd) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    private static boolean editing(@Nullable ServerPlayer p) {
        return p != null && SIGN_EDITING.getOrDefault(p.getUUID(), false);
    }

    @Nullable
    private static ServerPlayer resolve(ServerPlayer any, @Nullable UUID id) {
        return id == null ? null : any.serverLevel().getServer().getPlayerList().getPlayer(id);
    }

    private static void setBoth(ServerPlayer a, @Nullable ServerPlayer b, java.util.function.Supplier<net.neoforged.neoforge.attachment.AttachmentType<Integer>> attr, int value) {
        a.setData(attr, value);
        if (b != null) {
            b.setData(attr, value);
        }
    }

    private static void setBothLong(ServerPlayer a, @Nullable ServerPlayer b, java.util.function.Supplier<net.neoforged.neoforge.attachment.AttachmentType<Long>> attr, long value) {
        a.setData(attr, value);
        if (b != null) {
            b.setData(attr, value);
        }
    }

    // hooks

    public static void reportSignEditing(ServerPlayer player, boolean editing) {
        SIGN_EDITING.put(player.getUUID(), editing);
    }

    /** damage on either one force-closes the shared sign */
    public static void onDamaged(ServerPlayer hurt) {
        if (hurt.getData(WitchModAttachments.SPLITSCREEN_PHASE) != 2
                || hurt.getData(WitchModAttachments.SPLITSCREEN_SIGN_LOCK) != 1) {
            return;
        }
        ServerPlayer partner = resolve(hurt, PAIR.get(hurt.getUUID()));
        if (partner == null) {
            // the hurt one might be the partner, find whoever points at them
            for (Map.Entry<UUID, UUID> e : PAIR.entrySet()) {
                if (hurt.getUUID().equals(e.getValue())) {
                    partner = resolve(hurt, e.getKey());
                    break;
                }
            }
        }
        long nonce = hurt.serverLevel().getGameTime() | 1L;
        for (ServerPlayer p : new ServerPlayer[]{hurt, partner}) {
            if (p == null) {
                continue;
            }
            SIGN_EDITING.put(p.getUUID(), false);
            p.setData(WitchModAttachments.SPLITSCREEN_SIGN_CLOSE, nonce);
            p.setData(WitchModAttachments.SPLITSCREEN_SIGN_LOCK, 0);
        }
    }

    // debug

    /** "villager" pairs you with the nearest villager for solo testing */
    @Override
    public String debugForce(ServerPlayer victim, @Nullable String arg) {
        long now = victim.serverLevel().getGameTime();
        if (arg != null && (arg.equalsIgnoreCase("exit") || arg.equalsIgnoreCase("off"))) {
            beginTransition(victim, resolve(victim, PAIR.get(victim.getUUID())), now, 3);
            return "exiting splitscreen";
        }
        boolean wantVillager = arg != null && arg.equalsIgnoreCase("villager");
        double range = Config.SPLITSCREEN_RANGE.get();
        if (!wantVillager) {
            ServerPlayer p = nearestEligible(victim, range);
            if (p != null) {
                beginTransition(victim, p, now, 1);
                return "entering splitscreen with " + p.getName().getString();
            }
        }
        // one sided split, only your client's set up
        Villager v = nearestVillager(victim, range);
        if (v == null) {
            return wantVillager ? "no villager within " + (int) range + " blocks" : "no player OR villager in range to pair with";
        }
        PAIR.remove(victim.getUUID());
        victim.setData(WitchModAttachments.SPLITSCREEN_PARTNER, v.getId());
        int min = Config.SPLITSCREEN_LOAD_MIN_TICKS.get();
        int max = Math.max(min, Config.SPLITSCREEN_LOAD_MAX_TICKS.get());
        victim.setData(WitchModAttachments.SPLITSCREEN_LOAD_END, now + min + victim.getRandom().nextInt(max - min + 1));
        victim.setData(WitchModAttachments.SPLITSCREEN_PHASE, 1);
        return "entering splitscreen with a villager (debug — your side only; you'll see its POV)";
    }

    @Override
    public java.util.List<String> debugArgs() {
        return java.util.List.of("villager", "exit");
    }

    @Nullable
    private static Villager nearestVillager(ServerPlayer victim, double range) {
        List<Villager> vs = victim.serverLevel().getEntitiesOfClass(Villager.class,
                victim.getBoundingBox().inflate(range), Entity::isAlive);
        Villager best = null;
        double bd = Double.MAX_VALUE;
        for (Villager v : vs) {
            double d = v.distanceToSqr(victim);
            if (d < bd) {
                bd = d;
                best = v;
            }
        }
        return best;
    }

    @SubscribeEvent
    static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            onDamaged(player);
        }
    }
}
