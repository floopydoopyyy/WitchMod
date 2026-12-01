package com.oliver.witchmod.entities;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

/**
 * the immortal snail. unkillable, no ai, the curse moves it every tick. only real when close to the victim, the curse
 * tracks a virtual position otherwise
 */
public final class SnailEntity extends PathfinderMob {
    public SnailEntity(EntityType<? extends SnailEntity> type, Level level) {
        super(type, level);
        setNoAi(true);
        setNoGravity(true);
        setSilent(true);  // the curse plays its sounds itself
        setInvulnerable(true);
        setCustomNameVisible(false);
        this.noPhysics = true;  // slides straight through walls, boxing yourself in wont save you
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 10.0)
                .add(Attributes.MOVEMENT_SPEED, 0.0);
    }

    @Override
    protected void registerGoals() {
        // none, the curse drives it
    }

    /** not saved, the curse rematerialises it */
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    // immortal + inert
    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;  // you cannot kill the snail
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(net.minecraft.world.entity.Entity entity) {
        // it doesnt get shoved
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;  // the curse manages it, not vanilla despawn
    }
}
