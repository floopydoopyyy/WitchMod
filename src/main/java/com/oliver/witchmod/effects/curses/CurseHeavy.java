package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EntityBasedExplosionDamageCalculator;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.Curses;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * you come down like a dropped anvil. fall faster, take more for it, and past a certain height you crater: a real
 * explosion that throws everything about and hurts you too. now part of dense
 */
public final class CurseHeavy extends Effect {
    private static final ResourceLocation GRAVITY_MODIFIER_ID = EffectUtil.modifierId("curse_heavy_gravity");
    private static final ResourceLocation JUMP_MODIFIER_ID = EffectUtil.modifierId("curse_heavy_jump");

    /** last tick's fall distance, the landing is where it drops to zero */
    private static final Map<UUID, Float> LAST_FALL_DISTANCE = EffectState.session("heavy/last_fall_distance");
    /** chain guard, see watchforlanding */
    private static final Map<UUID, Long> NEXT_CRATER = EffectState.saved("heavy/next_crater", Codec.LONG);

    public CurseHeavy() {
        super(EffectCategory.CURSE, EffectCostTier.MINOR, 25, () -> Items.IRON_INGOT);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        applyGravity(target);
        target.setData(WitchModAttachments.HEAVY_ACTIVE, 1);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        EffectUtil.removeModifier(target, Attributes.GRAVITY, GRAVITY_MODIFIER_ID);
        EffectUtil.removeModifier(target, Attributes.JUMP_STRENGTH, JUMP_MODIFIER_ID);
        LAST_FALL_DISTANCE.remove(target.getUUID());
        NEXT_CRATER.remove(target.getUUID());
        target.setData(WitchModAttachments.HEAVY_ACTIVE, -1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        // self heal, transient modifier
        applyGravity(target);
        // the synced flag drives the client's water anchor
        if (target.getData(WitchModAttachments.HEAVY_ACTIVE) < 0) {
            target.setData(WitchModAttachments.HEAVY_ACTIVE, 1);
        }
        watchForLanding(target);
    }

    /** done on the tick not livingfallevent, the fall event fires before the landing actually happens */
    private static void watchForLanding(ServerPlayer target) {
        float previous = LAST_FALL_DISTANCE.getOrDefault(target.getUUID(), 0.0F);
        float current = target.fallDistance;
        LAST_FALL_DISTANCE.put(target.getUUID(), current);

        if (previous <= 0.0F || current > 0.0F || !target.onGround()) {
            return;
        }
        // landed. water leaves onground false, so no crater there
        Curses.DENSE.value().markDiscoveredByVictim(target);

        if (previous < Config.HEAVY_CRATER_MIN_FALL.get()) {
            return;
        }
        // a crater blows the ground out under you, without this you'd chain fall into your own craters forever
        long now = target.level().getGameTime();
        Long allowed = NEXT_CRATER.get(target.getUUID());
        if (allowed != null && now < allowed) {
            return;
        }
        NEXT_CRATER.put(target.getUUID(), now + Config.HEAVY_CRATER_COOLDOWN.get());
        crater(target, previous);
    }

    private static void applyGravity(ServerPlayer target) {
        AttributeInstance gravity = target.getAttribute(Attributes.GRAVITY);
        if (gravity != null && !gravity.hasModifier(GRAVITY_MODIFIER_ID)) {
            gravity.addOrUpdateTransientModifier(new AttributeModifier(GRAVITY_MODIFIER_ID,
                    Config.HEAVY_FALL_SPEED_MULT.get() - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        // heavier gravity cuts the jump to about 0.6 blocks, under a block, so boost jump to compensate
        AttributeInstance jump = target.getAttribute(Attributes.JUMP_STRENGTH);
        if (jump != null && !jump.hasModifier(JUMP_MODIFIER_ID)) {
            jump.addOrUpdateTransientModifier(new AttributeModifier(JUMP_MODIFIER_ID,
                    Config.HEAVY_JUMP_COMPENSATION.get() - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    /** the crater's deliberately not fired from here */
    public static float fallDamageMultiplier() {
        return Config.HEAVY_FALL_DAMAGE_MULT.get().floatValue();
    }

    private static void crater(ServerPlayer player, float fallDistance) {
        ServerLevel level = player.serverLevel();

        int min = Config.HEAVY_CRATER_MIN_FALL.get();
        int cap = Math.max(min + 1, Config.HEAVY_CRATER_CAP_FALL.get());
        // 0 at the minimum, 1 at the cap
        float scale = Mth.clamp((fallDistance - min) / (float) (cap - min), 0.0F, 1.0F);
        float power = Mth.lerp(scale,
                Config.HEAVY_CRATER_POWER_MIN.get().floatValue(),
                Config.HEAVY_CRATER_POWER_MAX.get().floatValue());

        impactParticles(level, player, scale);

        level.explode(
                // null on purpose, the player rides on the damage source instead
                null,
                level.damageSources().explosion(null, player),
                new ImpactBlast(player),
                player.getX(), player.getY(), player.getZ(),
                power,
                false,
                Level.ExplosionInteraction.MOB);  // mob = vanilla's mobgriefing gate

    }

    private static void impactParticles(ServerLevel level, ServerPlayer player, float scale) {
        BlockPos below = player.blockPosition().below();
        BlockState landedOn = level.getBlockState(below);
        int count = 40 + Math.round(scale * 90.0F);

        if (!landedOn.isAir()) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, landedOn),
                    player.getX(), player.getY() + 0.1, player.getZ(),
                    count, 0.6 + scale, 0.15, 0.6 + scale, 0.35 + scale * 0.4);
        }
        level.sendParticles(ParticleTypes.EXPLOSION,
                player.getX(), player.getY() + 0.2, player.getZ(),
                2 + Math.round(scale * 5.0F), 0.8 + scale, 0.1, 0.8 + scale, 0.0);
        level.sendParticles(ParticleTypes.CLOUD,
                player.getX(), player.getY() + 0.1, player.getZ(),
                20 + Math.round(scale * 40.0F), 0.5 + scale, 0.05, 0.5 + scale, 0.12);
    }

    /** an ordinary explosion, except the faller only takes a share and everything's thrown harder */
    private static final class ImpactBlast extends EntityBasedExplosionDamageCalculator {
        private final Entity owner;

        private ImpactBlast(Entity owner) {
            super(owner);
            this.owner = owner;
        }

        @Override
        public float getEntityDamageAmount(Explosion explosion, Entity entity) {
            float damage = super.getEntityDamageAmount(explosion, entity);
            if (entity != owner) {
                return damage;  // bystanders take the whole thing
            }
            // they're about to eat amplified fall damage on top of this
            return damage * (Config.HEAVY_CRATER_SELF_DAMAGE_PERCENT.get() / 100.0F);
        }

        @Override
        public float getKnockbackMultiplier(Entity entity) {
            return Config.HEAVY_CRATER_KNOCKBACK_MULT.get().floatValue();
        }
    }
}
