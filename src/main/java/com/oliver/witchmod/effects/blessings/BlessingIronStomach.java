package com.oliver.witchmod.effects.blessings;

import java.util.Map;
import java.util.Set;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.Config;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * cast iron guts. eat the gross foods with no downside and get more out of them than anyone else. also eats some things
 * that arent technically food
 */
public final class BlessingIronStomach extends Effect {
    /** the vanilla foods with downsides, curated */
    public static final Set<Item> BAD_FOODS = Set.of(
            Items.ROTTEN_FLESH, Items.CHICKEN, Items.PUFFERFISH, Items.POISONOUS_POTATO, Items.SPIDER_EYE);

    /** normally inedible stuff you can stomach, and how much it fills */
    public static final Map<Item, Integer> EXTRA_FOODS = Map.of(
            Items.GLISTERING_MELON_SLICE, 6,
            Items.FERMENTED_SPIDER_EYE, 6,
            Items.EGG, 1,
            Items.SUGAR, 1,
            Items.SUGAR_CANE, 2,
            Items.RED_MUSHROOM, 2,
            Items.BROWN_MUSHROOM, 2,
            Items.NETHER_WART, 4,
            Items.COCOA_BEANS, 1);

    public BlessingIronStomach() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.CHICKEN);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onUseFinish(ServerPlayer self, LivingEntityUseItemEvent.Finish event) {
        if (!BAD_FOODS.contains(event.getItem().getItem())) {
            return;
        }
        self.removeEffect(MobEffects.HUNGER);
        self.removeEffect(MobEffects.POISON);
        self.removeEffect(MobEffects.CONFUSION);
        FoodProperties food = event.getItem().get(DataComponents.FOOD);
        if (food != null) {
            int bonusNutrition = (int) Math.ceil(food.nutrition() * (Config.IRONSTOMACH_HUNGER_MULT.get() - 1.0));
            float bonusSaturationMod = (float) (food.saturation() * Config.IRONSTOMACH_SATURATION_MULT.get());
            if (bonusNutrition > 0) {
                self.getFoodData().eat(bonusNutrition, bonusSaturationMod);
            }
        }
        markDiscoveredByVictim(self);
    }

    @Override
    public void onRightClickItem(ServerPlayer self, PlayerInteractEvent.RightClickItem event) {
        ItemStack stack = event.getItemStack();
        Integer hunger = EXTRA_FOODS.get(stack.getItem());
        if (hunger == null) {
            return;
        }
        boolean melon = stack.is(Items.GLISTERING_MELON_SLICE);
        if (self.getFoodData().getFoodLevel() >= 20 && !melon) {
            return;  // full and nothing to gain, leave it
        }
        self.getFoodData().eat(hunger, hunger * Config.IRONSTOMACH_EXTRA_SATURATION.get().floatValue());
        if (melon) {
            self.addEffect(new MobEffectInstance(MobEffects.REGENERATION,
                    Config.IRONSTOMACH_MELON_REGEN_SECONDS.get() * 20,
                    Config.IRONSTOMACH_MELON_REGEN_LEVEL.get() - 1));
        }
        ItemStack particleItem = stack.copyWithCount(1);  // before consuming so the crunch shows the right item
        stack.consume(1, self);
        self.swing(event.getHand());
        ServerLevel level = self.serverLevel();
        level.playSound(null, self.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.9F, 1.0F);
        level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, particleItem),
                self.getX(), self.getEyeY() - 0.2, self.getZ(), 8, 0.2, 0.15, 0.2, 0.05);
        markDiscoveredByVictim(self);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }
}
