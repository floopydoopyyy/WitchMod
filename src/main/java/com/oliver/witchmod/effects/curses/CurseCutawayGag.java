package com.oliver.witchmod.effects.curses;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.Curses;
import com.oliver.witchmod.entities.SnailEntity;
import com.oliver.witchmod.entities.WitchModEntities;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * cutaway gag. every so often your camera cuts away (family guy style) to another player and you watch some ridiculous
 * gag happen to them. trains, bowling balls, ufos, weddings, the works. you're relocated to an overhead spot to
 * spectate and put back after, and there's a lot of code making sure you always get put back
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class CurseCutawayGag extends Effect {
    /** most fire once, a few play out over the cutaway */
    private enum Gag {
        CREEPER, ANVIL, GOLEM, WOOLIAM, DRIVEBY, DREAM, JUMPED, SNAIL, HOLE, ABDUCTION, LAUNCH,
        TOKYO_DRIFTING, PIED_PIPER, FAKE_TNT, AQUARIUM, I_LIKE_TRAINS, BOWLING, THE_BOUNCER, ANNOYING_MUSIC,
        BOUNCY, MARRIAGE, SPEED, HELICOPTER, PARADE
    }

    /** a varied, mostly passive lineup */
    private static final net.minecraft.world.entity.EntityType<?>[] PARADE_TYPES = {
        net.minecraft.world.entity.EntityType.COW, net.minecraft.world.entity.EntityType.PIG,
        net.minecraft.world.entity.EntityType.SHEEP, net.minecraft.world.entity.EntityType.CHICKEN,
        net.minecraft.world.entity.EntityType.VILLAGER, net.minecraft.world.entity.EntityType.WOLF,
        net.minecraft.world.entity.EntityType.RABBIT, net.minecraft.world.entity.EntityType.CAT,
        net.minecraft.world.entity.EntityType.FOX, net.minecraft.world.entity.EntityType.GOAT,
        net.minecraft.world.entity.EntityType.PANDA, net.minecraft.world.entity.EntityType.ALLAY,
        net.minecraft.world.entity.EntityType.MOOSHROOM, net.minecraft.world.entity.EntityType.ARMADILLO,
        net.minecraft.world.entity.EntityType.POLAR_BEAR, net.minecraft.world.entity.EntityType.SNIFFER
    };

    /** the hard cooldown */
    private static final Map<UUID, Long> COOLDOWN_END = EffectState.saved("cutaway_gag/cooldown_end", Codec.LONG);
    private static final Map<UUID, Long> END_TICK = EffectState.session("cutaway_gag/end_tick");
    private static final Map<UUID, SavedPos> SAVED = EffectState.session("cutaway_gag/saved");
    private static final Map<UUID, ActiveGag> GAG = EffectState.session("cutaway_gag/gag");
    /** so a gag cant repeat within the memory window */
    private static final Map<UUID, java.util.Deque<Gag>> RECENT_GAGS = EffectState.session("cutaway_gag/recent_gags");
    private static final int RECENT_GAG_MEMORY = 3;

    public CurseCutawayGag() {
        super(EffectCategory.CURSE, EffectCostTier.MAJOR, 90, () -> Items.SPYGLASS);
    }

    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> scryingDetail(ServerPlayer target) {
        if (target.getData(WitchModAttachments.CUTAWAY_TARGET) >= 0) {
            return java.util.Optional.of(net.minecraft.network.chat.Component.translatable("witchmod.scry.cutaway.now"));
        }
        Long cd = COOLDOWN_END.get(target.getUUID());
        return java.util.Optional.of(net.minecraft.network.chat.Component.translatable(
                cd != null && target.level().getGameTime() < cd ? "witchmod.scry.cutaway.cooldown" : "witchmod.scry.cutaway.ready"));
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;  // discovered the first time you're yanked into one
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        setCooldown(target, target.level().getGameTime());
    }

    @Override
    public void onTick(ServerPlayer watcher, int ticksRemaining) {
        ServerLevel level = watcher.serverLevel();
        long now = level.getGameTime();
        UUID id = watcher.getUUID();

        // mid-cutaway, the server tick driver handles it
        if (watcher.getData(WitchModAttachments.CUTAWAY_TARGET) >= 0) {
            return;
        }

        // after the hard cooldown, a low ramping chance per second
        Long cd = COOLDOWN_END.get(id);
        if (cd == null) {
            setCooldown(watcher, now);
            return;
        }
        if (now >= cd && now % 20L == 0L) {
            double secs = (now - cd) / 20.0;
            double chance = Math.min(Config.CUTAWAY_MAX_CHANCE.get(),
                    Config.CUTAWAY_BASE_CHANCE.get() + Config.CUTAWAY_RAMP_PER_SECOND.get() * secs);
            if (watcher.getRandom().nextDouble() * 100.0 < chance) {
                startCutaway(watcher, now, null, false);  // nobody to watch, roll again next second
            }
        }
    }

    /** every server tick, so it carries on even if the curse drops mid-gag */
    public static void driveActiveCutaway(ServerPlayer watcher, long now) {
        if (watcher.getData(WitchModAttachments.CUTAWAY_TARGET) < 0) {
            return;
        }
        ServerLevel level = watcher.serverLevel();
        UUID id = watcher.getUUID();

        SavedPos saved = SAVED.get(id);
        ActiveGag gag = GAG.get(id);
        if (saved == null || gag == null) {
            // transient state lost (relog), teleport them home from the saved return spot
            restoreFromReturnTag(watcher, level);
            clearSpectateState(watcher);
            setCooldown(watcher, now);
            return;
        }
        // victim died or left, end it (no strobing)
        LivingEntity victim = level.getEntity(gag.victim) instanceof LivingEntity le ? le : null;
        if (victim == null || !victim.isAlive()) {
            endCutaway(watcher, now);
            return;
        }
        // a misbehaving gag must never strand the watcher
        try {
            if (!gag.started && now >= gag.gagStart) {
                startGag(level, watcher, victim, gag);
                gag.started = true;
            }
            if (gag.started) {
                tickGag(level, watcher, gag, now);
            }
        } catch (Exception e) {
            com.oliver.witchmod.WitchMod.LOGGER.error("[CutawayGag] gag tick failed; ending cutaway", e);
            endCutaway(watcher, now);
            return;
        }
        if (gag.endNow) {
            endCutaway(watcher, now);
            return;
        }
        watcher.setDeltaMovement(Vec3.ZERO);  // hold the vantage steady
        Long end = END_TICK.get(id);
        if (end == null || now >= end) {
            endCutaway(watcher, now);
        }
    }

    @Override
    public void onRemove(ServerPlayer target) {
        if (target.getData(WitchModAttachments.CUTAWAY_TARGET) >= 0) {
            endCutaway(target, target.level().getGameTime());
        }
        UUID id = target.getUUID();
        COOLDOWN_END.remove(id);
        END_TICK.remove(id);
        SAVED.remove(id);
        GAG.remove(id);
        RECENT_GAGS.remove(id);
    }

    /** dying mid-cutaway strobes against the respawn screen, so end it cleanly */
    public static void onWatcherDeath(ServerPlayer watcher) {
        if (watcher.getData(WitchModAttachments.CUTAWAY_TARGET) < 0) {
            return;
        }
        SavedPos saved = SAVED.get(watcher.getUUID());
        ActiveGag gag = GAG.get(watcher.getUUID());
        if (gag != null) {
            finishGag(watcher, gag);
        }
        discardTemps(watcher);
        clearSpectateState(watcher);
        if (saved != null) {
            watcher.setInvisible(saved.invisible);
            watcher.setNoGravity(saved.noGravity);
        }
        setCooldown(watcher, watcher.level().getGameTime());
    }

    @Override
    public List<String> debugArgs() {
        List<String> args = new ArrayList<>();
        args.add("villager");
        args.add("exit");
        for (Gag g : Gag.values()) {
            args.add(g.name().toLowerCase(java.util.Locale.ROOT));
        }
        args.add("object");
        args.add("explode");
        args.add("what");
        return args;
    }

    @Override
    @Nullable
    public String debugForce(ServerPlayer target, @Nullable String arg) {
        if (target.getData(WitchModAttachments.CUTAWAY_TARGET) >= 0) {
            endCutaway(target, target.level().getGameTime());
            return "Ended the active cutaway.";
        }
        // "villager" cuts to the nearest villager for solo testing
        boolean targetVillager = false;
        Gag forced = null;
        if (arg != null && !arg.isBlank()) {
            for (String tok : arg.trim().toLowerCase(java.util.Locale.ROOT).split("\\s+")) {
                if (tok.equals("exit") || tok.equals("off") || tok.isEmpty()) {
                    continue;
                }
                if (tok.equals("villager")) {
                    targetVillager = true;
                    continue;
                }
                int mp = switch (tok) {
                    case "normal", "kiss" -> MARRIAGE_NORMAL;
                    case "object", "objection", "objected" -> MARRIAGE_OBJECT;
                    case "explode", "explosion" -> MARRIAGE_EXPLODE;
                    case "what" -> MARRIAGE_WHAT;
                    default -> -1;
                };
                if (mp >= 0) {
                    forced = Gag.MARRIAGE;
                    forcedMarriagePath = mp;
                    continue;
                }
                try {
                    forced = Gag.valueOf(tok.toUpperCase(java.util.Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    return "Unknown arg '" + tok + "'. Use 'villager' (solo test), a gag name, or a marriage "
                            + "path: normal / object / explode / what.";
                }
            }
        }
        if (startCutaway(target, target.level().getGameTime(), forced, targetVillager)) {
            return "Cutaway started" + (targetVillager ? " on nearest villager" : "")
                    + (forced != null ? " (" + forced.name().toLowerCase(java.util.Locale.ROOT) + ")" : "") + ".";
        }
        return targetVillager ? "No villager within 64 blocks to cut away to." : "No other player online to cut away to.";
    }

    // cutaway lifecycle

    private static void setCooldown(ServerPlayer watcher, long now) {
        COOLDOWN_END.put(watcher.getUUID(), now + Config.CUTAWAY_COOLDOWN_SECONDS.get() * 20L);
    }

    /** random, never the same as last time, never hole unless the ground suits it */
    private static Gag pickGag(ServerLevel level, LivingEntity victim, java.util.Collection<Gag> recent, RandomSource rng) {
        boolean natural = naturalBelow(level, victim);
        // bowling loves a crowd
        if (!recent.contains(Gag.BOWLING)) {
            int cluster = level.getEntitiesOfClass(LivingEntity.class, victim.getBoundingBox().inflate(6.0),
                    e -> e.isAlive() && e != victim).size();
            if (cluster >= Config.CUTAWAY_BOWLING_CLUSTER_MIN.get()
                    && rng.nextDouble() < Math.min(0.7, cluster * Config.CUTAWAY_BOWLING_CLUSTER_WEIGHT.get())) {
                return Gag.BOWLING;
            }
        }
        Gag gag = Gag.CREEPER;
        for (int tries = 0; tries < 24; tries++) {
            gag = Gag.values()[rng.nextInt(Gag.values().length)];
            if (gag == Gag.HOLE && !natural) {
                continue;
            }
            if (recent.contains(gag)) {
                continue;  // bias away from the last few
            }
            return gag;
        }
        return gag == Gag.HOLE && !natural ? Gag.CREEPER : gag;
    }

    private static boolean startCutaway(ServerPlayer watcher, long now, @Nullable Gag forced, boolean targetVillager) {
        ServerLevel level = watcher.serverLevel();
        RandomSource rng = watcher.getRandom();
        LivingEntity victim;
        if (targetVillager) {
            victim = level.getEntitiesOfClass(Villager.class, watcher.getBoundingBox().inflate(64.0), Villager::isAlive)
.stream().min(java.util.Comparator.comparingDouble(watcher::distanceToSqr)).orElse(null);
            if (victim == null) {
                return false;
            }
        } else {
            List<ServerPlayer> candidates = new ArrayList<>();
            for (ServerPlayer p : level.players()) {
                if (p != watcher && p.isAlive() && !p.isSpectator()) {
                    candidates.add(p);
                }
            }
            if (candidates.isEmpty()) {
                return false;
            }
            victim = candidates.get(rng.nextInt(candidates.size()));
        }

        java.util.Deque<Gag> recent = RECENT_GAGS.computeIfAbsent(watcher.getUUID(), k -> new java.util.ArrayDeque<>());
        Gag gag = forced != null ? forced : pickGag(level, victim, recent, rng);
        recent.addFirst(gag);
        while (recent.size() > RECENT_GAG_MEMORY) {
            recent.removeLast();
        }

        // save where the watcher really is, then move them (invisible, no gravity) to the vantage
        SavedPos saved = new SavedPos(watcher.getX(), watcher.getY(), watcher.getZ(),
                watcher.getYRot(), watcher.getXRot(), watcher.isInvisible(), watcher.isNoGravity());
        SAVED.put(watcher.getUUID(), saved);
        // saved too, so a relog mid-cutaway can still get them home
        watcher.setData(WitchModAttachments.CUTAWAY_RETURN, saved.toTag(level.dimension()));

        Vec3 vantage = computeVantage(level, victim, rng);
        Vec3 centre = victim.position().add(0.0, victim.getBbHeight() * 0.5, 0.0);
        float[] look = lookAngles(vantage.add(0.0, watcher.getEyeHeight(), 0.0), centre);
        watcher.setInvisible(true);
        // hold non-flyers up with nogravity, flying players are already held and toggling it breaks flight
        if (!watcher.getAbilities().flying) {
            watcher.setNoGravity(true);
        }
        watcher.teleportTo(level, vantage.x, vantage.y, vantage.z, look[0], look[1]);
        watcher.setDeltaMovement(Vec3.ZERO);
        watcher.hurtMarked = true;
        watcher.fallDistance = 0;
        watcher.onUpdateAbilities();  // resync flight so it's not left stuck

        int delMin = Config.CUTAWAY_GAG_DELAY_MIN_TICKS.get();
        int delMax = Math.max(delMin, Config.CUTAWAY_GAG_DELAY_MAX_TICKS.get());
        long gagStart = now + delMin + rng.nextInt(delMax - delMin + 1);
        int durMin = Config.CUTAWAY_DURATION_MIN_TICKS.get();
        int durMax = Math.max(durMin, Config.CUTAWAY_DURATION_MAX_TICKS.get());

        GAG.put(watcher.getUUID(), new ActiveGag(gag, victim.getUUID(), gagStart));
        END_TICK.put(watcher.getUUID(), gagStart + durMin + rng.nextInt(durMax - durMin + 1));
        watcher.setData(WitchModAttachments.CUTAWAY_TARGET, victim.getId());
        Curses.CUTAWAY_GAG.get().markDiscoveredByVictim(watcher);
        sendCutawayIntro(watcher, victim);
        return true;
    }

    private static void sendCutawayIntro(ServerPlayer watcher, LivingEntity victim) {
        watcher.playNotifySound(com.oliver.witchmod.data.WitchModSounds.PACING_CLICK.get(), SoundSource.MASTER, 0.9F, 1.0F);
    }

    private static void endCutaway(ServerPlayer watcher, long now) {
        // unstick the camera and kill loops first, so even if something below throws they're freed
        watcher.setData(WitchModAttachments.CUTAWAY_TARGET, -1);
        watcher.setData(WitchModAttachments.CUTAWAY_LOOP, -1);
        watcher.setData(WitchModAttachments.CUTAWAY_LOOK, -1);

        ActiveGag gag = GAG.get(watcher.getUUID());
        if (gag != null) {
            try {
                finishGag(watcher, gag);
            } catch (Exception e) {
                com.oliver.witchmod.WitchMod.LOGGER.error("[CutawayGag] finishGag failed", e);
            }
        }
        SavedPos saved = SAVED.remove(watcher.getUUID());
        discardTemps(watcher);
        GAG.remove(watcher.getUUID());
        END_TICK.remove(watcher.getUUID());

        if (saved != null) {
            restoreTo(watcher, watcher.serverLevel(), saved, null);
        } else {
            // transient state's gone, use the saved return spot
            net.minecraft.nbt.CompoundTag ret = watcher.getData(WitchModAttachments.CUTAWAY_RETURN);
            if (ret != null && ret.contains("x")) {
                restoreTo(watcher, watcher.serverLevel(), SavedPos.fromTag(ret), null);
            } else {
                watcher.setInvisible(false);
                watcher.setNoGravity(false);
                watcher.onUpdateAbilities();
            }
        }
        watcher.setData(WitchModAttachments.CUTAWAY_RETURN, new net.minecraft.nbt.CompoundTag());
        setCooldown(watcher, now);
    }

    /** on death, respawn handles the teleport */
    private static void clearSpectateState(ServerPlayer watcher) {
        watcher.setData(WitchModAttachments.CUTAWAY_TARGET, -1);
        watcher.setData(WitchModAttachments.CUTAWAY_LOOP, -1);
        watcher.setData(WitchModAttachments.CUTAWAY_LOOK, -1);
        watcher.setData(WitchModAttachments.CUTAWAY_RETURN, new net.minecraft.nbt.CompoundTag());
        SAVED.remove(watcher.getUUID());
        GAG.remove(watcher.getUUID());
        END_TICK.remove(watcher.getUUID());
    }

    /** the slide/run away entities go, real threats stay */
    private static void discardTemps(ServerPlayer watcher) {
        ActiveGag gag = GAG.get(watcher.getUUID());
        if (gag != null) {
            for (int tempId : gag.temps) {
                var e = watcher.serverLevel().getEntity(tempId);
                if (e != null) {
                    e.discard();
                }
            }
        }
    }

    /** a hit mid-cutaway might snap them back early */
    public static void onWatcherHit(ServerPlayer watcher) {
        if (watcher.getData(WitchModAttachments.CUTAWAY_TARGET) < 0) {
            return;
        }
        if (watcher.getRandom().nextInt(100) < Config.CUTAWAY_HIT_END_CHANCE.get()) {
            endCutaway(watcher, watcher.level().getGameTime());
        }
    }

    private static void finishGag(ServerPlayer watcher, ActiveGag gag) {
        ServerLevel level = watcher.serverLevel();
        for (BlockPos p : gag.placed) {
            if (level.getBlockState(p).is(Blocks.RAIL) || level.getBlockState(p).is(Blocks.RED_CARPET)) {
                level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
            }
        }
        LivingEntity victim = level.getEntity(gag.victim) instanceof LivingEntity le ? le : null;
        switch (gag.gag) {
            case AQUARIUM -> {
                for (int id : gag.flock) {
                    if (level.getEntity(id) != null) {
                        level.getEntity(id).setNoGravity(false);  // they drop and flop like normal
                    }
                }
            }
            case GOLEM -> {
                for (int id : gag.flock) {
                    if (level.getEntity(id) instanceof LivingEntity golem) {
                        golem.removeEffect(MobEffects.MOVEMENT_SPEED);
                        golem.removeEffect(MobEffects.DAMAGE_BOOST);  // back to a plain (still angry) golem
                    }
                }
            }
            case ANNOYING_MUSIC -> watcher.setData(WitchModAttachments.CUTAWAY_MUSIC_END, Long.MIN_VALUE);
            case BOUNCY -> {
                if (victim instanceof ServerPlayer p && gag.priorBouncy != -2) {
                    p.setData(WitchModAttachments.BOUNCY_ACTIVE, gag.priorBouncy);
                }
            }
            case MARRIAGE -> {
                watcher.setData(WitchModAttachments.CUTAWAY_LOOK, -1);
                if (victim != null) {
                    victim.setInvulnerable(false);
                    victim.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
                    victim.removeEffect(MobEffects.JUMP);
                    stopWedding(level, victim);
                }
            }
            case PARADE -> {
                if (victim != null) {
                    stopParade(level, victim);
                }
            }
            default -> { }
        }
    }

    private static void spawnTrainCarts(ServerLevel level, LivingEntity victim, ActiveGag active) {
        RandomSource rng = level.random;
        EntityType<?>[] riders = {EntityType.VILLAGER, EntityType.COW};
        Vec3 dir = active.heliDir;
        // the line the carts are pinned to
        active.trainAlongX = dir.x != 0;
        active.trainY = victim.getY() + 0.3;
        active.trainPerp = active.trainAlongX ? victim.getZ() : victim.getX();
        Vec3 firstSpawn = victim.position().subtract(dir.scale(9.0));
        for (int i = 0; i < Config.CUTAWAY_TRAIN_COUNT.get(); i++) {
            Vec3 spawn = victim.position().subtract(dir.scale(9 + i * 2.0));
            var cart = new net.minecraft.world.entity.vehicle.Minecart(level, spawn.x, victim.getY() + 0.3, spawn.z);
            cart.noPhysics = true;
            level.addFreshEntity(cart);
            var rider = riders[rng.nextInt(riders.length)].spawn(level, BlockPos.containing(spawn), MobSpawnType.EVENT);
            if (rider != null) {
                rider.startRiding(cart, true);
                active.temps.add(rider.getId());
            }
            active.temps.add(cart.getId());
            active.flock.add(cart.getId());
        }
        level.playSound(null, BlockPos.containing(firstSpawn), com.oliver.witchmod.data.WitchModSounds.CUTAWAY_TRAIN_ROLL.get(), SoundSource.HOSTILE, 1.0F, 1.0F);
    }

    private static void trainHit(ServerLevel level, LivingEntity victim, net.minecraft.world.entity.Entity cart) {
        victim.hurt(com.oliver.witchmod.data.WitchModDamageTypes.train(level), (float) (double) Config.CUTAWAY_TRAIN_DAMAGE.get());
        Vec3 push = victim.position().subtract(cart.position()).normalize().scale(2.6).add(0.0, 1.0, 0.0);
        victim.setDeltaMovement(push);
        victim.hurtMarked = true;
        level.playSound(null, victim.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.0F, 0.5F);
        cart.discard();
    }

    private static void rollNextBowl(ActiveGag active, long elapsed, RandomSource rng) {
        if (active.bowlCount < 4 && rng.nextInt(100) < 50) {
            active.nextBowlTick = (int) elapsed + 20 + rng.nextInt(41);
        }
    }

    private static void throwBowlingBall(ServerLevel level, LivingEntity victim, ActiveGag active) {
        Vec3 from = ringPos(victim, 10.0, level.random).getCenter();
        var ball = FallingBlockEntity.fall(level, BlockPos.containing(from), Blocks.BLACK_CONCRETE.defaultBlockState());
        ball.setNoGravity(true);
        ball.noPhysics = true;  // never stopped by terrain, it'd never connect otherwise
        ball.time = 1;
        ball.setDeltaMovement(victim.position().add(0, 0.5, 0).subtract(from).normalize().scale(1.4));
        active.temps.add(ball.getId());
        active.flock.add(ball.getId());
        active.bowlCount++;
        level.playSound(null, BlockPos.containing(from), com.oliver.witchmod.data.WitchModSounds.CUTAWAY_BALL_THROW.get(), SoundSource.HOSTILE, 1.0F, 1.0F);
    }

    private static void bowlPin(ServerLevel level, net.minecraft.world.entity.Entity ball, LivingEntity pin, Vec3 dir) {
        pin.hurt(com.oliver.witchmod.data.WitchModDamageTypes.bowling(level), (float) (double) Config.CUTAWAY_BOWLING_DAMAGE.get());
        // pins scatter like real bowling pins
        Vec3 launch = dir.scale(1.3).add((level.random.nextDouble() - 0.5) * 0.4, 0.55, (level.random.nextDouble() - 0.5) * 0.4);
        pin.setDeltaMovement(pin.getDeltaMovement().add(launch));
        pin.hurtMarked = true;
        pin.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 3));
        pin.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 1));
        level.playSound(null, pin.blockPosition(), com.oliver.witchmod.data.WitchModSounds.CUTAWAY_BOWLING_STRIKE.get(),
                SoundSource.HOSTILE, 1.0F, 0.9F + level.random.nextFloat() * 0.3F);
    }

    /** the bouncer uses the bodyguard's exact voice lines */
    private static void bouncerLine(ServerLevel level, LivingEntity victim, RandomSource rng) {
        String key = rng.nextBoolean() ? "warning" : "aggression";
        if (!com.oliver.witchmod.data.BodyguardLines.has(key)) {
            key = "warning";
        }
        java.util.List<String> tree = com.oliver.witchmod.data.BodyguardLines.pickTree(key, rng);
        if (tree.isEmpty()) {
            return;
        }
        Component message = Component.literal("<Bodyguard> "
                + tree.get(rng.nextInt(tree.size())).replace("{player}", victimName(victim)));
        double radius = Config.BODYGUARD_CHAT_RADIUS.get();
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(victim) < radius * radius) {
                p.sendSystemMessage(message);
            }
        }
    }

    private static String victimName(LivingEntity victim) {
        return victim.getName().getString();
    }

    // marriage (four comical paths and some cinematic camera work)

    static final int MARRIAGE_NORMAL = 0, MARRIAGE_OBJECT = 1, MARRIAGE_EXPLODE = 2, MARRIAGE_WHAT = 3;
    /** -1 = roll randomly */
    private static int forcedMarriagePath = -1;

    private static void startMarriage(ServerLevel level, ServerPlayer watcher, LivingEntity victim, ActiveGag active, RandomSource rng) {
        victim.setInvulnerable(true);
        // no jump effect, amp 128 is a launch pad not "no jump". slowness does the job
        victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 32000, 250, false, false));

        Vec3 look = victim.getLookAngle();
        Vec3 aisle = new Vec3(look.x, 0.0, look.z);
        aisle = aisle.lengthSqr() < 1.0e-4 ? new Vec3(1, 0, 0) : aisle.normalize();
        active.marriageAisle = aisle;
        Vec3 perp = new Vec3(aisle.z, 0.0, -aisle.x);

        boolean alongX = Math.abs(aisle.x) >= Math.abs(aisle.z);
        BlockPos foot = victim.blockPosition();
        for (int d = -1; d <= 4; d++) {
            BlockPos p = alongX ? foot.offset(d, 0, 0) : foot.offset(0, 0, d);
            if (level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                    && !level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty()) {
                level.setBlockAndUpdate(p, Blocks.RED_CARPET.defaultBlockState());
                active.placed.add(p);
            }
        }

        // usually a villager, sometimes comically not
        Vec3 spouseAt = victim.position().add(aisle.scale(2.5));
        EntityType<?> spouseType = EntityType.VILLAGER;
        if (rng.nextInt(100) < 35) {
            EntityType<?>[] silly = {EntityType.PIG, EntityType.COW, EntityType.CHICKEN, EntityType.MOOSHROOM,
                    EntityType.ZOMBIE_VILLAGER, EntityType.SNIFFER, EntityType.PUFFERFISH, EntityType.SLIME};
            spouseType = silly[rng.nextInt(silly.length)];
        }
        String name = com.oliver.witchmod.data.SolicitorLines.randomName(rng);
        var spouse = spouseType.spawn(level, BlockPos.containing(spouseAt), MobSpawnType.EVENT);
        if (spouse instanceof Mob m) {
            m.setCustomName(Component.literal(name));
            m.setInvulnerable(true);
            m.setNoAi(true);
            m.setPos(spouseAt.x, victim.getY(), spouseAt.z);
            m.setYRot((float) (Mth.atan2(aisle.x, -aisle.z) * (180.0 / Math.PI)));
            m.yHeadRot = m.getYRot();
            m.yBodyRot = m.getYRot();
            active.temps.add(m.getId());
            active.marriageSpouseId = m.getId();
        }

        Vec3 offAt = victim.position().add(aisle.scale(1.25)).add(perp.scale(1.8));
        var officiant = EntityType.VILLAGER.spawn(level, BlockPos.containing(offAt), MobSpawnType.EVENT);
        if (officiant != null) {
            officiant.setCustomName(Component.translatable("witchmod.name.officiant"));
            officiant.setInvulnerable(true);
            officiant.setNoAi(true);
            officiant.setPos(offAt.x, victim.getY(), offAt.z);
            officiant.setYRot((float) (Mth.atan2(perp.x, -perp.z) * (180.0 / Math.PI)));
            officiant.yHeadRot = officiant.getYRot();
            officiant.yBodyRot = officiant.getYRot();
            active.temps.add(officiant.getId());
            active.marriageOfficiantId = officiant.getId();
        }

        EntityType<?>[] guestTypes = {EntityType.VILLAGER, EntityType.VILLAGER, EntityType.VILLAGER,
                EntityType.ALLAY, EntityType.CAT, EntityType.WANDERING_TRADER};
        for (int side = -1; side <= 1; side += 2) {
            for (int row = 0; row < 3; row++) {
                Vec3 g = victim.position().add(aisle.scale(-0.6 + row * 1.5)).add(perp.scale(side * 2.7));
                EntityType<?> gt = guestTypes[rng.nextInt(guestTypes.length)];
                var guest = gt.spawn(level, BlockPos.containing(g), MobSpawnType.EVENT);
                if (guest instanceof Mob gm) {
                    gm.setInvulnerable(true);
                    gm.setNoAi(true);
                    gm.setPos(g.x, victim.getY(), g.z);
                    gm.setYRot((float) (Mth.atan2(-side * perp.x, side * perp.z) * (180.0 / Math.PI)));
                    gm.yHeadRot = gm.getYRot();
                    gm.yBodyRot = gm.getYRot();
                    active.temps.add(gm.getId());
                    active.marriageGuests.add(gm.getId());
                }
            }
        }

        // ceremony script from the editable list
        active.marriageScript.add(com.oliver.witchmod.data.MarriageLines.pick("open", rng, "We are gathered here today..."));
        active.marriageScript.add(com.oliver.witchmod.data.MarriageLines.pick("vows", rng, "Do you, {v}, take {s}?")
.replace("{v}", victimName(victim)).replace("{s}", name));
        active.marriageScript.add(com.oliver.witchmod.data.MarriageLines.pick("pronounce", rng, "I now pronounce you married!")
.replace("{v}", victimName(victim)).replace("{s}", name));

        active.marriagePath = forcedMarriagePath >= 0 ? forcedMarriagePath : rng.nextInt(4);
        forcedMarriagePath = -1;

        // each path needs enough ticks for its last beat
        int base = Config.CUTAWAY_MARRIAGE_TICKS.get();
        int total = switch (active.marriagePath) {
            case MARRIAGE_OBJECT -> Math.max(base, 720);
            case MARRIAGE_EXPLODE -> Math.max(base, 480);
            case MARRIAGE_WHAT -> Math.max(base, 440);
            default -> Math.max(base, 500);
        };
        END_TICK.put(watcher.getUUID(), active.gagStart + total);

        marriageSay(level, watcher, victim, "§d❤ A wedding! §f" + victimName(victim) + " §d& §f" + name + " §d❤");
        level.playSound(null, victim.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 0.8F, 1.0F);
        // played once, outlasts the scene
        level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                com.oliver.witchmod.data.WitchModSounds.CUTAWAY_WEDDING.get(), SoundSource.RECORDS, 1.0F, 1.0F);
    }

    private static void stopWedding(ServerLevel level, LivingEntity victim) {
        var id = com.oliver.witchmod.data.WitchModSounds.CUTAWAY_WEDDING.get().getLocation();
        var pkt = new net.minecraft.network.protocol.game.ClientboundStopSoundPacket(id, SoundSource.RECORDS);
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(victim) < 64.0 * 64.0) {
                p.connection.send(pkt);
            }
        }
    }

    private static void stopParade(ServerLevel level, LivingEntity victim) {
        var drum = new net.minecraft.network.protocol.game.ClientboundStopSoundPacket(
                com.oliver.witchmod.data.WitchModSounds.CUTAWAY_PARADE_DRUM.get().getLocation(), SoundSource.RECORDS);
        var march = new net.minecraft.network.protocol.game.ClientboundStopSoundPacket(
                com.oliver.witchmod.data.WitchModSounds.CUTAWAY_PARADE_MARCH.get().getLocation(), SoundSource.RECORDS);
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(victim) < 64.0 * 64.0) {
                p.connection.send(drum);
                p.connection.send(march);
            }
        }
    }

    private static void marriageSay(ServerLevel level, ServerPlayer watcher, LivingEntity victim, String msg) {
        Component c = Component.literal(msg);
        watcher.sendSystemMessage(c);
        for (ServerPlayer p : level.players()) {
            if (p != watcher && p.distanceToSqr(victim) < 48.0 * 48.0) {
                p.sendSystemMessage(c);
            }
        }
    }

    private static Vec3 rotY(Vec3 v, double deg) {
        double r = Math.toRadians(deg);
        double c = Math.cos(r);
        double s = Math.sin(r);
        return new Vec3(v.x * c - v.z * s, 0.0, v.x * s + v.z * c);
    }

    /** the camera is the watcher's body, orbiting the focus */
    private static void camShot(ActiveGag a, Vec3 focus, double dist, double height, double angleDeg, double lerp) {
        Vec3 base = rotY(a.marriageAisle.scale(-1.0), angleDeg);  // -aisle = in front of their face
        base = base.lengthSqr() < 1.0e-6 ? new Vec3(1, 0, 0) : base.normalize();
        a.camTarget = focus.add(base.x * dist, height, base.z * dist);
        a.camLerp = lerp;
    }

    /** a hard cut (lerp >= 1) or a smooth push */
    private static void applyCam(ServerLevel level, ServerPlayer watcher, ActiveGag a) {
        if (a.camTarget == null) {
            return;
        }
        Vec3 cur = watcher.position();
        Vec3 next = a.camLerp >= 1.0 ? a.camTarget : cur.lerp(a.camTarget, a.camLerp);
        watcher.teleportTo(level, next.x, next.y, next.z, watcher.getYRot(), watcher.getXRot());
        watcher.setDeltaMovement(Vec3.ZERO);
        watcher.hurtMarked = true;
        watcher.fallDistance = 0;
    }

    private static void officiantSay(ServerLevel level, ServerPlayer watcher, LivingEntity victim, String line) {
        marriageSay(level, watcher, victim, "§7[Officiant] " + line);
    }

    private static void marriagePetals(ServerLevel level, LivingEntity victim, ActiveGag a, Vec3 couple) {
        Vec3 along = a.marriageAisle.scale((level.random.nextDouble() - 0.3) * 4.0);
        Vec3 side = new Vec3(a.marriageAisle.z, 0, -a.marriageAisle.x).scale((level.random.nextDouble() - 0.5) * 5.0);
        double px = victim.getX() + along.x + side.x;
        double pz = victim.getZ() + along.z + side.z;
        level.sendParticles(ParticleTypes.CHERRY_LEAVES, px, victim.getY() + 3.2, pz, 1, 0.2, 0.0, 0.2, 0.0);
        if (level.random.nextInt(4) == 0) {
            level.sendParticles(ParticleTypes.HEART, couple.x, couple.y + 0.5, couple.z, 2, 0.6, 0.5, 0.6, 0.0);
        }
    }

    private static void guestsReact(ServerLevel level, ActiveGag a, boolean hop, net.minecraft.sounds.SoundEvent sound, float pitch) {
        for (int id : a.marriageGuests) {
            if (level.getEntity(id) instanceof LivingEntity g) {
                if (hop) {
                    g.setDeltaMovement((level.random.nextDouble() - 0.5) * 0.1, 0.42, (level.random.nextDouble() - 0.5) * 0.1);
                    g.hurtMarked = true;
                }
                if (level.random.nextInt(3) == 0) {
                    level.playSound(null, g.blockPosition(), sound, SoundSource.HOSTILE, 0.7F, pitch + (level.random.nextFloat() - 0.5F) * 0.2F);
                }
            }
        }
    }

    private static void tickMarriage(ServerLevel level, ServerPlayer watcher, LivingEntity victim, ActiveGag a, long elapsed) {
        // pin the couple at the altar
        victim.setDeltaMovement(Vec3.ZERO);
        victim.hurtMarked = true;
        victim.fallDistance = 0;
        LivingEntity spouse = a.marriageSpouseId >= 0 && level.getEntity(a.marriageSpouseId) instanceof LivingEntity s ? s : null;
        Vec3 couple = spouse != null
                ? victim.position().add(spouse.position()).scale(0.5).add(0.0, 1.0, 0.0)
                : victim.position().add(0.0, 1.0, 0.0);

        // shared intro, deliberately slow
        if (elapsed == 0) {
            camShot(a, couple, 8.5, 4.6, 0, 1.0);
        } else if (elapsed == 45) {
            camShot(a, couple, 5.8, 2.8, 8, 0.022);
            officiantSay(level, watcher, victim, a.marriageScript.isEmpty() ? "Dearly beloved..." : a.marriageScript.get(0));
        } else if (elapsed == 135) {
            camShot(a, couple, 4.6, 1.5, 72, 0.028);
        } else if (elapsed == 205) {
            if (a.marriageScript.size() > 1) {
                officiantSay(level, watcher, victim, a.marriageScript.get(1));
            }
        } else if (elapsed == 265) {
            camShot(a, couple, 3.4, 1.9, 152, 0.035);
        }

        switch (a.marriagePath) {
            case MARRIAGE_OBJECT -> tickMarriageObject(level, watcher, victim, spouse, couple, a, elapsed);
            case MARRIAGE_EXPLODE -> tickMarriageExplode(level, watcher, victim, spouse, couple, a, elapsed);
            case MARRIAGE_WHAT -> tickMarriageWhat(level, watcher, victim, spouse, couple, a, elapsed);
            default -> tickMarriageNormal(level, watcher, victim, spouse, couple, a, elapsed);
        }

        // petals throughout, unless the explode path ruined the mood
        if (elapsed % 2 == 0 && !(a.marriagePath == MARRIAGE_EXPLODE && elapsed >= 240)) {
            marriagePetals(level, victim, a, couple);
        }
        applyCam(level, watcher, a);
    }

    /** path 0: a lovely wedding. pronounce, kiss, fanfare, cheers */
    private static void tickMarriageNormal(ServerLevel level, ServerPlayer watcher, LivingEntity victim, @Nullable LivingEntity spouse, Vec3 couple, ActiveGag a, long elapsed) {
        if (elapsed == 300) {
            camShot(a, couple, 2.6, 1.7, 15, 0.03);
            if (a.marriageScript.size() > 2) {
                officiantSay(level, watcher, victim, a.marriageScript.get(2));
            }
            level.playSound(null, victim.blockPosition(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.HOSTILE, 1.0F, 1.2F);
        } else if (elapsed == 375) {
            camShot(a, couple, 2.0, 1.7, 20, 0.04);
            officiantSay(level, watcher, victim, "You may kiss...");
        } else if (elapsed == 430) {
            camShot(a, couple, 1.7, 1.7, 24, 1.0);
            marriageSay(level, watcher, victim, com.oliver.witchmod.data.MarriageLines.pick("kiss", level.random,
                    "§d💍 They kissed! {v} & {s} are married! 💍")
.replace("{v}", victimName(victim)).replace("{s}", spouseName(spouse)));
            level.sendParticles(ParticleTypes.HEART, couple.x, couple.y + 0.5, couple.z, 60, 0.7, 0.7, 0.7, 0.15);
            level.playSound(null, victim.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.HOSTILE, 1.0F, 1.4F);
            level.playSound(null, victim.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 1.0F, 1.5F);
            guestsReact(level, a, true, SoundEvents.VILLAGER_CELEBRATE, 1.1F);
            if (spouse != null) {
                spouse.setDeltaMovement(victim.position().subtract(spouse.position()).normalize().scale(0.12));
                spouse.hurtMarked = true;
            }
        } else if (elapsed >= 445 && elapsed % 3 == 0) {
            camShot(a, couple, 2.8, 1.6, 24 + (elapsed - 445) * 0.7, 0.10);
            if (elapsed % 45 == 0) {
                guestsReact(level, a, true, SoundEvents.VILLAGER_YES, 1.1F);
            }
        }
    }

    /** path 1: objection. a player mimic bursts in and it's all off */
    private static void tickMarriageObject(ServerLevel level, ServerPlayer watcher, LivingEntity victim, @Nullable LivingEntity spouse, Vec3 couple, ActiveGag a, long elapsed) {
        RandomSource rng = level.random;
        if (elapsed == 300) {
            // mid sentence, the record scratch beat
            camShot(a, couple, 2.6, 0.6, 0, 1.0);
            if (a.marriageScript.size() > 2) {
                officiantSay(level, watcher, victim, a.marriageScript.get(2) + "§7...");
            }
            level.playSound(null, victim.blockPosition(), SoundEvents.NOTE_BLOCK_DIDGERIDOO.value(), SoundSource.HOSTILE, 1.0F, 0.5F);
        } else if (elapsed == 350) {
            LivingEntity objector = spawnObjector(level, victim, a, rng);
            String oName = objector != null ? objector.getName().getString() : "Someone";
            stopWedding(level, victim);  // an absurd twist, the music cuts dead
            marriageSay(level, watcher, victim, "§4§l" + oName + ": I OBJECT!!!");
            level.playSound(null, victim.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.2F, 0.8F);
            level.playSound(null, victim.blockPosition(), SoundEvents.GOAT_SCREAMING_AMBIENT, SoundSource.HOSTILE, 1.2F, 1.0F);
            guestsReact(level, a, false, SoundEvents.VILLAGER_NO, 0.8F);
            if (objector != null) {
                watcher.setData(WitchModAttachments.CUTAWAY_LOOK, objector.getId());
                aimCameraAtObjector(a, objector, couple);
                a.camLerp = 1.0;
            }
        } else if (elapsed > 350 && elapsed < 665) {
            LivingEntity objector = a.marriageObjectorId >= 0 && level.getEntity(a.marriageObjectorId) instanceof LivingEntity o ? o : null;
            if (objector != null && watcher.getData(WitchModAttachments.CUTAWAY_LOOK) == objector.getId()) {
                Vec3 toCouple = couple.subtract(objector.position());
                toCouple = new Vec3(toCouple.x, 0, toCouple.z);
                if (toCouple.lengthSqr() > 9.0) {
                    Vec3 step = toCouple.normalize().scale(0.03);
                    objector.setPos(objector.getX() + step.x, objector.getY(), objector.getZ() + step.z);
                    objector.setYRot((float) (Mth.atan2(-toCouple.x, toCouple.z) * (180.0 / Math.PI)));
                    objector.yHeadRot = objector.getYRot();
                    objector.yBodyRot = objector.getYRot();
                }
                aimCameraAtObjector(a, objector, couple);
                a.camLerp = 0.06;
            }
            // ~50 ticks apart so every line and cut is readable
            if (elapsed == 405 || elapsed == 505 || elapsed == 620) {
                LivingEntity o = a.marriageObjectorId >= 0 && level.getEntity(a.marriageObjectorId) instanceof LivingEntity oo ? oo : null;
                if (o != null) {
                    marriageSay(level, watcher, victim, "§c" + o.getName().getString() + ": "
                            + com.oliver.witchmod.data.MarriageLines.pick("objector", rng, "You were supposed to marry ME!"));
                    level.playSound(null, o.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.HOSTILE, 1.0F, 0.9F);
                }
            } else if (elapsed == 455 || elapsed == 565) {
                watcher.setData(WitchModAttachments.CUTAWAY_LOOK, -1);
                camShot(a, couple, 2.3, 1.5, 20, 1.0);
                guestsReact(level, a, false, SoundEvents.VILLAGER_AMBIENT, 0.7F);
                if (spouse != null) {
                    spouse.setDeltaMovement(0, 0.3, 0);
                    spouse.hurtMarked = true;
                }
            } else if (elapsed == 500 || elapsed == 590) {
                LivingEntity o = a.marriageObjectorId >= 0 && level.getEntity(a.marriageObjectorId) instanceof LivingEntity oo ? oo : null;
                if (o != null) {
                    watcher.setData(WitchModAttachments.CUTAWAY_LOOK, o.getId());
                    aimCameraAtObjector(a, o, couple);
                    a.camLerp = 1.0;
                }
            }
        } else if (elapsed == 665) {
            // the wedding's off, spouse bolts
            watcher.setData(WitchModAttachments.CUTAWAY_LOOK, -1);
            camShot(a, couple, 5.2, 2.6, 30, 1.0);
            marriageSay(level, watcher, victim, com.oliver.witchmod.data.MarriageLines.pick("objected", rng,
                    "§eThe wedding is OFF! {s} runs after their true love...").replace("{v}", victimName(victim)).replace("{s}", spouseName(spouse)));
            guestsReact(level, a, false, SoundEvents.VILLAGER_NO, 0.9F);
            if (spouse != null && level.getEntity(a.marriageSpouseId) instanceof Mob sm) {
                sm.setNoAi(false);
                sm.setDeltaMovement(a.marriageAisle.scale(1.3).add(0, 0.4, 0));
                sm.hurtMarked = true;
            }
            LivingEntity objector = a.marriageObjectorId >= 0 && level.getEntity(a.marriageObjectorId) instanceof LivingEntity o ? o : null;
            if (objector != null) {
                level.sendParticles(ParticleTypes.HEART, objector.getX(), objector.getY() + 1.8, objector.getZ(), 12, 0.4, 0.4, 0.4, 0.0);
            }
        } else if (elapsed > 665 && elapsed % 3 == 0) {
            camShot(a, couple, 5.2, 2.6, 30 + (elapsed - 665) * 0.6, 0.08);
        }
    }

    /** path 2: explode. the spouse just goes off. deadpan death line */
    private static void tickMarriageExplode(ServerLevel level, ServerPlayer watcher, LivingEntity victim, @Nullable LivingEntity spouse, Vec3 couple, ActiveGag a, long elapsed) {
        if (elapsed == 300 && spouse != null) {
            stopWedding(level, victim);
            watcher.setData(WitchModAttachments.CUTAWAY_LOOK, a.marriageSpouseId);
            camShot(a, spouse.position().add(0, spouse.getBbHeight() * 0.5, 0), 2.4, 1.0, 10, 1.0);
            a.camLerp = 0.04;
            level.playSound(null, spouse.blockPosition(), SoundEvents.TNT_PRIMED, SoundSource.HOSTILE, 1.0F, 0.8F);
        } else if (elapsed > 300 && elapsed < 385 && spouse != null) {
            camShot(a, spouse.position().add(0, spouse.getBbHeight() * 0.5, 0), 2.4, 1.0, 10, 0.05);
            level.sendParticles(ParticleTypes.SMOKE, spouse.getX(), spouse.getY() + 0.8, spouse.getZ(),
                    1 + (int) ((elapsed - 300) / 20), 0.3, 0.4, 0.3, 0.01);
            if (elapsed % 10 == 0) {
                level.playSound(null, spouse.blockPosition(), SoundEvents.TNT_PRIMED, SoundSource.HOSTILE, 0.4F, 1.6F);
            }
        } else if (elapsed == 385) {
            String sName = spouseName(spouse);
            watcher.setData(WitchModAttachments.CUTAWAY_LOOK, -1);
            camShot(a, couple, 5.0, 2.4, 0, 1.0);
            if (spouse != null) {
                double x = spouse.getX();
                double y = spouse.getY() + 0.3;
                double z = spouse.getZ();
                spouse.discard();
                a.marriageSpouseId = -1;
                level.explode(null, x, y, z, (float) (double) Config.CUTAWAY_MARRIAGE_EXPLODE_POWER.get(),
                        net.minecraft.world.level.Level.ExplosionInteraction.MOB);
            }
            marriageSay(level, watcher, victim, "§c" + sName + " exploded for some reason");
            guestsReact(level, a, true, SoundEvents.VILLAGER_NO, 0.7F);
        } else if (elapsed > 385 && elapsed % 3 == 0) {
            camShot(a, couple, 5.0, 2.4, (elapsed - 385) * 0.5, 0.07);
        }
    }

    /** path 3: "what". the ceremony line is just "what" and the spouse gets flung or becomes a strider */
    private static void tickMarriageWhat(ServerLevel level, ServerPlayer watcher, LivingEntity victim, @Nullable LivingEntity spouse, Vec3 couple, ActiveGag a, long elapsed) {
        if (elapsed == 300) {
            camShot(a, couple, 3.0, 1.7, 6, 1.0);
            stopWedding(level, victim);
            marriageSay(level, watcher, victim, "§7[Officiant] what");
            level.playSound(null, victim.blockPosition(), SoundEvents.VILLAGER_AMBIENT, SoundSource.HOSTILE, 1.0F, 1.0F);
        } else if (elapsed == 355) {
            if (spouse != null && level.getEntity(a.marriageSpouseId) instanceof Mob sm) {
                if (level.random.nextBoolean()) {
                    marriageSay(level, watcher, victim, "§7what");
                    sm.setNoAi(false);
                    sm.setDeltaMovement((level.random.nextDouble() - 0.5) * 2.4, 1.1, (level.random.nextDouble() - 0.5) * 2.4);
                    sm.hurtMarked = true;
                    level.playSound(null, sm.blockPosition(), SoundEvents.SHULKER_TELEPORT, SoundSource.HOSTILE, 1.0F, 1.2F);
                } else {
                    marriageSay(level, watcher, victim, "§7...what");
                    Vec3 at = sm.position();
                    String nm = sm.getName().getString();
                    sm.discard();
                    a.marriageSpouseId = -1;
                    var strider = EntityType.STRIDER.spawn(level, BlockPos.containing(at), MobSpawnType.EVENT);
                    if (strider != null) {
                        strider.setCustomName(Component.literal(nm));
                        strider.setInvulnerable(true);
                        strider.setNoAi(true);
                        strider.setPos(at.x, at.y, at.z);
                        a.temps.add(strider.getId());
                        a.marriageSpouseId = strider.getId();
                    }
                    level.playSound(null, at.x, at.y, at.z, SoundEvents.STRIDER_HAPPY, SoundSource.HOSTILE, 1.0F, 1.0F);
                    level.sendParticles(ParticleTypes.POOF, at.x, at.y + 0.6, at.z, 20, 0.4, 0.4, 0.4, 0.02);
                }
            }
        } else if (elapsed == 405) {
            marriageSay(level, watcher, victim, "§7[Officiant] anyway");
        } else if (elapsed >= 420 && elapsed % 5 == 0) {
            camShot(a, couple, 3.4, 1.7, 6 + (elapsed - 420) * 0.4, 0.07);
        }
    }

    /** the dream entity, or a villager fallback */
    @Nullable
    private static LivingEntity spawnObjector(ServerLevel level, LivingEntity victim, ActiveGag a, RandomSource rng) {
        Vec3 at = victim.position().add(a.marriageAisle.scale(7.0));
        BlockPos pos = BlockPos.containing(at);
        String name = mimicName(level, victim, rng);
        LivingEntity objector = null;
        com.oliver.witchmod.entities.DreamEntity d = WitchModEntities.DREAM.get().spawn(level, pos, MobSpawnType.EVENT);
        if (d != null) {
            d.setNoAi(true);  // driven by hand, no chasing
            objector = d;
        } else {
            var v = EntityType.VILLAGER.spawn(level, pos, MobSpawnType.EVENT);
            if (v instanceof Mob m) {
                m.setNoAi(true);
                objector = m;
            }
        }
        if (objector != null) {
            objector.setCustomName(Component.literal(name));
            objector.setInvulnerable(true);
            objector.setPos(at.x, victim.getY(), at.z);
            if (objector instanceof Mob mob) {
                mob.setYRot((float) (Mth.atan2(a.marriageAisle.x, -a.marriageAisle.z) * (180.0 / Math.PI)));
                mob.yHeadRot = mob.getYRot();
                mob.yBodyRot = mob.getYRot();
            }
            a.marriageObjectorId = objector.getId();
            a.temps.add(objector.getId());
        }
        return objector;
    }

    /** frames the objector's face */
    private static void aimCameraAtObjector(ActiveGag a, LivingEntity objector, Vec3 couple) {
        Vec3 eye = objector.position().add(0, objector.getBbHeight() * 0.85, 0);
        Vec3 toCouple = couple.subtract(objector.position());
        toCouple = new Vec3(toCouple.x, 0, toCouple.z);
        toCouple = toCouple.lengthSqr() < 1.0e-6 ? a.marriageAisle : toCouple.normalize();
        a.camTarget = eye.add(toCouple.scale(1.8)).add(0, 0.15, 0);
    }

    private static String mimicName(ServerLevel level, LivingEntity victim, RandomSource rng) {
        List<ServerPlayer> others = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (p != victim && !p.isSpectator() && p.getData(WitchModAttachments.CUTAWAY_TARGET) < 0) {
                others.add(p);
            }
        }
        if (!others.isEmpty()) {
            return others.get(rng.nextInt(others.size())).getGameProfile().getName();
        }
        return com.oliver.witchmod.data.SolicitorLines.randomName(rng);
    }

    private static String spouseName(@Nullable LivingEntity spouse) {
        return spouse != null ? spouse.getName().getString() : "them";
    }

    /** overhead with line of sight, falls back to straight above */
    private static Vec3 computeVantage(ServerLevel level, LivingEntity victim, RandomSource rng) {
        double dist = Config.CUTAWAY_SPECTATE_DISTANCE.get();
        double height = Config.CUTAWAY_CAMERA_HEIGHT.get();
        Vec3 centre = victim.position().add(0.0, victim.getBbHeight() * 0.5, 0.0);
        double baseAngle = rng.nextDouble() * Math.PI * 2.0;
        for (int i = 0; i < 6; i++) {
            double a = baseAngle + i * (Math.PI / 3.0);
            Vec3 cand = new Vec3(victim.getX() + Math.cos(a) * dist, victim.getY() + height, victim.getZ() + Math.sin(a) * dist);
            if (isClear(level, cand) && hasLineOfSight(level, cand, centre, victim)) {
                return cand;
            }
        }
        return new Vec3(victim.getX(), victim.getY() + height + dist * 0.5, victim.getZ());
    }

    private static boolean isClear(ServerLevel level, Vec3 pos) {
        BlockPos bp = BlockPos.containing(pos);
        return level.getBlockState(bp).getCollisionShape(level, bp).isEmpty();
    }

    private static boolean hasLineOfSight(ServerLevel level, Vec3 from, Vec3 to, LivingEntity victim) {
        var hit = level.clip(new net.minecraft.world.level.ClipContext(from, to,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, victim));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    private static float[] lookAngles(Vec3 from, Vec3 to) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        float pitch = (float) (-(Mth.atan2(dy, horiz) * (180.0 / Math.PI)));
        return new float[] {yaw, pitch};
    }

    // the gags

    private static void startGag(ServerLevel level, ServerPlayer watcher, LivingEntity victim, ActiveGag active) {
        RandomSource rng = level.random;
        switch (active.gag) {
            case CREEPER -> {
                Vec3 behind = victim.position().subtract(victim.getLookAngle().normalize().scale(3.0));
                Creeper c = EntityType.CREEPER.spawn(level, BlockPos.containing(behind), MobSpawnType.EVENT);
                if (c != null) {
                    c.moveTo(behind.x, victim.getY(), behind.z, victim.getYRot() + 180.0F, 0.0F);
                    c.setTarget(victim);
                    c.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 600, 1));
                }
            }
            case ANVIL -> {
                FallingBlockEntity anvil = FallingBlockEntity.fall(level, victim.blockPosition().above(8), Blocks.ANVIL.defaultBlockState());
                anvil.setHurtsEntities(2.0F, 40);  // vanilla anvil values, fallingblockentity.fall doesnt set them
            }
            case GOLEM -> {
                IronGolem g = EntityType.IRON_GOLEM.spawn(level, ringPos(victim, 4.0, rng), MobSpawnType.EVENT);
                if (g != null) {
                    g.setPlayerCreated(false);
                    g.setTarget(victim);
                    g.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 2400, 1));
                    g.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 2400, 0));
                    active.flock.add(g.getId());  // tracked so its buffs get stripped at the end
                    // iron golems cant break blocks in vanilla, "burst through walls" is a stand-in
                }
            }
            case WOOLIAM -> active.flock.add(spawnWoolliam(level, victim.position(), victim).getId());
            case DRIVEBY -> {
                Vec3 side = sideOffset(victim, 6.0, rng);
                for (int i = 0; i < Config.CUTAWAY_DRIVEBY_COUNT.get(); i++) {
                    Skeleton s = EntityType.SKELETON.spawn(level, BlockPos.containing(side.add(i * 0.8, 0, 0)), MobSpawnType.EVENT);
                    if (s != null) {
                        s.moveTo(side.x + i * 0.8, victim.getY(), side.z, victim.getYRot(), 0.0F);
                        s.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 600, 3));
                        s.setTarget(victim);
                        active.temps.add(s.getId());
                        active.flock.add(s.getId());
                    }
                }
            }
            case DREAM -> {
                com.oliver.witchmod.entities.DreamEntity d =
                        WitchModEntities.DREAM.get().spawn(level, ringPos(victim, 8.0, rng), MobSpawnType.EVENT);
                if (d != null) {
                    d.setVictim(victim);
                    active.temps.add(d.getId());
                }
            }
            case JUMPED -> {
                for (int i = 0; i < Config.CUTAWAY_JUMPED_COUNT.get(); i++) {
                    Zombie z = EntityType.ZOMBIE.spawn(level, ringPos(victim, 3.0, rng), MobSpawnType.EVENT);
                    if (z != null) {
                        z.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 2400, 1));
                        z.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 2400, 1));
                        z.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 2400, 1));
                        z.setTarget(victim);
                    }
                }
            }
            case SNAIL -> {
                // the snail has no gravity, so it has to be put on real ground
                SnailEntity snail = WitchModEntities.SNAIL.get().spawn(level, groundSpotNear(level, victim, 6.0, rng), MobSpawnType.EVENT);
                if (snail != null) {
                    active.temps.add(snail.getId());
                }
            }
            case HOLE -> level.playSound(null, victim.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.6F, 0.6F);
            case ABDUCTION -> {
                int lift = Config.CUTAWAY_ABDUCTION_LIFT_TICKS.get();
                active.anchorY = victim.getY();  // the ufo towers over the ground, not the rising victim
                victim.addEffect(new MobEffectInstance(MobEffects.LEVITATION, lift, Config.CUTAWAY_ABDUCTION_LEVITATION.get()));
                victim.addEffect(new MobEffectInstance(MobEffects.GLOWING, lift + 40, 0));
                level.playSound(null, victim.blockPosition(), com.oliver.witchmod.data.WitchModSounds.CUTAWAY_UFO_ENTER.get(), SoundSource.HOSTILE, 1.0F, 1.0F);
                watcher.setData(WitchModAttachments.CUTAWAY_LOOP, 1);
            }
            case LAUNCH -> {
                BlockPos below = victim.blockPosition().below();
                level.destroyBlock(below, true);
                level.setBlockAndUpdate(below, Blocks.SLIME_BLOCK.defaultBlockState());
                level.setBlockAndUpdate(below.below(), Blocks.PISTON.defaultBlockState());
                active.placed.add(below);
                active.placed.add(below.below());
                double power = Config.CUTAWAY_LAUNCH_POWER.get();
                victim.setDeltaMovement(victim.getDeltaMovement().x, power, victim.getDeltaMovement().z);
                victim.hurtMarked = true;
                victim.fallDistance = 0;
                level.playSound(null, below, SoundEvents.PISTON_EXTEND, SoundSource.HOSTILE, 1.0F, 0.7F);
                // the full piston contraption is simplified to a slime block and a real launch
            }
            case TOKYO_DRIFTING -> {
                net.minecraft.world.entity.vehicle.Boat boat =
                        new net.minecraft.world.entity.vehicle.Boat(level, victim.getX(), victim.getY(), victim.getZ());
                boat.setVariant(net.minecraft.world.entity.vehicle.Boat.Type.CHERRY);
                boat.setYRot(victim.getYRot());
                level.addFreshEntity(boat);
                victim.startRiding(boat, true);
                active.temps.add(boat.getId());
                if (rng.nextInt(100) < 25) {
                    active.speedMult = 2.5;  // 25% chance the whole drift is 2.5x faster
                }
            }
            case PIED_PIPER -> {
                for (net.minecraft.world.entity.animal.Animal a : level.getEntitiesOfClass(
                        net.minecraft.world.entity.animal.Animal.class, victim.getBoundingBox().inflate(24.0), net.minecraft.world.entity.animal.Animal::isAlive)) {
                    active.flock.add(a.getId());
                }
                EntityType<?>[] pool = {EntityType.PIG, EntityType.COW, EntityType.SHEEP, EntityType.CHICKEN};
                while (active.flock.size() < Config.CUTAWAY_PIED_PIPER_MIN.get()) {
                    var e = pool[rng.nextInt(pool.length)].spawn(level, groundSpotNear(level, victim, 8.0, rng), MobSpawnType.EVENT);
                    if (e == null) {
                        break;
                    }
                    active.flock.add(e.getId());
                }
            }
            case FAKE_TNT -> {
                for (int i = 0; i < Config.CUTAWAY_FAKE_TNT_COUNT.get(); i++) {
                    boolean real = rng.nextInt(100) < Config.CUTAWAY_FAKE_TNT_REAL_CHANCE.get();
                    net.minecraft.world.entity.item.PrimedTnt tnt = new net.minecraft.world.entity.item.PrimedTnt(level,
                            victim.getX() + (rng.nextDouble() - 0.5) * 3.0, victim.getY() + 8 + rng.nextInt(4),
                            victim.getZ() + (rng.nextDouble() - 0.5) * 3.0, null);
                    tnt.setFuse(real ? 60 + rng.nextInt(30) : 1000);  // fakes never reach 0, they fizzle
                    level.addFreshEntity(tnt);
                    if (!real) {
                        active.flock.add(tnt.getId());
                        active.temps.add(tnt.getId());  // guaranteed cleanup on any end so an early exit cant leave a live fuse
                    }
                }
            }
            case AQUARIUM -> {
                EntityType<?>[] pool = {EntityType.SQUID, EntityType.COD, EntityType.SALMON, EntityType.PUFFERFISH, EntityType.TROPICAL_FISH};
                for (int i = 0; i < Config.CUTAWAY_AQUARIUM_COUNT.get(); i++) {
                    Vec3 p = victim.position().add((rng.nextDouble() - 0.5) * 6.0, 1.0 + rng.nextDouble() * 3.0, (rng.nextDouble() - 0.5) * 6.0);
                    var e = pool[rng.nextInt(pool.length)].spawn(level, BlockPos.containing(p), MobSpawnType.EVENT);
                    if (e != null) {
                        e.moveTo(p.x, p.y, p.z, rng.nextFloat() * 360.0F, 0.0F);
                        e.setNoGravity(true);  // air is water now, till the gag ends
                        active.flock.add(e.getId());
                    }
                }
            }
            case I_LIKE_TRAINS -> {
                // cosmetic rails, then "i like trains" plays in full before the train
                boolean alongX = rng.nextBoolean();
                BlockPos foot = victim.blockPosition().below();
                for (int d = -14; d <= 14; d++) {
                    BlockPos p = alongX ? foot.offset(d, 0, 0) : foot.offset(0, 0, d);
                    if (level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) {
                        level.setBlockAndUpdate(p.above(), Blocks.RAIL.defaultBlockState());
                        active.placed.add(p.above());
                    }
                }
                Vec3 dir = alongX ? new Vec3(1, 0, 0) : new Vec3(0, 0, 1);
                if (rng.nextBoolean()) {
                    dir = dir.reverse();
                }
                active.heliDir = dir;
                level.playSound(null, victim.blockPosition(), com.oliver.witchmod.data.WitchModSounds.CUTAWAY_TRAIN_WARNING.get(), SoundSource.HOSTILE, 1.0F, 1.0F);
            }
            case BOWLING -> throwBowlingBall(level, victim, active);
            case HELICOPTER -> {
                net.minecraft.world.entity.vehicle.Boat boat =
                        new net.minecraft.world.entity.vehicle.Boat(level, victim.getX(), victim.getY(), victim.getZ());
                boat.setVariant(net.minecraft.world.entity.vehicle.Boat.Type.SPRUCE);
                level.addFreshEntity(boat);
                victim.startRiding(boat, true);
                active.flock.add(boat.getId());  // in flock not temps so the boat's kept after
                watcher.setData(WitchModAttachments.CUTAWAY_LOOP, 0);
            }
            case THE_BOUNCER -> {
                var bouncer = WitchModEntities.BODYGUARD.get().spawn(level, groundSpotNear(level, victim, 3.0, rng), MobSpawnType.EVENT);
                if (bouncer != null) {
                    active.temps.add(bouncer.getId());
                    bouncerLine(level, victim, rng);
                }
            }
            case ANNOYING_MUSIC -> {
                watcher.setData(WitchModAttachments.CUTAWAY_LOOP, 2);
            }
            case BOUNCY -> {
                if (victim instanceof ServerPlayer p) {
                    active.priorBouncy = p.getData(WitchModAttachments.BOUNCY_ACTIVE);
                    p.setData(WitchModAttachments.BOUNCY_ACTIVE, 1);  // borrow bouncy's client bounce
                }
            }
            case SPEED -> {
                int ticks = (int) Math.max(1, (END_TICK.getOrDefault(watcher.getUUID(), level.getGameTime()) - level.getGameTime()));
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ticks, 49));  // amp 49 = speed 50
                level.playSound(null, victim.blockPosition(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 1.0F, 1.5F);
            }
            case MARRIAGE -> startMarriage(level, watcher, victim, active, rng);
            case PARADE -> startParade(level, watcher, victim, active, rng);
        }
    }

    /** parade: a big column marches across the victim */
    private static void startParade(ServerLevel level, ServerPlayer watcher, LivingEntity victim, ActiveGag active, RandomSource rng) {
        // framed to the spectator camera, not the victim's facing
        Vec3 camToVictim = victim.position().subtract(watcher.position());
        Vec3 forward = new Vec3(camToVictim.x, 0, camToVictim.z);
        if (forward.lengthSqr() < 1.0e-4) {
            Vec3 look = victim.getLookAngle();
            forward = new Vec3(look.x, 0, look.z);
            if (forward.lengthSqr() < 1.0e-4) {
                forward = new Vec3(0, 0, 1);
            }
        }
        forward = forward.normalize();
        Vec3 marchDir = new Vec3(-forward.z, 0, forward.x);  // 90 degrees to the camera line so they sweep across frame
        active.paradeDir = marchDir;

        // between the camera and the victim so it fills the shot
        Vec3 crossCentre = victim.position().subtract(forward.scale(2.5));
        int count = Config.CUTAWAY_PARADE_COUNT.get();
        int perRow = 2;
        double along = 1.7;
        double across = 1.3;
        int rows = (count + perRow - 1) / perRow;
        double startBack = rows * along;

        for (int i = 0; i < count; i++) {
            int row = i / perRow;
            int col = i % perRow;
            net.minecraft.world.entity.EntityType<?> type = PARADE_TYPES[rng.nextInt(PARADE_TYPES.length)];
            if (!(type.create(level) instanceof Mob m)) {
                continue;
            }
            Vec3 spot = crossCentre
.add(marchDir.scale(-startBack + row * along))
.add(forward.scale((col - (perRow - 1) / 2.0) * across));
            // at the victim's height, the heightmap put them on the surface when the victim was underground
            m.moveTo(spot.x, victim.getY(), spot.z, marchYaw(marchDir), 0F);
            m.setNoAi(true);
            m.setYBodyRot(marchYaw(marchDir));
            m.setYHeadRot(marchYaw(marchDir));
            if (m instanceof net.minecraft.world.entity.PathfinderMob) {
                m.setPersistenceRequired();
            }
            level.addFreshEntity(m);
            active.temps.add(m.getId());
            active.flock.add(m.getId());
        }
        // both tracks together at 55%
        float vol = 0.55F;
        level.playSound(null, crossCentre.x, crossCentre.y, crossCentre.z,
                com.oliver.witchmod.data.WitchModSounds.CUTAWAY_PARADE_DRUM.get(), SoundSource.RECORDS, vol, 1.0F);
        level.playSound(null, crossCentre.x, crossCentre.y, crossCentre.z,
                com.oliver.witchmod.data.WitchModSounds.CUTAWAY_PARADE_MARCH.get(), SoundSource.RECORDS, vol, 1.0F);
    }

    private static float marchYaw(Vec3 dir) {
        return (float) (net.minecraft.util.Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
    }

    private static void tickGag(ServerLevel level, ServerPlayer watcher, ActiveGag active, long now) {
        LivingEntity victim = level.getEntity(active.victim) instanceof LivingEntity le ? le : null;
        long elapsed = now - active.gagStart;
        switch (active.gag) {
            case WOOLIAM -> {
                if (victim != null && elapsed % 15 == 0) {
                    for (int n = 0; n < 2 && active.flock.size() < Config.CUTAWAY_WOOLIAM_CAP.get(); n++) {
                        Vec3 near = victim.position().add((level.random.nextDouble() - 0.5) * 3.0, 0, (level.random.nextDouble() - 0.5) * 3.0);
                        active.flock.add(spawnWoolliam(level, near, victim).getId());
                    }
                }
            }
            case HOLE -> {
                if (victim != null && !active.digDone) {
                    if (active.holeWarnTicks < 0) {
                        active.holeWarnTicks = 30 + level.random.nextInt(11);
                    }
                    if (elapsed < active.holeWarnTicks && elapsed % 6 == 0) {
                        level.playSound(null, victim.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.6F, 0.5F);
                        level.sendParticles(ParticleTypes.SMOKE, victim.getX(), victim.getY(), victim.getZ(), 8, 0.4, 0.05, 0.4, 0.02);
                    } else if (elapsed >= active.holeWarnTicks) {
                        digHole(level, victim.blockPosition());
                        active.digDone = true;
                    }
                }
            }
            case ABDUCTION -> {
                // only while the beam's yanking them up
                if (victim != null && elapsed < Config.CUTAWAY_ABDUCTION_LIFT_TICKS.get()) {
                    double cx = victim.getX();
                    double cz = victim.getZ();
                    double discY = active.anchorY + Config.CUTAWAY_ABDUCTION_HEIGHT.get();
                    int pts = 40;
                    double spin = elapsed * 0.6;
                    for (int i = 0; i < pts; i++) {
                        double a = spin + i * (Math.PI * 2.0 / pts);
                        level.sendParticles(ParticleTypes.END_ROD, cx + Math.cos(a) * 3.0, discY, cz + Math.sin(a) * 3.0, 1, 0.0, 0.0, 0.0, 0.0);
                    }
                    level.sendParticles(ParticleTypes.GLOW, cx, discY + 0.8, cz, 6, 1.0, 0.4, 1.0, 0.0);
                    level.sendParticles(ParticleTypes.END_ROD, cx, discY + 1.4, cz, 3, 0.3, 0.2, 0.3, 0.0);
                    for (double y = victim.getY() + 0.2; y < discY; y += 0.6) {
                        double frac = (y - active.anchorY) / (discY - active.anchorY);
                        double r = 0.3 + (1.0 - frac) * 1.6;
                        level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                                cx + (level.random.nextDouble() - 0.5) * r * 2.0, y,
                                cz + (level.random.nextDouble() - 0.5) * r * 2.0, 1, 0.0, 0.08, 0.0, 0.0);
                    }
                } else if (watcher.getData(WitchModAttachments.CUTAWAY_LOOP) == 1) {
                    watcher.setData(WitchModAttachments.CUTAWAY_LOOP, -1);
                }
            }
            case SNAIL -> {
                // the snail's ai-less, slid by hand each tick
                if (victim != null && !active.temps.isEmpty()
                        && level.getEntity(active.temps.get(0)) instanceof SnailEntity snail) {
                    moveSnailToward(level, snail, victim, Config.CUTAWAY_SNAIL_SPEED.get());
                    if (snail.distanceToSqr(victim) < 1.3 * 1.3) {
                        // looks real, only hits the victim, no terrain damage
                        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, victim.getX(), victim.getY() + 0.4, victim.getZ(), 1, 0, 0, 0, 0);
                        level.sendParticles(ParticleTypes.EXPLOSION, victim.getX(), victim.getY() + 0.5, victim.getZ(), 6, 0.4, 0.4, 0.4, 0.0);
                        level.playSound(null, victim.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 3.0F, 1.0F);
                        victim.hurt(level.damageSources().explosion(null, null), (float) (double) Config.CUTAWAY_SNAIL_DAMAGE.get());
                        active.endNow = true;
                    }
                }
            }
            case TOKYO_DRIFTING -> {
                if (victim != null && !active.temps.isEmpty()
                        && level.getEntity(active.temps.get(0)) instanceof net.minecraft.world.entity.vehicle.Boat boat) {
                    if (victim.getVehicle() != boat) {
                        victim.startRiding(boat, true);  // no escape
                    }
                    double speed = Config.CUTAWAY_TOKYO_SPEED.get() * active.speedMult;
                    double heading = elapsed * 0.16;  // slowly curving heading = the drift
                    Vec3 v = new Vec3(Math.cos(heading) * speed, boat.getDeltaMovement().y, Math.sin(heading) * speed);
                    boat.setDeltaMovement(v);
                    boat.setYRot((float) (Mth.atan2(-v.x, v.z) * (180.0 / Math.PI)));
                    boat.hurtMarked = true;
                    if (elapsed % 22 == 0) {
                        level.playSound(null, boat.blockPosition(), com.oliver.witchmod.data.WitchModSounds.CUTAWAY_DRIFTING.get(),
                                SoundSource.HOSTILE, 0.75F, 0.6F + level.random.nextFloat() * 0.9F);
                    }
                }
            }
            case LAUNCH -> {
                if (!active.secondaryDone && elapsed >= 12) {
                    active.secondaryDone = true;
                    for (BlockPos p : active.placed) {
                        if (!level.getBlockState(p).isAir()) {
                            level.destroyBlock(p, true);
                        }
                    }
                    active.placed.clear();
                }
            }
            case PIED_PIPER -> {
                if (victim != null && elapsed % 10 == 0) {
                    for (int id : active.flock) {
                        if (level.getEntity(id) instanceof Mob m) {
                            m.getNavigation().moveTo(victim.getX(), victim.getY(), victim.getZ(), 1.3);
                        }
                    }
                }
            }
            case FAKE_TNT -> {
                if (!active.secondaryDone && elapsed >= 70) {
                    active.secondaryDone = true;
                    for (int id : active.flock) {
                        if (level.getEntity(id) instanceof net.minecraft.world.entity.item.PrimedTnt tnt) {
                            level.sendParticles(ParticleTypes.LARGE_SMOKE, tnt.getX(), tnt.getY() + 0.5, tnt.getZ(), 18, 0.3, 0.3, 0.3, 0.01);
                            level.playSound(null, tnt.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.9F, 1.0F);
                            tnt.discard();
                        }
                    }
                }
            }
            case AQUARIUM -> {
                if (elapsed % 5 == 0) {
                    for (int id : active.flock) {
                        if (level.getEntity(id) instanceof Mob fish && fish.isNoGravity()) {
                            fish.setDeltaMovement((level.random.nextDouble() - 0.5) * 0.14,
                                    (level.random.nextDouble() - 0.5) * 0.1, (level.random.nextDouble() - 0.5) * 0.14);
                            fish.hurtMarked = true;
                        }
                    }
                }
            }
            case I_LIKE_TRAINS -> {
                if (victim != null) {
                    // wait for "i like trains" to finish, then the train
                    if (!active.secondaryDone && elapsed >= Config.CUTAWAY_TRAIN_WARNING_TICKS.get()) {
                        active.secondaryDone = true;
                        spawnTrainCarts(level, victim, active);
                    }
                    double trainSpeed = Config.CUTAWAY_TRAIN_SPEED.get();
                    for (int id : new ArrayList<>(active.flock)) {
                        if (level.getEntity(id) instanceof net.minecraft.world.entity.vehicle.Minecart cart) {
                            // driven by hand and pinned to the rail line so nothing can stop it
                            cart.noPhysics = true;
                            double along = (active.trainAlongX ? cart.getX() : cart.getZ())
                                    + (active.trainAlongX ? active.heliDir.x : active.heliDir.z) * trainSpeed;
                            double nx = active.trainAlongX ? along : active.trainPerp;
                            double nz = active.trainAlongX ? active.trainPerp : along;
                            cart.setPos(nx, active.trainY, nz);
                            cart.setDeltaMovement(active.heliDir.scale(trainSpeed));
                            cart.hurtMarked = true;
                            if (cart.distanceToSqr(victim) < 2.5 * 2.5) {
                                trainHit(level, victim, cart);
                                active.flock.remove((Integer) id);
                            }
                        }
                    }
                }
            }
            case BOWLING -> {
                if (active.nextBowlTick >= 0 && elapsed >= active.nextBowlTick && victim != null) {
                    active.nextBowlTick = -1;
                    throwBowlingBall(level, victim, active);
                }
                if (victim != null && !active.flock.isEmpty()
                        && level.getEntity(active.flock.get(0)) instanceof FallingBlockEntity ball) {
                    // straight, no homing, so it's dodgeable
                    Vec3 v = ball.getDeltaMovement();
                    if (v.lengthSqr() > 1.0e-4) {
                        ball.setDeltaMovement(v.normalize().scale(1.4));
                    }
                    ball.setNoGravity(true);
                    ball.noPhysics = true;
                    ball.time = 1;
                    ball.hurtMarked = true;
                    // pierces, bowls over everything in its path
                    Vec3 dir = ball.getDeltaMovement().lengthSqr() > 1.0e-4 ? ball.getDeltaMovement().normalize() : new Vec3(0, 0, 1);
                    for (LivingEntity pin : level.getEntitiesOfClass(LivingEntity.class, ball.getBoundingBox().inflate(1.4),
                            le -> le.isAlive() && !active.bowledIds.contains(le.getId()))) {
                        bowlPin(level, ball, pin, dir);
                        active.bowledIds.add(pin.getId());
                    }
                    double d2 = ball.distanceToSqr(victim.position().add(0, 0.5, 0));
                    if (d2 > 26.0 * 26.0) {
                        ball.discard();
                        active.flock.clear();
                        active.bowledIds.clear();
                        rollNextBowl(active, elapsed, level.random);
                    }
                }
            }
            case PARADE -> {
                // ai off, moved by hand each tick
                double speed = Config.CUTAWAY_PARADE_SPEED.get();
                float yaw = marchYaw(active.paradeDir);
                for (int id : active.flock) {
                    if (level.getEntity(id) instanceof Mob m && m.isAlive()) {
                        m.setNoAi(true);
                        double dy = m.onGround() ? Math.max(0.0, m.getDeltaMovement().y) : m.getDeltaMovement().y - 0.08;
                        m.move(net.minecraft.world.entity.MoverType.SELF,
                                new Vec3(active.paradeDir.x * speed, dy, active.paradeDir.z * speed));
                        double storeY = m.onGround() ? 0.0 : dy;
                        if (m.horizontalCollision && m.onGround()) {
                            storeY = 0.5;  // hop the step so they keep marching
                        }
                        m.setDeltaMovement(0.0, storeY, 0.0);
                        m.setYRot(yaw);
                        m.setYBodyRot(yaw);
                        m.setYHeadRot(yaw);
                        m.hurtMarked = true;
                        // trample: anything in the way gets knocked and hurt, vanilla iframes stop spam
                        for (LivingEntity hit : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(0.5),
                                le -> le.isAlive() && le != m && le != watcher && !active.flock.contains(le.getId()))) {
                            hit.hurt(com.oliver.witchmod.data.WitchModDamageTypes.parade(level),
                                    (float) (double) Config.CUTAWAY_PARADE_DAMAGE.get());
                            Vec3 kb = active.paradeDir.scale(0.8).add(0.0, 0.42, 0.0);
                            hit.setDeltaMovement(hit.getDeltaMovement().add(kb));
                            hit.hurtMarked = true;
                        }
                        if (level.random.nextInt(2) == 0) {
                            var confetti = new net.minecraft.core.particles.DustParticleOptions(
                                    new org.joml.Vector3f(level.random.nextFloat(), level.random.nextFloat(), level.random.nextFloat()), 1.2F);
                            level.sendParticles(confetti, m.getX(), m.getY() + m.getBbHeight() + 1.2, m.getZ(),
                                    2, 0.4, 0.3, 0.4, 0.0);
                        }
                    }
                }
            }
            case THE_BOUNCER -> {
                if (victim != null && !active.temps.isEmpty() && level.getEntity(active.temps.get(0)) instanceof Mob bouncer) {
                    bouncer.getNavigation().moveTo(victim.getX(), victim.getY(), victim.getZ(), 1.1);
                    if (bouncer.distanceToSqr(victim) < 2.5 * 2.5 && elapsed % 12 == 0) {
                        Vec3 shove = victim.position().subtract(bouncer.position()).normalize().scale(0.6).add(0, 0.25, 0);
                        victim.setDeltaMovement(victim.getDeltaMovement().add(shove));
                        victim.hurtMarked = true;
                    }
                    if (elapsed % 45 == 0) {
                        bouncerLine(level, victim, level.random);
                    }
                }
            }
            case MARRIAGE -> {
                if (victim != null) {
                    tickMarriage(level, watcher, victim, active, elapsed);
                }
            }
            case DRIVEBY -> {
                // skeletons fire ~3x as fast, shot by hand
                if (victim != null && elapsed % 7 == 0) {
                    for (int id : active.flock) {
                        if (level.getEntity(id) instanceof net.minecraft.world.entity.monster.AbstractSkeleton s && s.isAlive()) {
                            s.performRangedAttack(victim, 1.0F);
                        }
                    }
                }
            }
            case BOUNCY -> {
                if (victim != null && elapsed % 8 == 0) {
                    double a = level.random.nextDouble() * Math.PI * 2.0;
                    // heavy horizontal launch, a little height. pinball, not a catapult
                    double h = 1.4 + level.random.nextDouble() * 0.6;
                    victim.setDeltaMovement(Math.cos(a) * h, 0.2 + level.random.nextDouble() * 0.15, Math.sin(a) * h);
                    victim.hurtMarked = true;
                    victim.fallDistance = 0;
                    level.playSound(null, victim.blockPosition(), com.oliver.witchmod.data.WitchModSounds.BOUNCY_BOING.get(),
                            SoundSource.HOSTILE, 0.8F, 1.0F + (level.random.nextFloat() - 0.5F) * 0.3F);
                }
            }
            case HELICOPTER -> {
                if (victim != null && !active.flock.isEmpty()
                        && level.getEntity(active.flock.get(0)) instanceof net.minecraft.world.entity.vehicle.Boat boat) {
                    if (victim.getVehicle() != boat) {
                        victim.startRiding(boat, true);  // no escape
                    }
                    // the spin ramps up with the ascent
                    float spinRate = (float) Math.min(Config.CUTAWAY_HELICOPTER_SPIN.get(), 12.0 + elapsed * 3.0);
                    float prev = boat.getYRot();
                    boat.yRotO = prev;
                    boat.setYRot(prev + spinRate);
                    double rise = Math.min(Config.CUTAWAY_HELICOPTER_RISE_MAX.get(), 0.08 + elapsed * 0.035);
                    boat.setDeltaMovement(0, rise, 0);
                    boat.hurtMarked = true;
                }
            }
            default -> { }
        }
    }

    private static Sheep spawnWoolliam(ServerLevel level, Vec3 pos, LivingEntity victim) {
        Sheep sheep = EntityType.SHEEP.spawn(level, BlockPos.containing(pos), MobSpawnType.EVENT);
        if (sheep != null) {
            sheep.moveTo(pos.x, pos.y, pos.z, victim.getYRot(), 0.0F);
            // just the name, setcustomnamevisible forces the always-on tag
            sheep.setCustomName(Component.literal("Woolliam"));
            sheep.addTag("witchmod_character");  // he's a character, the puppeteer leaves him alone
        }
        return sheep != null ? sheep : new Sheep(EntityType.SHEEP, level);
    }

    private static void digHole(ServerLevel level, BlockPos centre) {
        int depth = Config.CUTAWAY_HOLE_DEPTH.get();
        for (int dy = 1; dy <= depth; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = centre.offset(dx, -dy, dz);
                    BlockState state = level.getBlockState(p);
                    if (state.getDestroySpeed(level, p) >= 0.0F && !state.isAir()) {
                        level.destroyBlock(p, true);
                    }
                }
            }
        }
    }

    private static boolean naturalBelow(ServerLevel level, LivingEntity victim) {
        int natural = 0;
        int solid = 0;
        BlockPos base = victim.blockPosition();
        for (int dy = 1; dy <= 5; dy++) {
            BlockState state = level.getBlockState(base.below(dy));
            if (state.isAir()) {
                continue;
            }
            solid++;
            if (state.is(BlockTags.MINEABLE_WITH_PICKAXE) || state.is(BlockTags.DIRT)
                    || state.is(BlockTags.SAND) || state.is(BlockTags.MINEABLE_WITH_SHOVEL)) {
                natural++;
            }
        }
        return solid >= 3 && natural >= solid - 1;
    }

    private static void moveSnailToward(ServerLevel level, SnailEntity snail, LivingEntity victim, double speed) {
        Vec3 from = snail.position();
        double dx = victim.getX() - from.x;
        double dz = victim.getZ() - from.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        if (horiz < 1.0e-3) {
            return;
        }
        double step = Math.min(speed, horiz);
        double nx = from.x + dx / horiz * step;
        double nz = from.z + dz / horiz * step;
        double surface = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(nx), Mth.floor(nz));
        double ny = Math.abs(surface - from.y) <= 4.0 ? surface : from.y;
        snail.setPos(nx, ny, nz);
        float yaw = (float) (Mth.atan2(-dx, dz) * (180.0 / Math.PI));  // the model's front is -z at yaw 0
        snail.setYRot(yaw);
        snail.setYBodyRot(yaw);
        snail.setYHeadRot(yaw);
        snail.setXRot(0.0F);
    }

    private static BlockPos groundSpotNear(ServerLevel level, LivingEntity victim, double radius, RandomSource rng) {
        double a = rng.nextDouble() * Math.PI * 2.0;
        int x = Mth.floor(victim.getX() + Math.cos(a) * radius);
        int z = Mth.floor(victim.getZ() + Math.sin(a) * radius);
        int startY = Mth.floor(victim.getY()) + 2;
        for (int y = startY; y > startY - 8; y--) {
            BlockPos p = new BlockPos(x, y, z);
            BlockPos below = p.below();
            if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()
                    && level.getBlockState(p).getCollisionShape(level, p).isEmpty()) {
                return p;
            }
        }
        return victim.blockPosition();
    }

    private static BlockPos ringPos(LivingEntity victim, double radius, RandomSource rng) {
        double a = rng.nextDouble() * Math.PI * 2.0;
        return BlockPos.containing(victim.getX() + Math.cos(a) * radius, victim.getY(), victim.getZ() + Math.sin(a) * radius);
    }

    private static Vec3 sideOffset(LivingEntity victim, double distance, RandomSource rng) {
        Vec3 look = victim.getLookAngle();
        Vec3 side = new Vec3(-look.z, 0, look.x).normalize().scale(distance * (rng.nextBoolean() ? 1 : -1));
        return victim.position().add(side);
    }

    private static final class SavedPos {
        final double x;
        final double y;
        final double z;
        final float yaw;
        final float pitch;
        final boolean invisible;
        final boolean noGravity;

        SavedPos(double x, double y, double z, float yaw, float pitch, boolean invisible, boolean noGravity) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.invisible = invisible;
            this.noGravity = noGravity;
        }

        net.minecraft.nbt.CompoundTag toTag(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim) {
            net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
            t.putString("dim", dim.location().toString());
            t.putDouble("x", x);
            t.putDouble("y", y);
            t.putDouble("z", z);
            t.putFloat("yaw", yaw);
            t.putFloat("pitch", pitch);
            t.putBoolean("invis", invisible);
            t.putBoolean("nograv", noGravity);
            return t;
        }

        static SavedPos fromTag(net.minecraft.nbt.CompoundTag t) {
            return new SavedPos(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"),
                    t.getFloat("yaw"), t.getFloat("pitch"), t.getBoolean("invis"), t.getBoolean("nograv"));
        }
    }

    private static void restoreTo(ServerPlayer watcher, ServerLevel level, SavedPos saved, @Nullable net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimKey) {
        ServerLevel dest = level;
        if (dimKey != null) {
            ServerLevel d = level.getServer().getLevel(dimKey);
            if (d != null) {
                dest = d;
            }
        }
        watcher.teleportTo(dest, saved.x, saved.y, saved.z, saved.yaw, saved.pitch);
        watcher.setInvisible(saved.invisible);
        watcher.setNoGravity(saved.noGravity);
        watcher.setDeltaMovement(Vec3.ZERO);
        watcher.hurtMarked = true;
        watcher.fallDistance = 0;
        watcher.onUpdateAbilities();
    }

    private static boolean restoreFromReturnTag(ServerPlayer watcher, ServerLevel level) {
        net.minecraft.nbt.CompoundTag ret = watcher.getData(WitchModAttachments.CUTAWAY_RETURN);
        if (ret == null || !ret.contains("x")) {
            return false;
        }
        net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimKey = null;
        if (ret.contains("dim")) {
            net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.tryParse(ret.getString("dim"));
            if (rl != null) {
                dimKey = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, rl);
            }
        }
        restoreTo(watcher, level, SavedPos.fromTag(ret), dimKey);
        return true;
    }

    /**
     * the anti-teleport guard. any player not in a cutaway but still holding a return spot gets sent home. called every
     * tick and on login, belt and braces
     */
    public static void recoverIfStranded(ServerPlayer watcher) {
        if (watcher.getData(WitchModAttachments.CUTAWAY_TARGET) >= 0) {
            return;  // a real cutaway, drive owns it
        }
        net.minecraft.nbt.CompoundTag ret = watcher.getData(WitchModAttachments.CUTAWAY_RETURN);
        if (ret == null || !ret.contains("x")) {
            return;
        }
        restoreFromReturnTag(watcher, watcher.serverLevel());
        clearSpectateState(watcher);
        setCooldown(watcher, watcher.level().getGameTime());
    }

    private static final class ActiveGag {
        final Gag gag;
        final UUID victim;
        final long gagStart;  // when the gag actually fires
        boolean started;
        final List<Integer> flock = new ArrayList<>();
        final List<Integer> temps = new ArrayList<>();
        final List<BlockPos> placed = new ArrayList<>();
        boolean digDone;
        boolean secondaryDone;     // one-shot mid-gag steps
        boolean endNow;
        int holeWarnTicks = -1;
        int priorBouncy = -2;      // -2 = untouched
        double speedMult = 1.0;
        Vec3 heliDir = Vec3.ZERO;
        boolean trainAlongX;
        double trainY;
        double trainPerp;
        // bowling: up to 4 bowls, each 50% to throw another
        int bowlCount;
        int nextBowlTick = -1;
        final java.util.Set<Integer> bowledIds = new java.util.HashSet<>();
        Vec3 paradeDir = Vec3.ZERO;
        final List<String> marriageScript = new ArrayList<>();
        int marriageOutcome;
        boolean marriageObjection;
        int marriagePath = -1;            // 0 normal, 1 objected, 2 explode, 3 what
        int marriageSpouseId = -1;
        int marriageObjectorId = -1;
        int marriageOfficiantId = -1;
        final List<Integer> marriageGuests = new ArrayList<>();
        Vec3 marriageAisle = Vec3.ZERO;
        Vec3 camTarget;
        double camLerp = 1.0;             // 1 = hard cut, < 1 = smooth push
        double anchorY;            // so the ufo doesnt rise with the victim

        ActiveGag(Gag gag, UUID victim, long gagStart) {
            this.gag = gag;
            this.victim = victim;
            this.gagStart = gagStart;
        }
    }

    // these key off the in-flight cutaway, not the curse, so a debug forced one still behaves

    @SubscribeEvent
    static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            onWatcherHit(player);
        }
    }

    /** low priority so a cheated death doesnt count */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            onWatcherDeath(player);
        }
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        long now = event.getServer().overworld().getGameTime();
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            if (player.getData(WitchModAttachments.CUTAWAY_TARGET) >= 0) {
                driveActiveCutaway(player, now);
            } else {
                // anti-teleport guard
                recoverIfStranded(player);
            }
        }
    }

    /** logged out mid-cutaway: put back home */
    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            recoverIfStranded(player);
        }
    }
}
