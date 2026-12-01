package com.oliver.witchmod.effects.blessings.puppeteer.mob;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.jetbrains.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.blessings.puppeteer.*;

import static com.oliver.witchmod.effects.blessings.puppeteer.Possession.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.Puppets.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.mob.SilverfishBehaviour.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.mob.ZombieBehaviour.*;
import com.oliver.witchmod.data.EffectState;

/**
 * the villager and wandering trader. hmm at people (every villager hmms back), run a shop other players can trade at,
 * panic when hurt (golems come for the culprit), get infected by zombies. the trader can drink invisibility instead
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class VillagerBehaviour implements PuppetBehaviour {
    public static final VillagerBehaviour INSTANCE = new VillagerBehaviour();

    private VillagerBehaviour() {}

    public record Echo(long at, net.minecraft.world.entity.npc.Villager villager) {}

    public static final List<Echo> ECHOES = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** temporary villagers standing in for a puppet's shop */
    public static final Map<net.minecraft.world.entity.npc.AbstractVillager, UUID> SHOPS = new ConcurrentHashMap<>();

    private static final String TILL_KEY = "witchmod_till";

    /** every villager around turns and hmms back, one after another */
    public static void hmm(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        // your voice is the puppet's, the trader keeps its own
        level.playSound(null, player.blockPosition(), ambientOf(possessed(player)), SoundSource.PLAYERS, 1.0F, 1.0F);
        double r = Config.PUPPETEER_VILLAGER_HMM_RADIUS.get();
        long now = level.getGameTime();
        for (net.minecraft.world.entity.npc.Villager v : level.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class,
                player.getBoundingBox().inflate(r), v -> v.isAlive() && v.distanceToSqr(player) <= r * r)) {
            v.getBrain().setMemoryWithExpiry(net.minecraft.world.entity.ai.memory.MemoryModuleType.LOOK_TARGET,
                    new net.minecraft.world.entity.ai.behavior.EntityTracker(player, true), 80L);
            ECHOES.add(new Echo(now + 8 + level.random.nextInt(25), v));
        }
    }

    private static void toggleTraderStealth(ServerPlayer player) {
        boolean on = !player.getData(WitchModAttachments.PUPPET_STEALTH);
        player.setData(WitchModAttachments.PUPPET_STEALTH, on);
        ServerLevel level = player.serverLevel();
        if (on) {
            // hidden, no icon, no particles
            player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, -1, 0, false, false, false));
            level.playSound(null, player.blockPosition(), SoundEvents.WANDERING_TRADER_DRINK_POTION, SoundSource.PLAYERS, 1.0F, 1.0F);
        } else {
            player.removeEffect(MobEffects.INVISIBILITY);
            level.playSound(null, player.blockPosition(), SoundEvents.WANDERING_TRADER_DRINK_MILK, SoundSource.PLAYERS, 1.0F, 1.0F);
        }
    }

    public static boolean stealthed(Player player) {
        return player.getData(WitchModAttachments.PUPPET_STEALTH);
    }

    public static void tickEchoes(long now) {
        for (Echo e : ECHOES) {
            if (now >= e.at()) {
                ECHOES.remove(e);
                if (e.villager().isAlive() && !e.villager().isSleeping()) {
                    e.villager().playSound(e.villager().isBaby() ? SoundEvents.VILLAGER_AMBIENT : SoundEvents.VILLAGER_TRADE,
                            1.0F, 0.9F + e.villager().getRandom().nextFloat() * 0.25F);
                }
            }
        }
    }

    private static void openShop(ServerPlayer puppet, ServerPlayer customer) {
        ServerLevel level = puppet.serverLevel();
        Entity e = EntityType.loadEntityRecursive(puppet.getData(WitchModAttachments.PUPPET_DATA).copy(), level, x -> x);
        if (!(e instanceof net.minecraft.world.entity.npc.AbstractVillager shop)) {
            return;
        }
        shop.moveTo(puppet.getX(), puppet.getY(), puppet.getZ());
        boolean trader = possessed(puppet) == PuppetType.WANDERING_TRADER;
        if (shop.isBaby() || shop.getOffers().isEmpty()) {
            level.playSound(null, puppet.blockPosition(), trader ? SoundEvents.WANDERING_TRADER_NO : SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 1.0F, 1.0F);
            customer.displayClientMessage(Component.translatable("witchmod.puppeteer.villager_no_trades", puppet.getName())
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        CompoundTag tag = puppet.getData(WitchModAttachments.PUPPET_DATA);
        if (!tag.contains("Offers")) {
            // one that never traded rolls its trades on first look, keep them or they reroll every visit
            CompoundTag saved = new CompoundTag();
            shop.saveWithoutId(saved);
            if (saved.contains("Offers")) {
                tag.put("Offers", saved.get("Offers"));
                puppet.setData(WitchModAttachments.PUPPET_DATA, tag);
            }
        }
        shop.setTradingPlayer(customer);
        SHOPS.put(shop, puppet.getUUID());
        int shopLevel = shop instanceof net.minecraft.world.entity.npc.Villager v ? v.getVillagerData().getLevel() : 1;
        shop.openTradingScreen(customer, Component.translatable("witchmod.puppeteer.villager_shop", puppet.getName()), shopLevel);
        level.playSound(null, puppet.blockPosition(), trader ? SoundEvents.WANDERING_TRADER_TRADE : SoundEvents.VILLAGER_TRADE, SoundSource.PLAYERS, 1.0F, 1.0F);
    }

    /** trades and xp carry back into the puppet, emeralds go in its till */
    @SubscribeEvent
    public static void onTrade(net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent event) {
        UUID owner = SHOPS.get(event.getAbstractVillager());
        if (owner == null || !(event.getAbstractVillager().level() instanceof ServerLevel level)
                || !(level.getServer().getPlayerList().getPlayer(owner) instanceof ServerPlayer puppet)
                || (possessed(puppet) != PuppetType.VILLAGER && possessed(puppet) != PuppetType.WANDERING_TRADER)) {
            return;
        }
        CompoundTag saved = new CompoundTag();
        event.getAbstractVillager().saveWithoutId(saved);
        CompoundTag tag = puppet.getData(WitchModAttachments.PUPPET_DATA);
        for (String key : List.of("Offers", "Xp", "VillagerData")) {
            if (saved.contains(key)) {
                tag.put(key, saved.get(key));
            }
        }
        int paid = 0;
        for (ItemStack cost : List.of(event.getMerchantOffer().getCostA(), event.getMerchantOffer().getCostB())) {
            if (cost.is(Items.EMERALD)) {
                paid += cost.getCount();
            }
        }
        if (paid > 0) {
            tag.putInt(TILL_KEY, tag.getInt(TILL_KEY) + paid);
            puppet.displayClientMessage(Component.translatable("witchmod.puppeteer.villager_till", paid, tag.getInt(TILL_KEY))
                    .withStyle(ChatFormatting.GREEN), true);
        }
        puppet.setData(WitchModAttachments.PUPPET_DATA, tag);
        boolean trader = possessed(puppet) == PuppetType.WANDERING_TRADER;
        puppet.serverLevel().playSound(null, puppet.blockPosition(),
                trader ? SoundEvents.WANDERING_TRADER_YES : SoundEvents.VILLAGER_YES, SoundSource.PLAYERS, 1.0F, 1.0F);
    }

    private static void closeShops(ServerPlayer puppet) {
        SHOPS.entrySet().removeIf(e -> {
            if (!e.getValue().equals(puppet.getUUID())) {
                return false;
            }
            if (e.getKey().getTradingPlayer() instanceof ServerPlayer customer) {
                customer.closeContainer();
            }
            return true;
        });
    }

    /** killed by a zombie, it gets infected instead and you carry on */
    private static boolean infectVillager(ServerPlayer player, DamageSource source) {
        Entity killer = source.getEntity();
        boolean zombie = killer instanceof Zombie && !(killer instanceof net.minecraft.world.entity.monster.ZombifiedPiglin)
                || killer instanceof ServerPlayer p && possessed(p) != null && possessed(p).group() == PuppetGroup.ZOMBIE;
        if (!zombie || !Config.PUPPETEER_VILLAGER_INFECTION.get()) {
            return false;
        }
        infect(player);
        return true;
    }

    public static void infect(ServerPlayer player) {
        closeShops(player);
        CompoundTag tag = player.getData(WitchModAttachments.PUPPET_DATA);
        tag.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.ZOMBIE_VILLAGER).toString());
        tag.remove("Brain");
        tag.remove("Gossips");
        player.setData(WitchModAttachments.PUPPET_DATA, tag);
        BASE_MAX.put(player.getUUID(), 20.0F);
        player.setData(WitchModAttachments.PUPPET_MAX_HEALTH, 20.0F);
        player.setData(WitchModAttachments.PUPPET_HEALTH, 20.0F);
        retype(player, PuppetType.ZOMBIE_VILLAGER);
        scaleHealth(player);
        player.setData(WitchModAttachments.PUPPET_HEALTH, player.getData(WitchModAttachments.PUPPET_MAX_HEALTH));
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ZOMBIE_INFECT, SoundSource.PLAYERS, 2.0F, 1.0F);
        player.displayClientMessage(Component.translatable("witchmod.puppeteer.villager_infected").withStyle(ChatFormatting.DARK_GREEN), true);
    }

    /** a villager's takings, paid once your inventory's back */
    private static final Map<UUID, Integer> TILL_DUE = EffectState.sessionConcurrent("puppeteer/villager/till_due");

    @Override
    public void rightClick(ServerPlayer player, PuppetType type, @Nullable Entity target) {
        if (type == PuppetType.WANDERING_TRADER) {
            toggleTraderStealth(player);
            return;
        }
        if (!Puppets.ready(player)) {
            return;
        }
        Puppets.cooldown(player, Config.PUPPETEER_VILLAGER_HMM_COOLDOWN_TICKS.get());
        hmm(player);
        Puppets.countAction(player);
    }

    @Override
    public void swing(ServerPlayer player, PuppetType type) {
        if (type == PuppetType.WANDERING_TRADER && Puppets.ready(player)) {
            Puppets.cooldown(player, Config.PUPPETEER_VILLAGER_HMM_COOLDOWN_TICKS.get());
            hmm(player);
        }
    }

    @Override
    public boolean dealsMelee(ServerPlayer player, PuppetType type) {
        return type != PuppetType.WANDERING_TRADER;
    }

    @Override
    public boolean cheatsDeath(ServerPlayer player, PuppetType type, DamageSource source) {
        return type == PuppetType.VILLAGER && infectVillager(player, source);
    }

    @Override
    public void damaged(ServerPlayer player, PuppetType type, DamageSource source) {
        if (!(source.getEntity() instanceof LivingEntity attacker) || attacker == player) {
            return;
        }
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 60, 1, false, false));
        if (!(attacker instanceof net.minecraft.world.entity.animal.IronGolem)
                && !(attacker instanceof Player p && (p.isCreative() || p.isSpectator()))) {
            for (net.minecraft.world.entity.animal.IronGolem golem : player.serverLevel().getEntitiesOfClass(
                    net.minecraft.world.entity.animal.IronGolem.class, player.getBoundingBox().inflate(16.0), LivingEntity::isAlive)) {
                golem.setTarget(attacker);
            }
        }
    }

    @Override
    public boolean interact(Player user, InteractionHand hand, ItemStack stack, ServerPlayer puppet, PuppetType type) {
        if (user instanceof ServerPlayer customer && hand == InteractionHand.MAIN_HAND) {
            openShop(puppet, customer);
        }
        return true;
    }

    @Override
    public void clear(ServerPlayer player, CompoundTag data) {
        closeShops(player);
        if (player.getData(WitchModAttachments.PUPPET_STEALTH)) {  // leaving a stealthed trader, drop the invisibility
            player.removeEffect(MobEffects.INVISIBILITY);
            player.setData(WitchModAttachments.PUPPET_STEALTH, false);
        }
        int till = data.getInt(TILL_KEY);  // the takings stay with you, not the mob
        data.remove(TILL_KEY);
        if (till > 0) {
            TILL_DUE.merge(player.getUUID(), till, Integer::sum);
        }
    }

    @Override
    public void released(ServerPlayer player) {
        Integer due = TILL_DUE.remove(player.getUUID());
        int till = due == null ? 0 : due;
        while (till > 0) {
            ItemStack pay = new ItemStack(Items.EMERALD, Math.min(64, till));
            till -= pay.getCount();
            if (!player.getInventory().add(pay)) {
                player.drop(pay, false);
            }
        }
    }

    @Override
    public boolean usesLeftClick(PuppetType type) {
        return type == PuppetType.WANDERING_TRADER;
    }
}
