package com.oliver.witchmod.effects.curses;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.effects.Curses;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import com.oliver.witchmod.WitchMod;

/**
 * you go off when you go down. dying detonates you properly, a real explosion. queued a tick so your drops are real
 * entities first and the blast scatters them
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class CurseExplosive extends Effect {
    private static final List<PendingBlast> PENDING = new ArrayList<>();

    private record PendingBlast(ServerPlayer player, ServerLevel level, Vec3 pos, long fireAt) {}

    public CurseExplosive() {
        super(EffectCategory.CURSE, EffectCostTier.MAJOR, 65, () -> Items.GUNPOWDER);
    }

    /** you find out by dying, hard to miss */
    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    public static void onDeath(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        PENDING.add(new PendingBlast(player, level, player.position(),
                level.getGameTime() + Config.EXPLOSIVE_DELAY_TICKS.get()));
        Curses.EXPLOSIVE.value().markDiscoveredByVictim(player);
    }

    public static void tickPending() {
        if (PENDING.isEmpty()) {
            return;
        }
        PENDING.removeIf(blast -> {
            if (blast.level().getGameTime() < blast.fireAt()) {
                return false;
            }
            // the dying player stays the source so the kill's theirs
            float power = Config.EXPLOSIVE_POWER.get().floatValue();
            blast.level().explode(blast.player(), blast.pos().x, blast.pos().y, blast.pos().z,
                    power, Config.EXPLOSIVE_CREATES_FIRE.get(),
                    Level.ExplosionInteraction.MOB);  // mob = vanilla's mobgriefing gate
            knockup(blast.level(), blast.pos(), power);
            return true;
        });
    }

    private static void knockup(ServerLevel level, Vec3 centre, float power) {
        double knockup = Config.EXPLOSIVE_KNOCKUP.get();
        if (knockup <= 0.0) {
            return;
        }
        double radius = power * 2.0;  // vanilla's knockback reach for this power
        AABB box = new AABB(centre.x - radius, centre.y - radius, centre.z - radius,
                centre.x + radius, centre.y + radius, centre.z + radius);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box)) {
            double falloff = 1.0 - Math.sqrt(e.distanceToSqr(centre)) / radius;
            if (falloff <= 0.0) {
                continue;
            }
            e.setDeltaMovement(e.getDeltaMovement().add(0.0, knockup * falloff, 0.0));
            e.hurtMarked = true;  // or the velocity never reaches the client
        }
    }

    @Override
    public void onDeath(ServerPlayer self, LivingDeathEvent event) {
        onDeath(self);
    }

    /** by now the drops are real, so the blast throws them */
    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        tickPending();
    }
}
