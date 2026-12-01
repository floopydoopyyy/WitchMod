package com.oliver.witchmod.data;

import java.util.Optional;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.AnimalTameEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent;
import net.neoforged.neoforge.event.entity.player.CriticalHitEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEnchantItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * base class for every curse and blessing. override the hooks you need and ignore the rest. the event hooks only fire
 * while the effect's actually on you, effecthooks handles the dispatching
 */
public abstract class Effect {
    private final EffectCategory category;
    private final EffectCostTier tier;
    private final int baseCost;
    private final Supplier<? extends Item> sacrificialItem;

    protected Effect(EffectCategory category, EffectCostTier tier, int baseCost, Supplier<? extends Item> sacrificialItem) {
        this.category = category;
        this.tier = tier;
        this.baseCost = baseCost;
        this.sacrificialItem = sacrificialItem;
    }

    public EffectCategory category() {
        return category;
    }

    public EffectCostTier tier() {
        return tier;
    }

    public int baseCost() {
        return baseCost;
    }

    public Item sacrificialItem() {
        return sacrificialItem.get();
    }

    /** can it be picked directly (sacrificial item, coin, compendium). internal stuff says no */
    public boolean selectable() {
        return true;
    }

    /** a secret: hidden from everything until you've earned it */
    public boolean special() {
        return false;
    }

    /** can pandora's box / cornucopia roll it */
    public boolean inRotations() {
        return true;
    }

    public static final int POWER_PIPS = 5;

    /** read live from powerlevels so it's editable without a rebuild */
    public int powerLevel() {
        return PowerLevels.get(this);
    }

    /** the tag exception (discs for hype man, candles for party time) */
    public Optional<TagKey<Item>> sacrificialTag() {
        return Optional.empty();
    }

    /** caster is null for command/system casts */
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {}

    public void onRemove(ServerPlayer target) {}

    public void onTick(ServerPlayer target, int ticksRemaining) {}

    // event hooks, only called while active on you

    /** higher runs first. only for things that have to get in before everyone else */
    public int hookPriority() {
        return 0;
    }

    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {}

    public void onHurtOther(ServerPlayer self, LivingEntity victim, LivingIncomingDamageEvent event) {}

    /** after armour and absorption */
    public void onDamagePre(ServerPlayer self, LivingDamageEvent.Pre event) {}

    /** after the victim's armour and absorption */
    public void onDamagePreOther(ServerPlayer self, LivingEntity victim, LivingDamageEvent.Pre event) {}

    public void onDamaged(ServerPlayer self, LivingDamageEvent.Post event) {}

    public void onDamagedOther(ServerPlayer self, LivingEntity victim, LivingDamageEvent.Post event) {}

    /** return true to cancel the death, asked before ondeath */
    public boolean cheatsDeath(ServerPlayer self, LivingDeathEvent event) {
        return false;
    }

    public void onDeath(ServerPlayer self, LivingDeathEvent event) {}

    public void onKill(ServerPlayer self, LivingEntity victim, LivingDeathEvent event) {}

    public void onFall(ServerPlayer self, LivingFallEvent event) {}

    public void onKnockback(ServerPlayer self, LivingKnockBackEvent event) {}

    public void onHeal(ServerPlayer self, LivingHealEvent event) {}

    public void onTargeted(ServerPlayer self, LivingEntity by, LivingChangeTargetEvent event) {}

    public void onStruckByProjectile(ServerPlayer self, Projectile projectile, ProjectileImpactEvent event) {}

    public void onMobEffect(ServerPlayer self, MobEffectEvent.Applicable event) {}

    public void onAttack(ServerPlayer self, Entity target, AttackEntityEvent event) {}

    public void onCrit(ServerPlayer self, CriticalHitEvent event) {}

    /** fishing hooks excluded */
    public void onProjectileLaunched(ServerPlayer self, Projectile projectile) {}

    public void onBlockBreak(ServerPlayer self, BlockEvent.BreakEvent event) {}

    public void onBlockPlace(ServerPlayer self, BlockEvent.EntityPlaceEvent event) {}

    public void onBlockDrops(ServerPlayer self, BlockDropsEvent event) {}

    public void onLeftClickBlock(ServerPlayer self, PlayerInteractEvent.LeftClickBlock event) {}

    public void onRightClickBlock(ServerPlayer self, PlayerInteractEvent.RightClickBlock event) {}

    public void onRightClickItem(ServerPlayer self, PlayerInteractEvent.RightClickItem event) {}

    public void onInteract(ServerPlayer self, Entity target, PlayerInteractEvent.EntityInteract event) {}

    public void onInteractedWith(ServerPlayer self, Player by, PlayerInteractEvent.EntityInteract event) {}

    public void onUseStart(ServerPlayer self, LivingEntityUseItemEvent.Start event) {}

    public void onUseFinish(ServerPlayer self, LivingEntityUseItemEvent.Finish event) {}

    public void onToss(ServerPlayer self, ItemTossEvent event) {}

    public void onEquipmentChange(ServerPlayer self, LivingEquipmentChangeEvent event) {}

    public void onPickup(ServerPlayer self, ItemEntityPickupEvent.Post event) {}

    public void onXpPickup(ServerPlayer self, PlayerXpEvent.PickupXp event) {}

    public void onLevelChange(ServerPlayer self, PlayerXpEvent.LevelChange event) {}

    public void onEnchant(ServerPlayer self, PlayerEnchantItemEvent event) {}

    public void onAnvil(ServerPlayer self, AnvilUpdateEvent event) {}

    public void onContainerOpen(ServerPlayer self, PlayerContainerEvent.Open event) {}

    public void onTrade(ServerPlayer self, TradeWithVillagerEvent event) {}

    public void onFished(ServerPlayer self, ItemFishedEvent event) {}

    public void onTame(ServerPlayer self, AnimalTameEvent event) {}

    public void onCraft(ServerPlayer self, PlayerEvent.ItemCraftedEvent event) {}

    public void onMount(ServerPlayer self, EntityMountEvent event) {}

    public void onSleep(ServerPlayer self, CanPlayerSleepEvent event) {}

    public void onChangeDimension(ServerPlayer self, PlayerEvent.PlayerChangedDimensionEvent event) {}

    public void onChat(ServerPlayer self, ServerChatEvent event) {}

    /** extra detail the scrying mirror shows (like allergic's diet) */
    public Optional<net.minecraft.network.chat.Component> scryingDetail(ServerPlayer target) {
        return Optional.empty();
    }

    /** true = the victim only discovers it when it fires, not at cast */
    public boolean discoversOnTrigger() {
        return false;
    }

    /** applied centrally so every cast path respects it */
    public float durationMultiplier() {
        return 1.0F;
    }

    /** debug: force the signature event, return feedback for /bewitch debug force */
    @Nullable
    public String debugForce(ServerPlayer target, @Nullable String arg) {
        return null;
    }

    public java.util.List<String> debugArgs() {
        return java.util.List.of();
    }

    public void markDiscoveredByVictim(ServerPlayer target) {
        ResourceLocation id = WitchModRegistries.EFFECT_REGISTRY.getKey(this);
        if (id != null) {
            DiscoveryManager.markEffectDiscovered(target, id);
        }
    }
}
