package com.oliver.witchmod.effects.blessings;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectManager;
import com.oliver.witchmod.effects.Blessings;
import com.oliver.witchmod.entities.TaxManEntity;
import com.oliver.witchmod.entities.WitchModEntities;
import com.oliver.witchmod.data.EffectState;

/**
 * the tax man but he owes you. he turns up, drops off everything the tax bank's confiscated and leaves. one delivery
 * and it's spent
 */
public final class BlessingPayday extends Effect {
    private static final class Watch {
        int idleTicks;
        Vec3 lastPos;
        @Nullable UUID entityId;
        boolean delivered;  // actually handed it over, vs vanishing on a relog first

        Watch(Vec3 pos) {
            this.lastPos = pos;
        }
    }

    private static final Map<UUID, Watch> WATCHES = EffectState.session("payday/watches");
    private static final double MOVE_EPSILON = 0.05;

    public BlessingPayday() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 35, () -> Items.GOLD_INGOT);
    }

    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> scryingDetail(ServerPlayer target) {
        Watch w = WATCHES.get(target.getUUID());
        if (w == null) {
            return java.util.Optional.of(net.minecraft.network.chat.Component.translatable("witchmod.scry.payday.pending"));
        }
        return java.util.Optional.of(net.minecraft.network.chat.Component.translatable(
                w.delivered ? "witchmod.scry.payday.paid" : "witchmod.scry.payday.enroute"));
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        WATCHES.put(target.getUUID(), new Watch(target.position()));
    }

    @Override
    public String debugForce(ServerPlayer target, String arg) {
        Watch watch = WATCHES.computeIfAbsent(target.getUUID(), k -> new Watch(target.position()));
        summonDelivery(target, watch);
        return "Payday: the Tax Man is on his way to pay you";
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        Watch watch = WATCHES.computeIfAbsent(target.getUUID(), k -> new Watch(target.position()));

        if (watch.entityId != null) {
            TaxManEntity taxMan = find(target, watch.entityId);
            if (taxMan != null) {
                if (taxMan.hasPaidOut()) {
                    if (!watch.delivered) {
                        Blessings.PAYDAY.get().markDiscoveredByVictim(target);
                    }
                    watch.delivered = true;
                }
                return;
            }
            // he's gone. paid out = spent, vanished first = try again
            if (watch.delivered) {
                EffectManager.remove(target, Blessings.PAYDAY);
            } else {
                watch.entityId = null;
            }
            return;
        }

        if (target.position().distanceTo(watch.lastPos) > MOVE_EPSILON) {
            watch.idleTicks = 0;
        } else {
            watch.idleTicks++;
        }
        watch.lastPos = target.position();

        if (watch.idleTicks >= Config.TAXMAN_IDLE_TICKS.get() && noHostilesNearby(target)) {
            summonDelivery(target, watch);
        }
    }

    @Override
    public void onRemove(ServerPlayer target) {
        Watch watch = WATCHES.remove(target.getUUID());
        if (watch != null && watch.entityId != null) {
            TaxManEntity taxMan = find(target, watch.entityId);
            if (taxMan != null && taxMan.isAlive() && !taxMan.hasPaidOut()) {
                taxMan.discard();  // cured before he arrived, nothing happened
            }
        }
    }

    private static boolean noHostilesNearby(ServerPlayer target) {
        double radius = Config.TAXMAN_SAFE_RADIUS.get();
        return target.serverLevel().getEntitiesOfClass(Mob.class,
                target.getBoundingBox().inflate(radius), m -> m instanceof Enemy).isEmpty();
    }

    private void summonDelivery(ServerPlayer recipient, Watch watch) {
        ServerLevel level = recipient.serverLevel();
        TaxManEntity taxMan = WitchModEntities.TAX_MAN.get().create(level);
        if (taxMan == null) {
            return;
        }
        Vec3 spot = walkInSpot(recipient);
        taxMan.moveTo(spot.x, spot.y, spot.z, recipient.getYRot() + 180.0F, 0.0F);
        taxMan.assignDelivery(recipient);
        level.addFreshEntity(taxMan);
        watch.entityId = taxMan.getUUID();
    }

    private static Vec3 walkInSpot(ServerPlayer recipient) {
        Vec3 forward = recipient.getLookAngle();
        Vec3 flat = new Vec3(forward.x, 0.0, forward.z).normalize().scale(6.0);
        return recipient.position().add(flat);
    }

    @Nullable
    private static TaxManEntity find(ServerPlayer anchor, UUID id) {
        return anchor.serverLevel().getEntity(id) instanceof TaxManEntity taxMan ? taxMan : null;
    }
}
