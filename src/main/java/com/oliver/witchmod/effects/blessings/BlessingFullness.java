package com.oliver.witchmod.effects.blessings;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectState;

/**
 * you just never get that hungry. hunger and saturation drain way slower. there's no event to scale hunger drain so
 * this watches the values every tick and refunds most of whatever dropped
 */
public final class BlessingFullness extends Effect {
    private record Snapshot(int food, float saturation, float foodDebt) {}

    private static final Map<UUID, Snapshot> STATE = EffectState.session("fullness/state");

    public BlessingFullness() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.BREAD);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        FoodData food = target.getFoodData();
        STATE.put(target.getUUID(), new Snapshot(food.getFoodLevel(), food.getSaturationLevel(), 0.0F));
    }

    @Override
    public void onRemove(ServerPlayer target) {
        STATE.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        UUID id = target.getUUID();
        FoodData fd = target.getFoodData();
        int food = fd.getFoodLevel();
        float sat = fd.getSaturationLevel();

        Snapshot prev = STATE.get(id);
        if (prev == null) {
            // missing (relog etc), reseed and wait a tick
            STATE.put(id, new Snapshot(food, sat, 0.0F));
            return;
        }

        double rate = Config.FULLNESS_DRAIN_RATE.get();
        float debt = prev.foodDebt();
        boolean slowed = false;

        // saturation dropped, refund most of it
        if (sat < prev.saturation()) {
            float drop = prev.saturation() - sat;
            sat = Math.min(food, sat + drop * (float) (1.0 - rate));
            fd.setSaturation(sat);
            slowed = true;
        }

        // food dropped, undo it and bank the debt, release it slowly
        if (food < prev.food()) {
            int drop = prev.food() - food;
            food = prev.food();
            debt += drop;
            float threshold = rate > 0.0 ? (float) (1.0 / rate) : Float.MAX_VALUE;
            while (debt >= threshold && food > 0) {
                food -= 1;
                debt -= threshold;
            }
            fd.setFoodLevel(food);
            slowed = true;
        }

        if (slowed) {
            markDiscoveredByVictim(target);
        }
        STATE.put(id, new Snapshot(food, sat, debt));
    }
}
