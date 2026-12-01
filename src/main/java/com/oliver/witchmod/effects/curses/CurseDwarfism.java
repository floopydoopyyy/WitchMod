package com.oliver.witchmod.effects.curses;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.effects.blessings.puppeteer.Puppets;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * you're half the man you were. half height, half health, and small enough the only sensible way about is climbing on
 * someone. attribute modifiers so nothing fights vanilla
 */
public final class CurseDwarfism extends Effect {
    private static final ResourceLocation SCALE_MODIFIER_ID = EffectUtil.modifierId("curse_dwarfism_scale");
    private static final ResourceLocation HEALTH_MODIFIER_ID = EffectUtil.modifierId("curse_dwarfism_health");

    public CurseDwarfism() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 20, () -> Items.TURTLE_EGG);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        shrink(target);
        markDiscoveredByVictim(target);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        // a puppet wears the mob's body, the shrink waits till you step out
        if (Puppets.isPuppet(target)) {
            clearModifiers(target);
            SizeCrisis.clear(target);
            return;
        }
        // size crisis synergy with giant: the oscillator owns the size
        if (com.oliver.witchmod.synergy.Synergies.SIZE_CRISIS.activeFor(target)) {
            SizeCrisis.tick(target);
            return;
        }
        shrink(target);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        clearModifiers(target);
        SizeCrisis.clear(target);  // end the oscillation cleanly
        target.stopRiding();
    }

    public static void clearModifiers(ServerPlayer target) {
        EffectUtil.removeModifier(target, Attributes.SCALE, SCALE_MODIFIER_ID);
        EffectUtil.removeModifier(target, Attributes.MAX_HEALTH, HEALTH_MODIFIER_ID);
    }

    private static void shrink(ServerPlayer target) {
        AttributeInstance scale = target.getAttribute(Attributes.SCALE);
        if (scale != null && !scale.hasModifier(SCALE_MODIFIER_ID)) {
            scale.addOrUpdateTransientModifier(new AttributeModifier(SCALE_MODIFIER_ID,
                    Config.DWARFISM_MODEL_SCALE.get() - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        AttributeInstance health = target.getAttribute(Attributes.MAX_HEALTH);
        if (health != null && !health.hasModifier(HEALTH_MODIFIER_ID)) {
            health.addOrUpdateTransientModifier(new AttributeModifier(HEALTH_MODIFIER_ID,
                    Config.DWARFISM_HEALTH_MULT.get() - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            // lowering max doesnt lower current, so clamp it
            if (target.getHealth() > target.getMaxHealth()) {
                target.setHealth(target.getMaxHealth());
            }
        }
    }

    public static boolean tryRide(ServerPlayer rider, Entity mount) {
        if (rider.isPassenger() || mount == rider) {
            return false;
        }
        boolean allowed = (mount instanceof Player && Config.DWARFISM_RIDE_PLAYERS.get())
                || (mount instanceof Villager && Config.DWARFISM_RIDE_VILLAGERS.get());
        if (!allowed) {
            return false;
        }
        // force=true, a player isnt normally a vehicle
        return rider.startRiding(mount, true);
    }

    /** cancelled when it works so a villager's trades dont open */
    @Override
    public void onInteract(ServerPlayer self, Entity target, PlayerInteractEvent.EntityInteract event) {
        if (tryRide(self, target)) {
            event.setCanceled(true);
        }
    }
}
