package com.oliver.witchmod.effects.blessings;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Items;

import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** literally no knockback from anything. both knockback resistance attributes cranked to max */
public final class BlessingAnchor extends Effect {
    private static final ResourceLocation KB_ID = EffectUtil.modifierId("blessing_anchor_kb");
    private static final ResourceLocation EXPLOSION_KB_ID = EffectUtil.modifierId("blessing_anchor_explosion_kb");

    public BlessingAnchor() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.CHAIN);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        applyModifiers(target);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        // reapply if a reload dropped the transient modifiers
        if (target.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null
                && target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).getModifier(KB_ID) == null) {
            applyModifiers(target);
        }
    }

    @Override
    public void onRemove(ServerPlayer target) {
        EffectUtil.removeModifier(target, Attributes.KNOCKBACK_RESISTANCE, KB_ID);
        EffectUtil.removeModifier(target, Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, EXPLOSION_KB_ID);
    }

    private static void applyModifiers(ServerPlayer target) {
        EffectUtil.addModifier(target, Attributes.KNOCKBACK_RESISTANCE, KB_ID, 1.0,
                AttributeModifier.Operation.ADD_VALUE);
        EffectUtil.addModifier(target, Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, EXPLOSION_KB_ID, 1.0,
                AttributeModifier.Operation.ADD_VALUE);
    }

    @Override
    public void onKnockback(ServerPlayer self, LivingKnockBackEvent event) {
        event.setCanceled(true);
        markDiscoveredByVictim(self);
        // a subtle braced cue so you know a shove got eaten
        ServerLevel level = self.serverLevel();
        level.playSound(null, self.blockPosition(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.18F, 0.7F);
        level.sendParticles(ParticleTypes.CRIT, self.getX(), self.getY() + 0.1, self.getZ(), 4, 0.22, 0.03, 0.22, 0.0);
    }
}
