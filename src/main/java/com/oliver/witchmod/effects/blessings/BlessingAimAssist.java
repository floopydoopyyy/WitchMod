package com.oliver.witchmod.effects.blessings;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * console style aim assist, any weapon, any range. slows your view over a target and moves with it so tracking's easy.
 * never locks on, turn away and it lets go. the client does the actual work
 */
public final class BlessingAimAssist extends Effect {
    public BlessingAimAssist() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 50, () -> Items.CROSSBOW);
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.AIM_ASSIST_ACTIVE, 1);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.AIM_ASSIST_ACTIVE, -1);
    }

    /** found out the first time you swing or shoot with it */
    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onAttack(ServerPlayer self, Entity target, AttackEntityEvent event) {
        if (target instanceof LivingEntity) {
            markDiscoveredByVictim(self);
        }
    }

    @Override
    public void onProjectileLaunched(ServerPlayer self, Projectile projectile) {
        markDiscoveredByVictim(self);
    }

    @Override
    public String debugForce(ServerPlayer target, @Nullable String arg) {
        if (target.getData(WitchModAttachments.AIM_ASSIST_ACTIVE) < 0) {
            return "aim assist isn't active on " + target.getName().getString() + " (apply it first)";
        }
        markDiscoveredByVictim(target);
        return "aim assist is on (and discovered): put your crosshair on a mob and track it";
    }
}
