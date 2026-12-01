package com.oliver.witchmod.effects.curses;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;
import com.oliver.witchmod.data.TaxBank;
import com.oliver.witchmod.data.TaxValues;
import com.oliver.witchmod.data.WitchModTags;
import com.oliver.witchmod.entities.TaxManEntity;
import com.oliver.witchmod.entities.WitchModEntities;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * taxes. somebody noticed how much you're hoarding. if there's enough loot in nearby chests or lying on the floor, the
 * tax man turns up and starts confiscating. your own inventory's left alone, the counterplay is not leaving stuff about
 */
public final class CurseAudit extends Effect {
    private static final Map<UUID, Long> COOLDOWN = EffectState.saved("audit/cooldown", Codec.LONG);
    private static final Map<UUID, TaxManEntity> ACTIVE = EffectState.session("audit/active");

    public CurseAudit() {
        super(EffectCategory.CURSE, EffectCostTier.MAJOR, 80, () -> Items.EMERALD);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onRemove(ServerPlayer target) {
        TaxManEntity visiting = ACTIVE.remove(target.getUUID());
        if (visiting != null && visiting.isAlive()) {
            visiting.dismiss();  // cured out from under him, he packs up and goes
        }
        COOLDOWN.remove(target.getUUID());
    }

    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> scryingDetail(ServerPlayer target) {
        if (ACTIVE.containsKey(target.getUUID())) {
            return java.util.Optional.of(net.minecraft.network.chat.Component.translatable("witchmod.scry.audit.underway"));
        }
        return java.util.Optional.of(net.minecraft.network.chat.Component.translatable(
                target.level().getGameTime() < COOLDOWN.getOrDefault(target.getUUID(), 0L)
                        ? "witchmod.scry.audit.complete" : "witchmod.scry.audit.pending"));
    }

    @Override
    public String debugForce(ServerPlayer target, String arg) {
        summon(target);
        return "Tax Man summoned to audit you";
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (!EffectUtil.every(ticksRemaining, Config.TAXES_CHECK_INTERVAL.get())) {
            return;
        }
        UUID id = target.getUUID();

        TaxManEntity visiting = ACTIVE.get(id);
        if (visiting != null) {
            if (visiting.isAlive()) {
                return;
            }
            ACTIVE.remove(id);
            COOLDOWN.put(id, target.level().getGameTime() + Config.TAXES_COOLDOWN.get());
            return;
        }

        Long until = COOLDOWN.get(id);
        long now = target.level().getGameTime();
        if (until != null && now < until) {
            return;
        }
        if (TaxBank.get(target.server).isFull()) {
            return;  // bank's full, he stops taking rather than voiding anything
        }
        if (externalValueNear(target) < Config.TAXES_MIN_VALUE_TRIGGER.get()) {
            return;  // nothing worth taking, the counterplay working
        }
        summon(target);
    }

    /** deliberately excludes your own inventory */
    private static int externalValueNear(ServerPlayer target) {
        ServerLevel level = target.serverLevel();
        int radius = Config.TAXES_SCAN_RADIUS.get();
        int total = 0;

        AABB area = target.getBoundingBox().inflate(radius);
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, area)) {
            if (item.getItem().is(WitchModTags.VALUABLES)) {
                total += TaxValues.valueOf(item.getItem());
            }
        }

        BlockPos origin = target.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-radius, -radius / 2, -radius),
                origin.offset(radius, radius / 2, radius))) {
            BlockEntity blockEntity = level.getBlockEntity(pos);
            if (blockEntity instanceof Container container) {
                total += countIn(container);
            }
        }
        return total;
    }

    private static int countIn(Container container) {
        int total = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.is(WitchModTags.VALUABLES)) {
                total += TaxValues.valueOf(stack);
            }
        }
        return total;
    }

    private void summon(ServerPlayer target) {
        ServerLevel level = target.serverLevel();
        TaxManEntity taxMan = WitchModEntities.TAX_MAN.get().create(level);
        if (taxMan == null) {
            return;
        }
        Vec3 spot = findStandingSpot(target);
        taxMan.moveTo(spot.x, spot.y, spot.z, target.getYRot() + 180.0F, 0.0F);
        taxMan.assignVictim(target);
        level.addFreshEntity(taxMan);

        ACTIVE.put(target.getUUID(), taxMan);
        markDiscoveredByVictim(target);
    }

    /** a few blocks in front so he's obviously there for you */
    private static Vec3 findStandingSpot(ServerPlayer target) {
        ServerLevel level = target.serverLevel();
        Vec3 facing = target.getLookAngle();
        for (double distance = 3.0; distance >= 1.0; distance -= 0.5) {
            Vec3 candidate = target.position().add(facing.x * distance, 0.0, facing.z * distance);
            BlockPos pos = BlockPos.containing(candidate);
            if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                    && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) {
                return candidate;
            }
        }
        return target.position();
    }

    /** the payday blessing uses this to know if there's anything to give back */
    @Nullable
    public static TaxManEntity visiting(ServerPlayer target) {
        return ACTIVE.get(target.getUUID());
    }
}
