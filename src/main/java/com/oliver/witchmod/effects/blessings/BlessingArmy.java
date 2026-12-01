package com.oliver.witchmod.effects.blessings;

import java.util.Map;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import com.oliver.witchmod.data.EffectState;

/**
 * nearby hostile mobs do not attack you and all aggro on attackers nearby. targeting you gets vetoed at the source so
 * their goals never lock on, clearing it after just made them flicker
 */
public final class BlessingArmy extends Effect {
    private static final Map<UUID, Integer> DEFEND_TARGET = EffectState.session("army/defend_target");
    private static final Map<UUID, Long> DEFEND_UNTIL = EffectState.session("army/defend_until");

    public BlessingArmy() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 35, () -> Items.SHIELD);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    public static void markDefend(ServerPlayer defender, Entity attacker) {
        DEFEND_TARGET.put(defender.getUUID(), attacker.getId());
        DEFEND_UNTIL.put(defender.getUUID(),
                defender.serverLevel().getGameTime() + Config.ARMY_DEFEND_DURATION.get());
    }

    @Override
    public void onRemove(ServerPlayer target) {
        DEFEND_TARGET.remove(target.getUUID());
        DEFEND_UNTIL.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (!EffectUtil.every(ticksRemaining, Config.ARMY_CHECK_INTERVAL.get())) {
            return;
        }
        ServerLevel level = target.serverLevel();
        double radius = Config.ARMY_RADIUS.get();
        AABB area = target.getBoundingBox().inflate(radius);

        Entity quarry = currentQuarry(level, target);

        boolean sameTypeExcluded = Config.ARMY_SAME_TYPE_EXCLUDED.get();
        for (Mob mob : level.getEntitiesOfClass(Mob.class, area, BlessingArmy::isConscriptable)) {
            if (quarry instanceof LivingEntity livingQuarry && quarry.isAlive() && quarry != mob
                    && !(sameTypeExcluded && mob.getType() == quarry.getType())) {
                // swarm whatever hit you, re-aimed each sweep so it sticks
                mob.setTarget(livingQuarry);
            } else if (mob.getTarget() == target) {
                // keep them off me.!
                mob.setTarget(null);
            }

            // discovery: a hostile in its normal range and in view
            double normalRange = mob.getAttribute(Attributes.FOLLOW_RANGE) != null
                    ? mob.getAttributeValue(Attributes.FOLLOW_RANGE) : 16.0;
            if (mob.getTarget() != target
                    && Math.sqrt(mob.distanceToSqr(target)) <= normalRange
                    && mob.hasLineOfSight(target)) {
                markDiscoveredByVictim(target);
            }
        }
    }

    private static Entity currentQuarry(ServerLevel level, ServerPlayer defender) {
        Long until = DEFEND_UNTIL.get(defender.getUUID());
        if (until == null || level.getGameTime() > until) {
            return null;
        }
        Integer id = DEFEND_TARGET.get(defender.getUUID());
        return id == null ? null : level.getEntity(id);
    }

    // hostile monsters that aren't neutral, the ones army actually bosses about. funny names
    public static boolean isConscriptable(Mob mob) {
        return mob.getType().getCategory() == MobCategory.MONSTER && !(mob instanceof NeutralMob);
    }

    @Override
    public void onTargeted(ServerPlayer self, LivingEntity by, LivingChangeTargetEvent event) {
        double radius = Config.ARMY_RADIUS.get();
        if (by instanceof Mob mob && isConscriptable(mob) && mob.distanceToSqr(self) <= radius * radius) {
            event.setCanceled(true);
        }
    }

    /** pacified hostiles are neutral so their damage gets cancelled */
    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        Entity attacker = event.getSource().getEntity();
        if (attacker == null || attacker == self) {
            return;
        }
        if (attacker instanceof Mob mob && isConscriptable(mob)) {
            event.setCanceled(true);
            return;
        }
        markDefend(self, attacker);
    }
}
