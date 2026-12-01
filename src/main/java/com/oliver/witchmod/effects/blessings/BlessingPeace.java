package com.oliver.witchmod.effects.blessings;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.effects.Blessings;
import com.oliver.witchmod.data.EffectManager;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import com.oliver.witchmod.WitchMod;

/**
 * the world leaves you alone, the exact opposite of popularity. far fewer hostile spawns near you and mobs only notice
 * you up close
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class BlessingPeace extends Effect {
    public BlessingPeace() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 21, () -> Items.POPPY);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (!EffectUtil.every(ticksRemaining, Config.PEACE_CHECK_INTERVAL.get())) {
            return;
        }
        ServerLevel level = target.serverLevel();
        double radius = Config.PEACE_RADIUS.get();
        double detectionMult = Config.PEACE_DETECTION_MULT.get();
        AABB area = target.getBoundingBox().inflate(radius);

        for (Mob mob : level.getEntitiesOfClass(Mob.class, area,
                m -> m.getType().getCategory() == MobCategory.MONSTER)) {
            double normalRange = mob.getAttribute(Attributes.FOLLOW_RANGE) != null
                    ? mob.getAttributeValue(Attributes.FOLLOW_RANGE) : 16.0;
            double reducedRange = normalRange * detectionMult;
            double dist = Math.sqrt(mob.distanceToSqr(target));

            // aggro from beyond the shrunken range gets dropped
            if (mob.getTarget() == target && dist > reducedRange) {
                mob.setTarget(null);
            }

            // discovery: a hostile in normal range, in view, that still isnt bothering
            if (dist <= normalRange && dist > reducedRange
                    && mob.getTarget() != target && mob.hasLineOfSight(target)) {
                markDiscoveredByVictim(target);
            }
        }
    }

    @SubscribeEvent
    static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        MobSpawnType type = event.getSpawnType();
        if (type != MobSpawnType.NATURAL && type != MobSpawnType.CHUNK_GENERATION) {
            return;
        }
        if (event.getEntity().getType().getCategory() != MobCategory.MONSTER) {
            return;
        }
        Player nearby = event.getLevel().getNearestPlayer(event.getX(), event.getY(), event.getZ(),
                Config.PEACE_RADIUS.get(),
                e -> e instanceof ServerPlayer sp && EffectManager.isActive(sp, Blessings.PEACE));
        if (nearby != null && event.getEntity().getRandom().nextDouble() >= Config.PEACE_SPAWN_RATE_MULT.get()) {
            event.setSpawnCancelled(true);  // only some get through
        }
    }
}
