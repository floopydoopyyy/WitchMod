package com.oliver.witchmod.effects.blessings;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectManager;
import com.oliver.witchmod.effects.Blessings;
import com.oliver.witchmod.data.WitchModAttachments;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.TriState;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.EffectState;

/**
 * death doesnt take you, it puts you in a slow golden rebuild instead. you drop everything (that only others can grab),
 * freeze where you fell and knit back together from particles. gets longer each time and eventually breaks
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class BlessingImmortality extends Effect {
    /** where they fell, so they're rooted there */
    private static final Map<UUID, Vec3> DEATH_SPOT = EffectState.session("immortality/death_spot");

    private static final DustParticleOptions GOLD =
            new DustParticleOptions(new Vector3f(1.0F, 0.78F, 0.20F), 1.2F);
    private static final DustParticleOptions WHITE =
            new DustParticleOptions(new Vector3f(1.0F, 1.0F, 0.95F), 1.0F);

    public BlessingImmortality() {
        super(EffectCategory.BLESSING, EffectCostTier.MODERATE, 63, () -> Items.NETHER_STAR);
    }

    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> scryingDetail(ServerPlayer target) {
        if (isRecovering(target)) {
            long left = (target.getData(WitchModAttachments.IMMORTALITY_RECOVERY_END) - target.level().getGameTime()) / 20;
            return java.util.Optional.of(net.minecraft.network.chat.Component.translatable("witchmod.scry.immortality.reviving", Math.max(0, left)));
        }
        int left = Config.IMMORTALITY_MAX_USES.get() - target.getData(WitchModAttachments.IMMORTALITY_USES);
        return java.util.Optional.of(net.minecraft.network.chat.Component.translatable("witchmod.scry.immortality.revives", Math.max(0, left)));
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        target.setData(WitchModAttachments.IMMORTALITY_USES, 0);
        clearRecoveryFlags(target);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        // stripped mid-rebuild, stand them back up so they arent left frozen
        if (isRecovering(target)) {
            target.setHealth(target.getMaxHealth());
        }
        clearRecoveryFlags(target);
        DEATH_SPOT.remove(target.getUUID());
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        long end = target.getData(WitchModAttachments.IMMORTALITY_RECOVERY_END);
        if (end <= 0L) {
            return;
        }
        long now = target.serverLevel().getGameTime();
        if (now < end) {
            tickRebuild(target, now, end);
        } else {
            finishRebuild(target);
        }
    }

    public static boolean isRecovering(ServerPlayer player) {
        long end = player.getData(WitchModAttachments.IMMORTALITY_RECOVERY_END);
        return end > 0L && player.serverLevel().getGameTime() < end;
    }

    public static void beginRecovery(ServerPlayer player) {
        int uses = player.getData(WitchModAttachments.IMMORTALITY_USES) + 1;
        player.setData(WitchModAttachments.IMMORTALITY_USES, uses);

        // everything spills out, tagged so you can never grab it back
        dropEverythingTagged(player);

        // back from the brink, not from full
        player.setHealth(1.0F);
        player.clearFire();
        player.setRemainingFireTicks(0);
        player.fallDistance = 0.0F;
        player.setAirSupply(player.getMaxAirSupply());
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;

        Vec3 spot = player.position();
        DEATH_SPOT.put(player.getUUID(), spot);

        int base = Config.IMMORTALITY_RECOVERY_BASE.get();
        int increment = Config.IMMORTALITY_RECOVERY_INCREMENT.get();
        int recoveryTicks = Math.max(1, base + increment * (uses - 1));  // 8s, 18s, 28s...

        long now = player.serverLevel().getGameTime();
        player.setData(WitchModAttachments.IMMORTALITY_RECOVERY_START, now);
        player.setData(WitchModAttachments.IMMORTALITY_RECOVERY_END, now + recoveryTicks);

        Blessings.IMMORTALITY.value().markDiscoveredByVictim(player);

        // life synergy: a resurrect readies twist of fate's dodge again
        if (com.oliver.witchmod.synergy.Synergies.REBIRTH.activeFor(player)) {
            BlessingTwistOfFate.refreshOnRevive(player);
        }

        player.setData(WitchModAttachments.REVIVE_FLASH_END, now + Config.REVIVE_FLASH_TICKS);

        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, spot.x, spot.y + 1.0, spot.z, 90,
                0.6, 0.9, 0.6, 0.45);
        level.sendParticles(GOLD, spot.x, spot.y + 1.0, spot.z, 80, 0.7, 1.0, 0.7, 0.05);
        level.sendParticles(WHITE, spot.x, spot.y + 1.0, spot.z, 55, 0.7, 1.0, 0.7, 0.05);
        level.sendParticles(ParticleTypes.END_ROD, spot.x, spot.y + 1.0, spot.z, 40, 0.5, 0.9, 0.5, 0.15);
        level.playSound(null, player.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.0F, 0.8F);
    }

    private static void dropEverythingTagged(ServerPlayer player) {
        String owner = player.getUUID().toString();
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            ItemEntity dropped = player.drop(stack, true, false);
            if (dropped != null) {
                dropped.setData(WitchModAttachments.IMMORTALITY_DROP_OWNER, owner);
            }
            inv.setItem(i, ItemStack.EMPTY);
        }
    }

    private static void tickRebuild(ServerPlayer player, long now, long end) {
        long start = player.getData(WitchModAttachments.IMMORTALITY_RECOVERY_START);
        float progress = start >= end ? 1.0F : (float) (now - start) / (float) (end - start);
        progress = Math.max(0.0F, Math.min(1.0F, progress));

        // rooted, client input's locked too
        Vec3 spot = DEATH_SPOT.get(player.getUUID());
        if (spot != null && player.position().distanceToSqr(spot) > 0.02) {
            player.teleportTo(spot.x, spot.y, spot.z);
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.setAirSupply(player.getMaxAirSupply());
        player.clearFire();

        float maxHealth = player.getMaxHealth();
        float wantHealth = 1.0F + (maxHealth - 1.0F) * progress;
        if (wantHealth > player.getHealth()) {
            player.setHealth(wantHealth);
        }

        ServerLevel level = player.serverLevel();
        emitSilhouette(level, player, progress);
        gatherFromAir(level, player, progress);

        int shineInterval = Config.IMMORTALITY_SHINE_SOUND_INTERVAL.get();
        if (shineInterval > 0 && now % shineInterval == 0) {
            float pitch = 1.0F + progress * 0.9F;
            level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                    (float) (double) Config.IMMORTALITY_SHINE_VOLUME.get(), pitch);
        }
    }

    /** the model's hidden client side, so fill the hitbox with particles instead */
    private static void emitSilhouette(ServerLevel level, ServerPlayer player, float progress) {
        AABB box = player.getBoundingBox();
        double w = box.getXsize();
        double h = box.getYsize();
        double d = box.getZsize();
        for (int i = 0; i < 7; i++) {
            double x = box.minX + level.random.nextDouble() * w;
            double y = box.minY + level.random.nextDouble() * h;
            double z = box.minZ + level.random.nextDouble() * d;
            DustParticleOptions dust = level.random.nextFloat() < progress ? WHITE : GOLD;
            level.sendParticles(dust, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    /** rebuilding yourself from the air, motes fly in from all round */
    private static void gatherFromAir(ServerLevel level, ServerPlayer player, float progress) {
        Vec3 centre = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
        for (int i = 0; i < 5; i++) {
            double theta = level.random.nextDouble() * Math.PI * 2.0;
            double phi = Math.acos(2.0 * level.random.nextDouble() - 1.0);
            double r = 1.6 + level.random.nextDouble() * 2.0;
            double ox = Math.sin(phi) * Math.cos(theta);
            double oy = Math.cos(phi);
            double oz = Math.sin(phi) * Math.sin(theta);
            double sx = centre.x + ox * r;
            double sy = centre.y + oy * r;
            double sz = centre.z + oz * r;
            double speed = 0.28;
            DustParticleOptions dust = level.random.nextFloat() < progress ? WHITE : GOLD;
            level.sendParticles(dust, sx, sy, sz, 0, -ox, -oy, -oz, speed);
        }
        if (now(level) % 5 == 0) {
            double theta = level.random.nextDouble() * Math.PI * 2.0;
            double r = 2.5;
            double sx = centre.x + Math.cos(theta) * r;
            double sz = centre.z + Math.sin(theta) * r;
            level.sendParticles(ParticleTypes.END_ROD, sx, centre.y + 1.0, sz, 0,
                    -Math.cos(theta), -0.2, -Math.sin(theta), 0.2);
        }
    }

    private static long now(ServerLevel level) {
        return level.getGameTime();
    }

    private static void finishRebuild(ServerPlayer player) {
        player.setHealth(player.getMaxHealth());
        clearRecoveryFlags(player);
        DEATH_SPOT.remove(player.getUUID());

        ServerLevel level = player.serverLevel();
        Vec3 c = player.position();
        level.sendParticles(ParticleTypes.END_ROD, c.x, c.y + 1.0, c.z, 50, 0.3, 0.6, 0.3, 0.25);
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, c.x, c.y + 1.0, c.z, 25, 0.4, 0.6, 0.4, 0.3);
        level.sendParticles(ParticleTypes.FLASH, c.x, c.y + 1.0, c.z, 1, 0.0, 0.0, 0.0, 0.0);
        level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7F, 1.4F);

        int uses = player.getData(WitchModAttachments.IMMORTALITY_USES);
        if (uses >= Config.IMMORTALITY_MAX_USES.get()) {
            EffectManager.remove(player, Blessings.IMMORTALITY);
        }
    }

    private static void clearRecoveryFlags(ServerPlayer player) {
        player.setData(WitchModAttachments.IMMORTALITY_RECOVERY_START, 0L);
        player.setData(WitchModAttachments.IMMORTALITY_RECOVERY_END, 0L);
    }

    @Override
    public int hookPriority() {
        return 100;
    }

    @Override
    public boolean cheatsDeath(ServerPlayer self, LivingDeathEvent event) {
        beginRecovery(self);
        return true;
    }

    /** untouchable mid-rebuild, no invulnerable flag that could leak on relog */
    @Override
    public void onHurt(ServerPlayer self, LivingIncomingDamageEvent event) {
        if (isRecovering(self)) {
            event.setCanceled(true);
        }
    }

    /** anyone but you can loot your spilled gear while you're rebuilding */
    @SubscribeEvent
    static void onDropPickup(ItemEntityPickupEvent.Pre event) {
        String owner = event.getItemEntity().getData(WitchModAttachments.IMMORTALITY_DROP_OWNER);
        if (!owner.isEmpty()
                && event.getPlayer() instanceof ServerPlayer picker
                && owner.equals(picker.getUUID().toString())
                && isRecovering(picker)) {
            event.setCanPickup(TriState.FALSE);
        }
    }
}
