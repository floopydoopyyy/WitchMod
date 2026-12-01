package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.data.WitchModDamageTypes;
import com.oliver.witchmod.data.WitchModMobEffects;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import com.oliver.witchmod.data.EffectManager;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * a second bar to keep topped up. like hunger but almost all about activity: standing about barely touches it,
 * sprinting, swimming, mining and fighting drain it fast. the point is to stop someone being very busy. drink water to
 * fill it, from bottles or straight from the world if you're brave
 */
public final class CurseThirstMeter extends Effect {
    /** accumulated thirst exhaustion, like vanilla's hunger */
    private static final Map<UUID, Float> EXHAUSTION = EffectState.saved("thirst_meter/exhaustion", Codec.FLOAT);
    /** hidden saturation, spent before the bar like hunger's */
    private static final Map<UUID, Float> SATURATION = EffectState.saved("thirst_meter/saturation", Codec.FLOAT);
    /** points burned while already low, that's what brings on dehydration */
    private static final Map<UUID, Integer> STRAIN = EffectState.saved("thirst_meter/strain", Codec.INT);

    public CurseThirstMeter() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 17, () -> Items.POTION);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.THIRST, Config.THIRST_MAX.get());
        EXHAUSTION.put(target.getUUID(), 0.0F);
        SATURATION.put(target.getUUID(), 0.0F);
        STRAIN.put(target.getUUID(), 0);
        markDiscoveredByVictim(target);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.THIRST, -1);  // -1 hides the bar
        EXHAUSTION.remove(target.getUUID());
        SATURATION.remove(target.getUUID());
        STRAIN.remove(target.getUUID());
        target.removeEffect(WitchModMobEffects.DEHYDRATION);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        int thirst = target.getData(WitchModAttachments.THIRST);
        if (thirst < 0) {
            target.setData(WitchModAttachments.THIRST, Config.THIRST_MAX.get());  // self heal after relog
            return;
        }
        // frozen in creative and spectator, like the hud
        if (target.isCreative() || target.isSpectator()) {
            return;
        }

        applyHeatDehydration(target);
        thirst = drain(target, thirst);
        tickFullBonus(target, thirst);

        if (thirst <= 0 && target.tickCount % Config.THIRST_EMPTY_DAMAGE_INTERVAL.get() == 0) {
            // no difficulty check on purpose, dying of thirst happens on peaceful too
            target.hurt(WitchModDamageTypes.dehydration(target.level()),
                    Config.THIRST_EMPTY_DAMAGE.get().floatValue());
        }
    }

    private static int drain(ServerPlayer target, int thirst) {
        double amount = Config.THIRST_IDLE_DRAIN.get();
        if (target.isSprinting() || target.isSwimming()) {
            amount += Config.THIRST_SPRINT_DRAIN.get();
        } else if (target.walkDist - target.walkDistO > 0.01F) {
            amount += Config.THIRST_WALK_DRAIN.get();
        }
        if (target.hasEffect(WitchModMobEffects.DEHYDRATION)) {
            amount *= Config.THIRST_DEHYDRATION_MULT.get();
        }
        return spend(target, (float) amount, thirst);
    }

    /** mirrors fooddata.tick */
    private static int spend(ServerPlayer target, float amount, int thirst) {
        UUID id = target.getUUID();
        float total = EXHAUSTION.getOrDefault(id, 0.0F) + amount;
        float perPoint = Config.THIRST_EXHAUSTION_PER_POINT.get().floatValue();
        float saturation = SATURATION.getOrDefault(id, 0.0F);

        while (total >= perPoint) {
            total -= perPoint;
            if (saturation > 0.0F) {
                saturation = Math.max(0.0F, saturation - 1.0F);  // saturation absorbs it
                continue;
            }
            if (thirst <= 0) {
                break;
            }
            thirst--;
            // burning through it while already low is overexertion
            if (thirst <= Config.THIRST_MAX.get() / 2) {
                int strain = STRAIN.merge(id, 1, Integer::sum);
                if (strain >= Config.THIRST_ACTIVITY_DEHYDRATION_THRESHOLD.get()) {
                    STRAIN.put(id, 0);
                    applyDehydration(target);
                }
            }
        }
        EXHAUSTION.put(id, total);
        SATURATION.put(id, saturation);
        target.setData(WitchModAttachments.THIRST, thirst);
        return thirst;
    }

    /** vanilla regen rewards a full stomach, this adds a bit for a full bar too */
    private static void tickFullBonus(ServerPlayer target, int thirst) {
        if (thirst < Config.THIRST_MAX.get()
                || target.getFoodData().getFoodLevel() < 20
                || target.getHealth() >= target.getMaxHealth()) {
            return;
        }
        if (target.tickCount % Config.THIRST_FULL_BONUS_HEAL_INTERVAL.get() == 0) {
            target.heal(Config.THIRST_FULL_BONUS_HEAL.get().floatValue());
        }
    }

    public static void onStrenuousAction(ServerPlayer target) {
        int thirst = target.getData(WitchModAttachments.THIRST);
        if (thirst >= 0) {
            spend(target, Config.THIRST_ACTION_DRAIN.get().floatValue(), thirst);
        }
    }

    private static void applyHeatDehydration(ServerPlayer target) {
        float temperature = target.level().getBiome(target.blockPosition()).value().getBaseTemperature();
        if (temperature >= Config.THIRST_HOT_BIOME_TEMPERATURE.get()) {
            applyDehydration(target);
        }
    }

    public static void applyDehydration(ServerPlayer target) {
        // visible=false kills the particles, showicon keeps it readable
        target.addEffect(new MobEffectInstance(WitchModMobEffects.DEHYDRATION,
                Config.THIRST_DEHYDRATION_DURATION.get(), 0, false, false, true));
    }

    // refills

    public static void onConsumed(ServerPlayer target, ItemStack stack) {
        int thirst = target.getData(WitchModAttachments.THIRST);
        if (thirst < 0) {
            return;
        }
        int restore = restoreFor(stack);
        if (restore > 0) {
            restore(target, restore);
        }
    }

    /** food categories reuse the allergic split */
    private static int restoreFor(ItemStack stack) {
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null) {
            boolean plainWater = potion.is(Potions.WATER);
            return plainWater ? Config.THIRST_RESTORE_WATER_BOTTLE.get() : Config.THIRST_RESTORE_POTION.get();
        }
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food == null) {
            return 0;
        }
        boolean meat = stack.is(ItemTags.MEAT);
        boolean magic = !food.effects().isEmpty();
        if (meat) {
            // raw meat still has moisture, cooked's dry
            return isCooked(stack) ? Config.THIRST_RESTORE_OTHER_FOOD.get()
                    : Config.THIRST_RESTORE_RAW_FOOD.get();
        }
        if (!magic) {
            return Config.THIRST_RESTORE_NATURAL_FOOD.get();
        }
        return Config.THIRST_RESTORE_OTHER_FOOD.get();
    }

    /** no vanilla "is cooked" flag, so read the registry name */
    private static boolean isCooked(ItemStack stack) {
        String path = stack.getItemHolder().unwrapKey()
.map(key -> key.location().getPath()).orElse("");
        return path.startsWith("cooked_") || path.contains("_cooked") || path.equals("dried_kelp");
    }

    /** untreated water from a pond, cauldron or (regrettably) a sponge. generous but risky */
    public static boolean drinkFromWorld(ServerPlayer target, InteractionHand hand) {
        int thirst = target.getData(WitchModAttachments.THIRST);
        if (thirst < 0 || thirst >= Config.THIRST_MAX.get()) {
            return false;
        }
        restore(target, Config.THIRST_RESTORE_RAW_WATER.get());
        target.swing(hand, true);  // true = everyone sees the swing
        target.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.6F, 1.0F);

        if (target.getRandom().nextInt(100) < Config.THIRST_RAW_WATER_RISK.get()) {
            if (target.getRandom().nextBoolean()) {
                target.addEffect(new MobEffectInstance(MobEffects.POISON, 120, 0, false, true, true));
            } else {
                applyDehydration(target);  // untreated water making it worse, the crueller outcome
            }
        }
        return true;
    }

    public static boolean drinkHoly(ServerPlayer target, InteractionHand hand) {
        int thirst = target.getData(WitchModAttachments.THIRST);
        if (thirst < 0 || thirst >= Config.THIRST_MAX.get()) {
            return false;
        }
        restore(target, Config.THIRST_RESTORE_RAW_WATER.get());
        target.swing(hand, true);
        target.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.6F, 1.0F);
        return true;
    }

    /** restores points and the hidden saturation, so the bar doesnt drop the moment you stop */
    private static void restore(ServerPlayer target, int points) {
        int max = Config.THIRST_MAX.get();
        int updated = Math.min(max, target.getData(WitchModAttachments.THIRST) + points);
        target.setData(WitchModAttachments.THIRST, updated);

        UUID id = target.getUUID();
        float gained = points * Config.THIRST_SATURATION_PER_POINT.get().floatValue();
        // capped at the bar, like vanilla caps saturation at food
        float capped = Math.min(updated, SATURATION.getOrDefault(id, 0.0F) + gained);
        SATURATION.put(id, capped);
    }

    /** low enough to work around vanilla's full hunger eating block */
    public static boolean wantsToDrink(ServerPlayer target) {
        int thirst = target.getData(WitchModAttachments.THIRST);
        return thirst >= 0 && thirst < Config.THIRST_MAX.get();
    }

    @Override
    public void onBlockBreak(ServerPlayer self, BlockEvent.BreakEvent event) {
        onStrenuousAction(self);
    }

    @Override
    public void onUseFinish(ServerPlayer self, LivingEntityUseItemEvent.Finish event) {
        onConsumed(self, event.getItem());
    }

    @Override
    public void onRightClickBlock(ServerPlayer self, PlayerInteractEvent.RightClickBlock event) {
        if (consumedByThirst(self, event.getHand())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    @Override
    public void onRightClickItem(ServerPlayer self, PlayerInteractEvent.RightClickItem event) {
        if (consumedByThirst(self, event.getHand())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    /** drinking from a source and eating while full, vanilla blocks both so they're handled here */
    private static boolean consumedByThirst(ServerPlayer player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food != null && !player.canEat(false) && wantsToDrink(player)) {
            player.startUsingItem(hand);
            return true;
        }

        // only with a free hand so it never eats a real item use
        if (!stack.isEmpty()) {
            return false;
        }
        HitResult hit = player.pick(player.blockInteractionRange(), 0.0F, true);  // true = clip fluids
        if (hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        BlockPos pos = ((BlockHitResult) hit).getBlockPos();
        Level level = player.level();
        BlockState state = level.getBlockState(pos);

        if (state.getBlock() instanceof LayeredCauldronBlock
                && state.getValue(LayeredCauldronBlock.LEVEL) > 0
                && drinkFromWorld(player, hand)) {
            LayeredCauldronBlock.lowerFillLevel(state, level, pos);
            return true;
        }
        // deeply unpleasant, entirely allowed
        if (state.is(Blocks.WET_SPONGE) && drinkFromWorld(player, hand)) {
            level.setBlockAndUpdate(pos, Blocks.SPONGE.defaultBlockState());
            level.playSound(null, pos, SoundEvents.WET_SPONGE_DRIES, SoundSource.BLOCKS, 1.0F, 1.0F);
            return true;
        }
        // holy water: a clean drink that also washes time off your effects
        if (com.oliver.witchmod.blocks.HolyWater.isProtectingFluidAt(level, pos) && drinkHoly(player, hand)) {
            EffectManager.reduceAllDurations(player, Config.HOLY_WATER_DRINK_DRAIN_TICKS.get());
            player.serverLevel().sendParticles(ParticleTypes.END_ROD,
                    player.getX(), player.getEyeY() - 0.2, player.getZ(), 8, 0.18, 0.18, 0.18, 0.01);
            return true;
        }
        if (level.getFluidState(pos).is(FluidTags.WATER)) {
            return drinkFromWorld(player, hand);
        }
        return false;
    }
}
