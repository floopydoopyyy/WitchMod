package com.oliver.witchmod.effects.blessings;

import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraft.world.entity.LivingEntity;

/**
 * the sea looks after its own. swim really fast underwater, faster with dolphin's grace, and aggressive mobs leave you
 * alone in the water. no water breathing though, you still need air
 */
public final class BlessingOceansBlessing extends Effect {
    public static final TagKey<Item> CORALS =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "corals"));

    public BlessingOceansBlessing() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.TUBE_CORAL);
    }

    @Override
    public Optional<TagKey<Item>> sacrificialTag() {
        return Optional.of(CORALS);  // any coral works
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.OCEANS_ACTIVE, 1);
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        if (target.getData(WitchModAttachments.OCEANS_ACTIVE) != 1) {
            target.setData(WitchModAttachments.OCEANS_ACTIVE, 1);  // self heal after respawn
        }
        ServerLevel level = target.serverLevel();
        if (target.isInWater()) {
            AABB pacifyBox = target.getBoundingBox().inflate(Config.OCEANS_PACIFY_RADIUS.get());
            for (Mob mob : level.getEntitiesOfClass(Mob.class, pacifyBox, m -> m.getTarget() == target)) {
                mob.setTarget(null);
            }
        }

        // pull nearby dolphins in, they grant dolphin's grace when close
        if (target.tickCount % 10 == 0) {
            double attract = Config.OCEANS_DOLPHIN_ATTRACT_RADIUS.get();
            double graceRadiusSqr = Config.OCEANS_DOLPHIN_GRACE_RADIUS.get() * Config.OCEANS_DOLPHIN_GRACE_RADIUS.get();
            AABB dolphinBox = target.getBoundingBox().inflate(attract);
            for (net.minecraft.world.entity.animal.Dolphin dolphin : level.getEntitiesOfClass(
                    net.minecraft.world.entity.animal.Dolphin.class, dolphinBox)) {
                dolphin.getNavigation().moveTo(target, Config.OCEANS_DOLPHIN_NAV_SPEED.get());
                if (dolphin.distanceToSqr(target) <= graceRadiusSqr) {
                    // refresh grace directly, vanilla's swim-with-player is unreliable
                    target.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                            net.minecraft.world.effect.MobEffects.DOLPHINS_GRACE, 60, 0, true, false, false));
                }
            }
        }
    }

    @Override
    public void onRemove(ServerPlayer target) {
        target.setData(WitchModAttachments.OCEANS_ACTIVE, -1);
    }

    @Override
    public void onTargeted(ServerPlayer self, LivingEntity by, LivingChangeTargetEvent event) {
        if (self.isInWater()) {
            event.setCanceled(true);
        }
    }
}
