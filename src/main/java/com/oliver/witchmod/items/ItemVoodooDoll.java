package com.oliver.witchmod.items;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.PlayerEssenceData;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.data.WitchModDamageTypes;
import com.oliver.witchmod.data.WitchModDataComponents;

/**
 * a voodoo doll bound to a player, what happens to the doll happens to them. squeeze it, feed it, stab it, throw it,
 * set it on fire, the classics. it also points you toward them
 */
public final class ItemVoodooDoll extends BoundPlayerItem {
    public ItemVoodooDoll(Properties properties) {
        super(properties);
    }

    /** debug only, point the tracker at an entity for a bit */
    private static final java.util.Map<java.util.UUID, long[]> DEBUG_TRACK = new java.util.HashMap<>();

    public static void setDebugTrack(ServerPlayer holder, net.minecraft.world.entity.Entity target, int ticks) {
        DEBUG_TRACK.put(holder.getUUID(), new long[]{target.getId(), holder.tickCount + ticks});
    }

    /** tracker: a subtle mote pointing at the bound player while you hold it */
    @Override
    public void inventoryTick(ItemStack stack, Level level, net.minecraft.world.entity.Entity entity, int slot, boolean selected) {
        if (level.isClientSide() || !(entity instanceof ServerPlayer holder) || holder.tickCount % 8 != 0) {
            return;
        }
        net.minecraft.world.entity.Entity target = null;
        long[] dbg = DEBUG_TRACK.get(holder.getUUID());  // debug wins, works on an unbound doll too
        if (dbg != null) {
            if (holder.tickCount >= dbg[1]) {
                DEBUG_TRACK.remove(holder.getUUID());
            } else if (level instanceof ServerLevel sl) {
                target = sl.getEntity((int) dbg[0]);
            }
        }
        if (target == null) {
            if (!stack.has(WitchModDataComponents.BOUND_PLAYER)) {
                return;
            }
            var bound = stack.get(WitchModDataComponents.BOUND_PLAYER);
            target = bound == null ? null : holder.getServer().getPlayerList().getPlayer(bound.playerId());
        }
        if (target == null || target == holder || target.level() != holder.level()) {
            return;
        }
        double radius = Config.VOODOO_TRACK_RADIUS.get();
        net.minecraft.world.phys.Vec3 to = target.position().subtract(holder.position());
        double distSqr = to.lengthSqr();
        if (radius <= 0 || distSqr > radius * radius || distSqr < 1.0e-3) {
            return;
        }
        net.minecraft.world.phys.Vec3 dir = to.normalize();
        double y = holder.getY() + holder.getBbHeight() * 0.6;
        for (int i = 1; i <= 2; i++) {
            net.minecraft.world.phys.Vec3 p = holder.position().add(dir.scale(0.8 * i));
            holder.connection.send(new net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket(
                    ParticleTypes.WITCH, false, p.x, y, p.z, 0.02F, 0.02F, 0.02F, 0.0F, 1));
        }
    }

    // shared helpers

    public static ItemStack findBoundDoll(ServerPlayer caster) {
        for (ItemStack s : caster.getInventory().items) {
            if (s.getItem() instanceof ItemVoodooDoll && s.has(WitchModDataComponents.BOUND_PLAYER)) {
                return s;
            }
        }
        ItemStack off = caster.getOffhandItem();
        if (off.getItem() instanceof ItemVoodooDoll && off.has(WitchModDataComponents.BOUND_PLAYER)) {
            return off;
        }
        return ItemStack.EMPTY;
    }

    /** voodoo needs them online */
    public static ServerPlayer onlineTarget(ServerPlayer caster, ItemStack doll) {
        PlayerEssenceData bound = doll.get(WitchModDataComponents.BOUND_PLAYER);
        return bound == null ? null : caster.getServer().getPlayerList().getPlayer(bound.playerId());
    }

    public static void bind(ItemStack doll, PlayerEssenceData essence) {
        doll.set(WitchModDataComponents.BOUND_PLAYER, essence);
        doll.set(DataComponents.MAX_DAMAGE, Config.VOODOO_DOLL_DURABILITY.get());
        doll.set(DataComponents.DAMAGE, 0);
    }

