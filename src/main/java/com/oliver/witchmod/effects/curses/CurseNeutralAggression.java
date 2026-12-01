package com.oliver.witchmod.effects.curses;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;

/**
 * every creature that'd normally leave you alone has decided today's not that day. anything neutral nearby turns on
 * you. uses vanilla's neutralmob interface, plus spiders
 */
public final class CurseNeutralAggression extends Effect {
    public CurseNeutralAggression() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 25, () -> Items.SPIDER_EYE);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (!EffectUtil.every(ticksRemaining, Config.NEUTRAL_AGGRO_CHECK_INTERVAL.get())) {
            return;
        }
        ServerLevel level = target.serverLevel();
        AABB area = target.getBoundingBox().inflate(Config.NEUTRAL_AGGRO_RADIUS.get());
        boolean turned = false;

        for (Mob mob : level.getEntitiesOfClass(Mob.class, area, CurseNeutralAggression::isNeutral)) {
            if (!Config.NEUTRAL_AGGRO_TURNS_OWN_PETS.get()
                    && mob instanceof TamableAnimal tamable && tamable.isOwnedBy(target)) {
                continue;
            }
            if (mob instanceof NeutralMob neutral) {
                if (neutral.isAngryAt(target) && mob.getTarget() == target) {
                    continue;  // already after you, leave its timer
                }
                neutral.setPersistentAngerTarget(target.getUUID());
                neutral.startPersistentAngerTimer();
            } else if (mob.getTarget() == target) {
                continue;
            }
            mob.setTarget(target);
            turned = true;
        }

        if (turned) {
            markDiscoveredByVictim(target);
        }
    }

    /** neutralmob plus spiders, which vanilla handles differently */
    private static boolean isNeutral(Mob mob) {
        return mob.isAlive() && (mob instanceof NeutralMob || mob instanceof Spider);
    }
}
