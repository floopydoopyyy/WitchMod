package com.oliver.witchmod.effects.blessings;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import java.util.Set;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.effects.Blessings;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectManager;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.data.HypeManMessages;
import com.oliver.witchmod.data.Usernames;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * your own personal hype man, a crowd really. everything you do makes nearby players gush about you in chat, sometimes
 * to an unhinged degree. does nothing mechanical, it's purely for the comedy, hence cheap
 */
public final class BlessingHypeMan extends Effect {
    /** one shared cooldown for every trigger */
    private static final Map<UUID, Long> LAST_PRAISE = EffectState.saved("hype_man/last_praise", Codec.LONG);

    /** triggers that work with nobody around (made-up name), the rest need a real audience */
    private static final Set<String> CROWDLESS = Set.of("nearby", "downtime");

    @SuppressWarnings("unchecked")
    private static final Holder<MobEffect>[] BUFFS = new Holder[]{
            MobEffects.MOVEMENT_SPEED, MobEffects.DAMAGE_BOOST, MobEffects.REGENERATION,
            MobEffects.DAMAGE_RESISTANCE, MobEffects.JUMP, MobEffects.DIG_SPEED,
            MobEffects.ABSORPTION, MobEffects.LUCK, MobEffects.FIRE_RESISTANCE,
            MobEffects.WATER_BREATHING, MobEffects.NIGHT_VISION, MobEffects.HERO_OF_THE_VILLAGE
    };

    private static final TagKey<Item> MUSIC_DISCS =
            TagKey.create(Registries.ITEM, ResourceLocation.withDefaultNamespace("music_discs"));

    public BlessingHypeMan() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 28, () -> Items.MUSIC_DISC_CAT);
    }

    @Override
    public Optional<TagKey<Item>> sacrificialTag() {
        return Optional.of(MUSIC_DISCS);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onRemove(ServerPlayer target) {
        LAST_PRAISE.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (EffectUtil.every(ticksRemaining, Config.HYPEMAN_AMBIENT_INTERVAL.get())) {
            praise(target, "nearby");
        }
        // after a real lull the crowd fills the silence
        if (EffectUtil.every(ticksRemaining, Config.HYPEMAN_DOWNTIME_INTERVAL.get())
                && target.level() instanceof ServerLevel level) {
            Long last = LAST_PRAISE.get(target.getUUID());
            if (last == null || level.getGameTime() - last >= Config.HYPEMAN_DOWNTIME_THRESHOLD.get()) {
                praise(target, "downtime");
            }
        }
    }

    public static void praise(ServerPlayer blessed, String key) {
        if (!(blessed.level() instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();
        Long last = LAST_PRAISE.get(blessed.getUUID());
        if (last != null && now - last < Config.HYPEMAN_COOLDOWN.get()) {
            return;
        }
        RandomSource random = blessed.getRandom();
        double radius = Config.HYPEMAN_RADIUS.get();
        List<ServerPlayer> nearby = level.getPlayers(p -> p != blessed
                && p.distanceToSqr(blessed) <= radius * radius);

        // a real nearby player if there is one, otherwise only sightings can fire, with a made-up name
        String speaker;
        if (!nearby.isEmpty()) {
            speaker = nearby.get(random.nextInt(nearby.size())).getGameProfile().getName();
        } else if (CROWDLESS.contains(key)) {
            speaker = Usernames.random(random);
        } else {
            return;
        }

        if (random.nextDouble() >= Config.HYPEMAN_CHANCE.get()) {
            return;  // chance rolled after the audience check so it doesnt burn on empty rooms
        }
        String line = HypeManMessages.pick(key, random);
        if (line == null) {
            return;
        }
        LAST_PRAISE.put(blessed.getUUID(), now);

        Component message = Component.literal("<" + speaker + "> "
                + line.replace("{player}", blessed.getGameProfile().getName()));

        level.getPlayers(p -> p.distanceToSqr(blessed) <= radius * radius)
.forEach(p -> p.sendSystemMessage(message));
        Blessings.HYPE_MAN.get().markDiscoveredByVictim(blessed);

        // being hyped sets off the laugh track too if you've got it
        if (EffectManager.isActive(blessed, Blessings.LAUGH_TRACK)) {
            BlessingLaughTrack.trigger(blessed);
        }
        // a compliment sometimes leaves you a random buff
        if (random.nextDouble() < Config.HYPEMAN_BUFF_CHANCE.get()) {
            grantComplimentBuff(blessed, random);
        }
    }

    private static void grantComplimentBuff(ServerPlayer blessed, RandomSource random) {
        int min = Config.HYPEMAN_BUFF_MIN_SECONDS.get();
        int max = Math.max(min, Config.HYPEMAN_BUFF_MAX_SECONDS.get());
        int seconds = min + random.nextInt(max - min + 1);
        Holder<MobEffect> effect = BUFFS[random.nextInt(BUFFS.length)];
        blessed.addEffect(new MobEffectInstance(effect, seconds * 20, 0, false, true, true));
    }

    @Override
    public void onAttack(ServerPlayer self, Entity target, AttackEntityEvent event) {
        praise(self, "combat");
    }

    @Override
    public void onPickup(ServerPlayer self, ItemEntityPickupEvent.Post event) {
        praise(self, "pickup");
    }

    @Override
    public void onContainerOpen(ServerPlayer self, PlayerContainerEvent.Open event) {
        if (event.getContainer() instanceof net.minecraft.world.inventory.ChestMenu) {
            praise(self, "loot");
        }
    }

    @Override
    public void onBlockPlace(ServerPlayer self, BlockEvent.EntityPlaceEvent event) {
        praise(self, "building");
    }

    @Override
    public void onKill(ServerPlayer self, LivingEntity victim, LivingDeathEvent event) {
        praise(self, "kill");
    }

    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        praise(self, "hurt");
    }

    @Override
    public void onUseFinish(ServerPlayer self, LivingEntityUseItemEvent.Finish event) {
        if (event.getItem().has(DataComponents.FOOD)) {
            praise(self, "eat");
        }
    }
}
