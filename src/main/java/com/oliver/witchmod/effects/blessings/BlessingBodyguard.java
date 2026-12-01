package com.oliver.witchmod.effects.blessings;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.entities.BodyguardEntity;
import com.oliver.witchmod.entities.WitchModEntities;
import com.oliver.witchmod.effects.Blessings;
import com.oliver.witchmod.effects.CompanionshipBanter;
import com.oliver.witchmod.data.EffectManager;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.bus.api.SubscribeEvent;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * hired protection. summons a bodyguard that follows you around and fights whatever hits you. if he dies they send
 * another one after a bit, theres always another guy
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class BlessingBodyguard extends Effect {
    // the anchor -> bodyguard mapping lives on the entity so it can tell if it's the real one

    public BlessingBodyguard() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 42, () -> Items.BONE);
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        summon(target);
    }

    private static final java.util.Map<UUID, Long> RESPAWN_AT = EffectState.saved("bodyguard/respawn_at", Codec.LONG);

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        UUID id = target.getUUID();
        Long due = RESPAWN_AT.get(id);
        if (due != null) {
            if (target.level().getGameTime() >= due) {
                RESPAWN_AT.remove(id);
                summon(target);
                announce(target, "respawn");
            }
            return;
        }
        // resummon if he went missing for some reason other than dying (an unload, etc)
        if (ticksRemaining % 40 == 0 && get(target) == null) {
            summon(target);
        }
    }

    public static void onBodyguardDeath(ServerPlayer anchor) {
        RESPAWN_AT.put(anchor.getUUID(), anchor.level().getGameTime() + Config.BODYGUARD_RESPAWN_TICKS.get());
        announce(anchor, "fell");
    }

    private static void announce(ServerPlayer anchor, String key) {
        if (!com.oliver.witchmod.data.BodyguardLines.has(key)) {
            return;
        }
        java.util.List<String> tree = com.oliver.witchmod.data.BodyguardLines.pickTree(key, anchor.getRandom());
        if (tree.isEmpty()) {
            return;
        }
        String name = anchor.getName().getString();
        double radius = Config.BODYGUARD_CHAT_RADIUS.get();
        for (String raw : tree) {
            net.minecraft.network.chat.Component msg =
                    net.minecraft.network.chat.Component.literal("<Bodyguard> " + raw.replace("{player}", name));
            for (ServerPlayer p : anchor.serverLevel().getEntitiesOfClass(ServerPlayer.class,
                    anchor.getBoundingBox().inflate(radius))) {
                p.sendSystemMessage(msg);
            }
        }
    }

    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> scryingDetail(ServerPlayer target) {
        BodyguardEntity bg = get(target);
        if (bg == null) {
            return java.util.Optional.of(net.minecraft.network.chat.Component.translatable(
                    RESPAWN_AT.containsKey(target.getUUID()) ? "witchmod.scry.bodyguard.replacement" : "witchmod.scry.bodyguard.absent"));
        }
        net.minecraft.world.entity.LivingEntity focus = bg.getTarget();
        return java.util.Optional.of(focus != null
                ? net.minecraft.network.chat.Component.translatable("witchmod.scry.bodyguard.marked", focus.getName())
                : net.minecraft.network.chat.Component.translatable("witchmod.scry.bodyguard.on_duty"));
    }

    @Override
    public void onRemove(ServerPlayer target) {
        BodyguardEntity bodyguard = get(target);
        if (bodyguard != null && bodyguard.isAlive()) {
            bodyguard.discard();
        }
        BodyguardEntity.release(target.getUUID());
        RESPAWN_AT.remove(target.getUUID());
    }

    @Nullable
    public static BodyguardEntity get(ServerPlayer anchor) {
        UUID id = BodyguardEntity.canonicalFor(anchor.getUUID());
        if (id == null) {
            return null;
        }
        return anchor.serverLevel().getEntity(id) instanceof BodyguardEntity bodyguard && bodyguard.isAlive()
                ? bodyguard : null;
    }

    public static void forget(UUID anchorId) {
        BodyguardEntity.release(anchorId);
    }

    private void summon(ServerPlayer anchor) {
        ServerLevel level = anchor.serverLevel();
        discardExisting(level, anchor);  // belt and braces against two at once
        BodyguardEntity bodyguard = WitchModEntities.BODYGUARD.get().create(level);
        if (bodyguard == null) {
            return;
        }
        Vec3 spot = behind(anchor);
        bodyguard.moveTo(spot.x, spot.y, spot.z, anchor.getYRot(), 0.0F);
        bodyguard.setAnchor(anchor);
        level.addFreshEntity(bodyguard);
        BodyguardEntity.claim(anchor.getUUID(), bodyguard.getUUID());  // newest wins, older ones remove themselves
        level.playSound(null, anchor.blockPosition(), SoundEvents.SKELETON_AMBIENT, SoundSource.NEUTRAL, 0.8F, 0.7F);
    }

    private static void discardExisting(ServerLevel level, ServerPlayer anchor) {
        UUID anchorId = anchor.getUUID();
        for (BodyguardEntity existing : level.getEntitiesOfClass(BodyguardEntity.class,
                anchor.getBoundingBox().inflate(96.0), b -> anchorId.equals(b.getAnchorId()))) {
            existing.discard();
        }
    }

    private static Vec3 behind(ServerPlayer anchor) {
        Vec3 back = anchor.getLookAngle().scale(-2.0);
        return anchor.position().add(back.x, 0.0, back.z);
    }

    @Nullable
    public static UUID anchorOf(Entity entity) {
        return entity instanceof BodyguardEntity bodyguard ? bodyguard.getAnchorId() : null;
    }

    /** anything hitting you means he goes for it, an actual guard not set dressing */
    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)
                || attacker == self
                || attacker instanceof BodyguardEntity) {
            return;
        }
        BodyguardEntity bodyguard = get(self);
        if (bodyguard != null) {
            bodyguard.escalateToAttacking(attacker, true);
        }
    }

    @SubscribeEvent
    static void onGuardDied(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof BodyguardEntity bodyguard)
                || !(bodyguard.level() instanceof ServerLevel level)) {
            return;
        }
        UUID anchorId = bodyguard.getAnchorId();
        if (anchorId == null) {
            return;
        }
        forget(anchorId);
        ServerPlayer anchor = level.getServer().getPlayerList().getPlayer(anchorId);
        if (anchor != null && EffectManager.isActive(anchor, Blessings.BODYGUARD)) {
            onBodyguardDeath(anchor);
            CompanionshipBanter.reactToDeath(anchor, "bodyguard");
        }
    }
}
