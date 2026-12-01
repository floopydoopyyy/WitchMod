package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.data.WitchModAttachments;
import net.neoforged.neoforge.event.ServerChatEvent;
import com.oliver.witchmod.data.EffectState;

/**
 * your footsteps are deafening. every step plays at cartoon volume so everyone knows where you are, sneaking only helps
 * a bit. close enough and it rattles their screen, and hostiles hear you from further. your chat comes out in capitals
 * too
 */
public final class CurseFlatFooted extends Effect {
    private static final ResourceLocation DETECTION_ID = EffectUtil.modifierId("curse_flat_footed_detection");

    private static final Map<UUID, Float> LAST_STEP_DIST = EffectState.session("flat_footed/last_step_dist");

    public CurseFlatFooted() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 25, () -> net.minecraft.world.item.Items.GOAT_HORN);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onRemove(ServerPlayer target) {
        LAST_STEP_DIST.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        stomp(target);
        if (EffectUtil.every(ticksRemaining, 20)) {
            amplifyMobHearing(target);
        }
    }

    private void stomp(ServerPlayer target) {
        UUID id = target.getUUID();
        float now = target.walkDist;
        float last = LAST_STEP_DIST.getOrDefault(id, now);
        if (now < last) {
            last = now;  // respawn reset, walkdist restarts
        }

        if (!target.onGround() || target.isPassenger()) {
            LAST_STEP_DIST.put(id, now);
            return;
        }
        if (now - last < Config.FLATFOOT_STEP_DISTANCE.get()) {
            return;
        }
        LAST_STEP_DIST.put(id, now);

        ServerLevel level = target.serverLevel();
        BlockPos below = target.blockPosition().below();
        BlockState ground = level.getBlockState(below);
        if (ground.isAir()) {
            return;
        }
        SoundType soundType = ground.getSoundType(level, below, target);
        SoundEvent step = soundType.getStepSound();

        double volume = Config.FLATFOOT_VOLUME.get();
        if (target.isShiftKeyDown()) {
            volume *= Config.FLATFOOT_SNEAK_VOLUME_MULT.get();  // quieter tiptoe, still heard
        }
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                step, SoundSource.PLAYERS, (float) volume, soundType.getPitch() * 0.9F);

        shakeNearbyPlayers(target, level);
        markDiscoveredByVictim(target);
    }

    private static void shakeNearbyPlayers(ServerPlayer victim, ServerLevel level) {
        double radius = Config.FLATFOOT_SHAKE_RADIUS.get();
        if (radius <= 0.0) {
            return;
        }
        long until = level.getGameTime() + Config.FLATFOOT_SHAKE_TICKS.get();
        for (ServerPlayer nearby : level.getPlayers(p -> p != victim
                && p.distanceToSqr(victim) <= radius * radius)) {
            nearby.setData(WitchModAttachments.FLAT_FOOTED_SHAKE_END, until);
        }
    }

    /** a bit more follow range, the stand-in for "they heard you" */
    private static void amplifyMobHearing(ServerPlayer target) {
        double radius = Config.FLATFOOT_DETECTION_RADIUS.get();
        double bonus = Config.FLATFOOT_DETECTION_BONUS.get();
        if (bonus <= 0.0) {
            return;
        }
        double radiusSq = radius * radius;
        AABB area = target.getBoundingBox().inflate(radius * 1.5);
        for (Mob mob : target.serverLevel().getEntitiesOfClass(Mob.class, area,
                m -> m instanceof Enemy && m.isAlive())) {
            AttributeInstance followRange = mob.getAttribute(Attributes.FOLLOW_RANGE);
            if (followRange == null) {
                continue;
            }
            boolean inRange = mob.distanceToSqr(target) <= radiusSq;
            if (inRange && !followRange.hasModifier(DETECTION_ID)) {
                followRange.addOrUpdateTransientModifier(new AttributeModifier(
                        DETECTION_ID, bonus, AttributeModifier.Operation.ADD_VALUE));
            } else if (!inRange && followRange.hasModifier(DETECTION_ID)) {
                followRange.removeModifier(DETECTION_ID);  // wandered out of earshot
            }
        }
    }

    @Override
    public void onChat(ServerPlayer self, ServerChatEvent event) {
        event.setMessage(net.minecraft.network.chat.Component.literal(event.getRawText().toUpperCase(java.util.Locale.ROOT)));
    }
}