    /** only a fraction ignores armour, the rest goes through it */
    public static void voodooHurt(ServerPlayer target, ServerPlayer caster, float base) {
        if (com.oliver.witchmod.data.EffectManager.isMagicProtected(target)) {
            com.oliver.witchmod.blocks.HolyWater.fizzle(target);  // holy water repels it
            return;
        }
        float unprotected = (float) (base * Config.VOODOO_UNPROTECTED_FRACTION.get());
        float protectedPart = base - unprotected;
        float armored = afterArmour(protectedPart, (float) target.getArmorValue(),
                (float) target.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        target.hurt(WitchModDamageTypes.voodoo(target.serverLevel(), caster), armored + unprotected);
        damageFx(target.serverLevel(), target);  // all feedback's fx and sound, no chat
    }

    public static void damageFx(ServerLevel level, ServerPlayer target) {
        level.playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.9F);
        level.playSound(null, target.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.35F, 1.6F);
        level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + 1.0, target.getZ(), 14, 0.3, 0.5, 0.3, 0.2);
        level.sendParticles(ParticleTypes.WITCH, target.getX(), target.getY() + 1.2, target.getZ(), 8, 0.3, 0.4, 0.3, 0.0);
    }

    public static void casterShake(ServerPlayer caster) {
        caster.setData(WitchModAttachments.VOODOO_SHAKE_END,
                caster.level().getGameTime() + Config.VOODOO_SHAKE_TICKS.get());
    }

    /** the client says the doll's being whipped about, disorient the victim a bit */
    public static void onShake(ServerPlayer caster) {
        ItemStack doll = findBoundDoll(caster);
        if (doll.isEmpty()) {
            return;
        }
        ServerPlayer target = onlineTarget(caster, doll);
        if (target == null) {
            return;
        }
        if (com.oliver.witchmod.data.EffectManager.isMagicProtected(target)) {
            com.oliver.witchmod.blocks.HolyWater.fizzle(target);
            return;
        }
        target.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 0, false, false, false));
    }

    /** vanilla's armour formula, copied so we dont depend on combatrules changing */
    private static float afterArmour(float damage, float armor, float toughness) {
        float f = 2.0F + toughness / 4.0F;
        float reduction = Mth.clamp(armor - damage / f, armor * 0.2F, 20.0F);
        return damage * (1.0F - reduction / 25.0F);
    }

    // active use

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide() || !(player instanceof ServerPlayer caster)) {
            // client only starts using if it'll be a squeeze, or the hold wouldnt register
            if (level.isClientSide() && stack.has(WitchModDataComponents.BOUND_PLAYER)
                    && player.getOffhandItem().isEmpty() && hand == InteractionHand.MAIN_HAND) {
                player.startUsingItem(hand);
                return InteractionResultHolder.consume(stack);
            }
            return InteractionResultHolder.success(stack);
        }

        ItemStack offhand = caster.getOffhandItem();

        // off-hand essence rebinds
        if (offhand.getItem() == WitchModItems.PLAYER_ESSENCE.get()) {
            PlayerEssenceData essence = offhand.get(WitchModDataComponents.BOUND_PLAYER);
            if (essence != null) {
                bind(stack, essence);
                offhand.shrink(1);
                ServerLevel sl = caster.serverLevel();
                sl.playSound(null, caster.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.2F);
                sl.sendParticles(ParticleTypes.WITCH, caster.getX(), caster.getY() + 1.2, caster.getZ(), 12, 0.3, 0.4, 0.3, 0.0);
                return InteractionResultHolder.success(stack);
            }
        }

        PlayerEssenceData bound = stack.get(WitchModDataComponents.BOUND_PLAYER);
        if (bound == null) {
            return InteractionResultHolder.fail(stack);  // unbound, nothing to do
        }

        // off-hand food feeds the victim
        FoodProperties food = offhand.get(DataComponents.FOOD);
        if (food != null) {
            return feed(caster, stack, offhand, bound, food);
        }

        // otherwise squeeze, on its cooldown
        if (caster.getCooldowns().isOnCooldown(this)) {
            caster.serverLevel().playSound(null, caster.blockPosition(), SoundEvents.NOTE_BLOCK_BASS.value(),
                    SoundSource.PLAYERS, 0.5F, 0.7F);
            return InteractionResultHolder.fail(stack);
        }
        caster.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    private InteractionResultHolder<ItemStack> feed(ServerPlayer caster, ItemStack doll, ItemStack offhand,
                                                    PlayerEssenceData bound, FoodProperties food) {
        ServerPlayer target = caster.getServer().getPlayerList().getPlayer(bound.playerId());
        if (target == null) {
            offlineFizzle(caster);
            return InteractionResultHolder.fail(doll);
        }
        if (com.oliver.witchmod.data.EffectManager.isMagicProtected(target)) {
            com.oliver.witchmod.blocks.HolyWater.fizzle(target);
            return InteractionResultHolder.fail(doll);
        }
        // just nutrition, never the food's effects
        target.getFoodData().eat(food.nutrition(), food.saturation());
        offhand.shrink(1);
        ServerLevel level = caster.serverLevel();
        level.playSound(null, target.blockPosition(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.7F, 1.1F);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, target.getX(), target.getY() + 1.0, target.getZ(), 8, 0.3, 0.4, 0.3, 0.0);
        int cost = Config.VOODOO_FEED_DOLL_COST.get();
        if (cost > 0) {
            doll.hurtAndBreak(cost, level, caster, it -> {});
        }
        return InteractionResultHolder.success(doll);
    }

    public static void fling(ServerPlayer target, net.minecraft.world.phys.Vec3 lookDir, double force, double up) {
        if (com.oliver.witchmod.data.EffectManager.isMagicProtected(target)) {
            com.oliver.witchmod.blocks.HolyWater.fizzle(target);
            return;
        }
        net.minecraft.world.phys.Vec3 flat = new net.minecraft.world.phys.Vec3(lookDir.x, 0, lookDir.z);
        if (flat.lengthSqr() < 1.0e-4) {
            flat = new net.minecraft.world.phys.Vec3(0, 0, 1);
        }
        flat = flat.normalize();
        target.push(flat.x * force, up, flat.z * force);
        target.hurtMarked = true;
        target.serverLevel().playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.9F);
        target.serverLevel().sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + 1.0, target.getZ(), 3, 0.2, 0.3, 0.2, 0.0);
    }

    public static void offlineFizzle(ServerPlayer caster) {
        caster.serverLevel().playSound(null, caster.blockPosition(), SoundEvents.FIRE_EXTINGUISH,
                SoundSource.PLAYERS, 0.5F, 0.7F);
        caster.serverLevel().sendParticles(ParticleTypes.SMOKE, caster.getX(), caster.getY() + 1.2, caster.getZ(), 6, 0.2, 0.2, 0.2, 0.0);
    }

    // squeeze (hold)

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 72000;  // held till released, driven from onusetick
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remainingUseDuration) {
        if (level.isClientSide() || !(entity instanceof ServerPlayer caster)) {
            return;
        }
        int interval = Config.VOODOO_SQUEEZE_TICK_INTERVAL.get();
        int elapsed = getUseDuration(stack, entity) - remainingUseDuration;
        if (elapsed <= 0 || elapsed % interval != 0) {
            return;
        }
        ServerPlayer target = onlineTarget(caster, stack);
        if (target == null) {
            caster.stopUsingItem();
            return;
        }
        int tier = elapsed / interval;
        float damage = (float) (Config.VOODOO_SQUEEZE_BASE_DAMAGE.get() + (tier - 1) * Config.VOODOO_SQUEEZE_RAMP.get());
        voodooHurt(target, caster, damage);
        int slowLevel = Math.min(3, tier / 2);
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, interval + 10, slowLevel, false, false, true));

        // squeezing costs you too, a jolt each click and a slow while holding
        casterShake(caster);
        caster.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, interval + 6,
                Config.VOODOO_SQUEEZE_SELF_SLOW.get(), false, false, false));

        ServerLevel sl = caster.serverLevel();
        // pitch rises with the tier so you hear it ramp
        sl.playSound(null, target.blockPosition(), SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS,
                0.8F, 0.8F + Math.min(1.2F, tier * 0.08F));
        sl.playSound(null, caster.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.5F, 1.4F);

        stack.hurtAndBreak(Config.VOODOO_SQUEEZE_DOLL_COST.get(), sl, caster, it -> caster.stopUsingItem());
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (!level.isClientSide() && entity instanceof ServerPlayer caster) {
            caster.getCooldowns().addCooldown(this, Config.VOODOO_SQUEEZE_COOLDOWN.get());
        }
    }

    // inventory pin (needle onto the doll in a slot)

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action,
                                            Player player, SlotAccess access) {
        if (action != ClickAction.SECONDARY || !(other.getItem() instanceof ItemNeedle)
                || !stack.has(WitchModDataComponents.BOUND_PLAYER)) {
            return false;
        }
        if (!(player instanceof ServerPlayer caster)) {
            return true;  // client just eats the click, server does the work
        }
        PlayerEssenceData bound = stack.get(WitchModDataComponents.BOUND_PLAYER);
        ServerPlayer target = caster.getServer().getPlayerList().getPlayer(bound.playerId());
        if (target == null) {
            offlineFizzle(caster);
            return true;
        }
        voodooHurt(target, caster, (float) (double) Config.VOODOO_NEEDLE_BASE_DAMAGE.get());
        casterShake(caster);
        other.shrink(1);
        stack.hurtAndBreak(Config.VOODOO_NEEDLE_DOLL_COST.get(), caster.serverLevel(), caster, it -> {});
        return true;
    }

    // tooltip

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        PlayerEssenceData bound = stack.get(WitchModDataComponents.BOUND_PLAYER);
        if (bound == null) {
            tooltip.add(Component.translatable("witchmod.tooltip.unbound_doll").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        tooltip.add(Component.translatable("witchmod.tooltip.bound_to", bound.playerName()).withStyle(ChatFormatting.GRAY));
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) {
            Boolean online = EssenceTooltipClient.isOnline(bound.playerId());
            if (online != null) {
                tooltip.add(online
                        ? Component.literal("● Online").withStyle(ChatFormatting.GREEN)
                        : Component.literal("● Offline — voodoo won't work").withStyle(ChatFormatting.RED));
            }
        }
    }
}
