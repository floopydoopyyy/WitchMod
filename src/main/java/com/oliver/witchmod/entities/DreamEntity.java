package com.oliver.witchmod.entities;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import com.oliver.witchmod.data.WitchModDamageTypes;

/**
 * the cutaway's dream, a player mimic that jogs up and punches the victim (with its own death message). drawn as a real
 * player
 */
public final class DreamEntity extends PathfinderMob {
    @Nullable
    private UUID victimId;

    public DreamEntity(EntityType<? extends DreamEntity> type, Level level) {
        super(type, level);
        setCustomName(Component.translatable("witchmod.name.dream"));
        setCustomNameVisible(true);
        setPersistenceRequired();
    }

    public void setVictim(LivingEntity victim) {
        this.victimId = victim.getUUID();
        setTarget(victim);
    }

    /** not saved, the gag owns it */
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.ATTACK_DAMAGE, 4.0)
                .add(Attributes.FOLLOW_RANGE, 40.0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.25, true));
        goalSelector.addGoal(2, new LookAtPlayerGoal(this, Player.class, 8.0F));
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        // keep hunting the victim even if a goal clears the target
        if (victimId != null && (getTarget() == null || !getTarget().isAlive())
                && level() instanceof ServerLevel sl
                && sl.getEntity(victimId) instanceof LivingEntity v && v.isAlive()) {
            setTarget(v);
        }
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        float dmg = (float) getAttributeValue(Attributes.ATTACK_DAMAGE);
        boolean hurt = target.hurt(WitchModDamageTypes.dream(level(), this), dmg);
        if (hurt) {
            swing(InteractionHand.MAIN_HAND);
            level().playSound(null, blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 1.0F);
        }
        return hurt;
    }
}
