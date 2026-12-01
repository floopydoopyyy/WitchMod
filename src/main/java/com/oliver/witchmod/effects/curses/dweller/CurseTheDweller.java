package com.oliver.witchmod.effects.curses.dweller;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectManager;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.data.WitchModSounds;
import com.oliver.witchmod.effects.Curses;
import com.oliver.witchmod.entities.SpaghettiManEntity;
import com.oliver.witchmod.entities.WatcherEyesEntity;
import com.oliver.witchmod.entities.WitchModEntities;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import com.oliver.witchmod.data.EffectState;

/**
 * the dweller, a self contained mini horror game. the spaghetti man, a lanky thing only the victim can see or hear,
 * stalks them while a dread meter slowly climbs. it watches from far off, moves when you look away, meddles with doors
 * and lights, and at the top it hunts you. survive the hunt or get caught (which is the only thing that resets it).
 * this file is huge, i know
 */
public final class CurseTheDweller extends Effect {
    private static final Map<UUID, State> STATES = EffectState.session("the_dweller/states");

    // the encounter cycle, a scene with an arc not a drip of random scares: foreplay (quiet setup), lull, tell, stalk,
    // spike, release, and the chase at the top
    private enum Phase { FOREPLAY, LULL, TELL, STALK, RELEASE, CHASE }

    @FunctionalInterface
    interface DelayedAct {
        void run(ServerPlayer target, ServerLevel level);
    }

    static final class Pending {
        final DelayedAct act;
        int delay;
        Pending(DelayedAct act, int delay) {
            this.act = act;
            this.delay = delay;
        }
    }

    /** package visible so the event classes can read it */
    static final class State {
        double anger;                  // 0..max, drives how often and how bad
        long age;                      // ticks active, drives the inevitable floor
        Phase phase = Phase.LULL;
        @Nullable SpaghettiManEntity entity;
        int timer;
        int beatTotal;
        double heat;                   // 0..1 tension, drives the heartbeat (the one readable cue)
        boolean signGiven;
        int watched;
        int eventCd;
        int ambientCd;                 // legacy, still seeded, harmless
        int hallucCd;                  // debug only now
        int chaseTicks;
        int chaseMaxThisRun = 600;     // rolled 20-35s per hunt
        int chaseSafeTicks;
        int chaseCooldown;
        int chaseCount;                // each hunt gets faster and teleports more
        int chaseTeleportCd;
        int chaseStuck;                // failing to make progress, drives the teleport fallback
        double chaseLastDist;
        boolean discovered;
        final List<Pending> pending = new ArrayList<>();
        final List<Integer> eyesIds = new ArrayList<>();
        int eyesTimer;
        int eyesCd = 200;
        int heartbeatCd;
        // foreplay, stalk mode and sound bookkeeping
        int foreplayTimer;
        int sinceStalk;                // drives the boredom boost
        int tier0Ticks;
        int ambientEventCd = 200;
        int lungeTicks;                // >0 mid-lurch, suspends the watch vanish rules
        boolean sizeUp;                // a sizeup: in front, passive, lunges on approach or a held stare
        int watchTier;                 // 0 far, 1 medium, 2 close
        boolean windowWatch;           // peering through a window, any direct line of sight makes it vanish
        boolean hasBeenSeen;
        final java.util.List<Integer> watchIds = new java.util.ArrayList<>();
        int watchTimer;
        int moodCd = 200;
        int breathCd;
        int breathArm;
        double chaseStepDist;
        int chaseLungeTicks;
        int chaseLungeCd;
        Vec3 chaseLungeVel = Vec3.ZERO;
        int lastLaughBoundary = -1;
        boolean breathingOn;
        // possession: a passive mob it's puppeteering
        int possessedId = -1;
        int possessPhase;              // 0 twitching, 1 marching at you
        int possessTimer;
        int possessCd;
        // behind: the turn around glimpse
        float prevYaw = Float.NaN;
        int behindCd;
    }

    public CurseTheDweller() {
        super(EffectCategory.CURSE, EffectCostTier.MAJOR, 70, () -> Items.OAK_BOAT);
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        State state = new State();
        beginForeplay(target, state);        // open on the quiet foreplay
        state.ambientCd = ambientGap(target);
        state.hallucCd = hallucinationGap(target, 0);
        STATES.put(target.getUUID(), state);
        target.setData(WitchModAttachments.DWELLER_ACTIVE, 0);
        target.setData(WitchModAttachments.DWELLER_DREAD, 0.0F);
        target.setData(WitchModAttachments.DWELLER_ANGER, 0.0);  // fresh cast, no dread yet
        // visual hallucinations reuse delusions wholesale
        EffectManager.apply(target, Curses.DELUSIONS, durationTicks, null);
    }

    @Override
    public void onRemove(ServerPlayer target) {
        State state = STATES.remove(target.getUUID());
        if (state != null) {
            despawn(state);
            clearEyes(target, state);
            clearWatch(target, state);
        }
        freeStuckPossessed(target.serverLevel(), target.getBoundingBox().inflate(64.0));  // never leave a mob bricked
        target.setData(WitchModAttachments.DWELLER_ACTIVE, -1);
        target.setData(WitchModAttachments.DWELLER_DREAD, 0.0F);
        target.setData(WitchModAttachments.DWELLER_ANGER, -1.0);  // curse gone, next cast starts fresh
        target.setData(WitchModAttachments.DWELLER_MIMIC, 0L);
        target.setData(WitchModAttachments.DWELLER_BREATHING, 0);
    }

    /** debug: a number sets dread, otherwise a named sub-event */
    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> scryingDetail(ServerPlayer target) {
        int tier = target.getData(WitchModAttachments.DWELLER_ACTIVE);
        return java.util.Optional.of(net.minecraft.network.chat.Component.translatable(
                "witchmod.scry.dweller.tier" + Math.max(0, Math.min(3, tier))));
    }

    @Override
    public String debugForce(ServerPlayer target, @Nullable String arg) {
        State s = STATES.get(target.getUUID());
        if (s == null) {
            return "not active — apply witchmod:haunted first";
        }
        ServerLevel level = target.serverLevel();
        double max = Config.DWELLER_ANGER_MAX.get();
        if (arg == null) {
            enterStalk(target, s, tier(s.anger));
            return "forced a stalk encounter (tier " + tier(s.anger) + ")";
        }
        try {
            double v = Double.parseDouble(arg);
            s.anger = Mth.clamp((float) v, 0.0F, (float) max);
            target.setData(WitchModAttachments.DWELLER_DREAD, (float) (s.anger / max));
            target.setData(WitchModAttachments.DWELLER_ACTIVE, s.phase == Phase.CHASE ? 3 : tier(s.anger));
            return String.format("dread set to %.1f / %d (tier %d)", s.anger, (int) max, tier(s.anger));
        } catch (NumberFormatException ignored) {
        }
        int tier = tier(s.anger);
        // state machine bits that arent in the event pool
        switch (arg.toLowerCase(Locale.ROOT)) {
            case "tier0", "t0" -> { return setTierDebug(target, s, 0); }
            case "tier1", "t1" -> { return setTierDebug(target, s, 1); }
            case "tier2", "t2" -> { return setTierDebug(target, s, 2); }
            case "tier3", "t3" -> { return setTierDebug(target, s, 3); }
            case "foreplay" -> { beginForeplay(target, s); return "back to the FOREPLAY opening (no dread/fog)"; }
            case "tell" -> { enterTell(target, s, tier); return "the tell begins"; }
            case "stalk", "manifest" -> { enterStalk(target, s, tier); return "stalking"; }
            case "chase" -> { beginChase(target, s); return "the hunt begins"; }
            case "hallucinate", "sound" -> { hallucinateSound(target, s, tier); return "auditory hallucination"; }
            default -> { }
        }
        // any pool event by id, spawning a body first so in-view scares have something
        DwellerEvent event = DwellerEvents.byId(arg);
        if (event != null) {
            ensureEntity(target, s);
            boolean ok = event.run(this, target, s, level);
            return ok ? "forced '" + event.id() + "'" : "'" + event.id() + "' had no valid target/precondition (fired what it could)";
        }
        return "unknown sub-event '" + arg + "'. try a number (set dread), manifest, chase, hallucinate, or any of: "
                + DwellerEvents.ALL.stream().map(DwellerEvent::id).reduce((a, b) -> a + ", " + b).orElse("");
    }

    @Override
    public List<String> debugArgs() {
        List<String> args = new ArrayList<>(List.of("tier0", "tier1", "tier2", "tier3",
                "foreplay", "tell", "stalk", "manifest", "chase", "hallucinate"));
        for (DwellerEvent e : DwellerEvents.ALL) {
            args.add(e.id());
        }
        return args;
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        State state = STATES.computeIfAbsent(target.getUUID(), k -> {
            State fresh = new State();
            beginForeplay(target, fresh);
            fresh.ambientCd = ambientGap(target);
            // restore saved dread across relogs and normal deaths
            double saved = target.getData(WitchModAttachments.DWELLER_ANGER);
            if (saved > 0.5) {
                fresh.anger = Math.min(saved, Config.DWELLER_ANGER_MAX.get());
                fresh.phase = Phase.LULL;                  // resume the haunt instead of replaying foreplay
                fresh.foreplayTimer = 0;
                fresh.timer = dormantDuration(target, dreadFrac(fresh));
            }
            return fresh;
        });
        state.age++;
        if (state.chaseCooldown > 0) {
            state.chaseCooldown--;
        }

        // possession and behind tick here, before the foreplay early return
        tickPossession(target, state, target.serverLevel());
        tickBehind(target, state, tier(state.anger));
        if (state.possessCd > 0) {
            state.possessCd--;
        }
        if (state.behindCd > 0) {
            state.behindCd--;
        }

        // foreplay is dread free and near silent, its own tiny loop
        if (state.phase == Phase.FOREPLAY) {
            processPending(target, state);
            tickForeplay(target, state);
            target.setData(WitchModAttachments.DWELLER_ACTIVE, 0);
            target.setData(WitchModAttachments.DWELLER_DREAD, 0.0F);
            return;
        }

        // dread climbs slowly and can recede with counterplay, only dying to the hunt wipes it
        double max = Config.DWELLER_ANGER_MAX.get();
        state.anger = Mth.clamp(state.anger + dreadDelta(target, state), 0.0, max);
        int tier = tier(state.anger);
        state.sinceStalk++;
        state.tier0Ticks = tier == 0 ? state.tier0Ticks + 1 : 0;
        target.setData(WitchModAttachments.DWELLER_ACTIVE, state.phase == Phase.CHASE ? 3 : tier);
        target.setData(WitchModAttachments.DWELLER_DREAD, (float) (state.anger / max));
        target.setData(WitchModAttachments.DWELLER_ANGER, state.anger);  // saved so relogging doesnt reset it

        tickPersistent(target, state, tier);

        switch (state.phase) {
            case LULL -> tickLull(target, state, tier);
            case TELL -> tickTell(target, state, tier);
            case STALK -> tickStalk(target, state, tier);
            case RELEASE -> tickRelease(target, state, tier);
            case CHASE -> driveChase(target, state);
            default -> { }
        }
    }

    // foreplay: the dread free opening, setup for the payoff

    void beginForeplay(ServerPlayer target, State state) {
        state.phase = Phase.FOREPLAY;
        state.anger = 0.0;
        state.heat = 0.0;
        int min = Config.DWELLER_FOREPLAY_MIN_TICKS.get();
        int max = Math.max(min + 1, Config.DWELLER_FOREPLAY_MAX_TICKS.get());
        state.foreplayTimer = min + target.getRandom().nextInt(max - min);
        state.timer = foreplayWatchGap(target);
    }

    void tickForeplay(ServerPlayer target, State state) {
        ServerLevel level = target.serverLevel();
        if (--state.foreplayTimer <= 0) {
            despawn(state);
            state.phase = Phase.LULL;
            state.timer = dormantDuration(target, 0.0);
            return;
        }
        if (state.entity == null) {
            // very occasionally one faint far sting, near silence otherwise
            if (state.foreplayTimer % 200 == 0 && target.getRandom().nextInt(4) == 0) {
                playToVictim(target, WitchModSounds.DWELLER_MOOD.get(), 0.28F, 0.9F);
            }
            if (--state.timer <= 0) {
                // mostly far (75%), sometimes medium (22%), rarely close (3%)
                state.watchTier = pickWatchTier(0.0, true, target.getRandom());
                ensureEntity(target, state);
                if (state.entity != null) {
                    placeAt(state.entity, watchSpot(target, level, state.watchTier), target, level);
                    state.timer = 120 + target.getRandom().nextInt(200);
                    playToVictim(target, WitchModSounds.DWELLER_MOOD.get(), 0.35F, 0.8F);
                } else {
                    state.timer = foreplayWatchGap(target);
                }
            }
        } else {
            faceVictimHead(state.entity, target);
            // same rule as real watches: approach it and it's gone
            boolean gone = state.entity.distanceTo(target) <= Config.DWELLER_WATCH_VANISH_DISTANCE.get();
            if (gone || --state.timer <= 0) {
                despawn(state);
                state.timer = foreplayWatchGap(target);
            }
        }
    }

    static int foreplayWatchGap(ServerPlayer target) {
        int min = Config.DWELLER_FOREPLAY_WATCH_GAP_MIN.get();
        int max = Math.max(min + 1, Config.DWELLER_FOREPLAY_WATCH_GAP_MAX.get());
        return min + target.getRandom().nextInt(max - min);
    }

    /** slow climb, faster in the dark, alone and at night, and it can go negative with counterplay */
    static double dreadDelta(ServerPlayer target, State state) {
        if (state.phase == Phase.FOREPLAY) {
            return 0.0;
        }
        ServerLevel level = target.serverLevel();
        BlockPos pos = target.blockPosition();
        int light = level.getMaxLocalRawBrightness(pos);
        boolean bright = light >= Config.DWELLER_LIGHT_LEVEL.get();
        boolean dark = light <= Config.DWELLER_DARK_LEVEL.get();
        boolean day = level.isDay();
        boolean sky = level.canSeeSky(pos);
        int company = nearbyPlayers(target);

        double rise = Config.DWELLER_BASE_ANGER_PER_SECOND.get();
        if (dark) rise += Config.DWELLER_DARK_DREAD.get();
        if (company == 0) rise += Config.DWELLER_ISOLATION_DREAD.get();
        if (!day) rise += Config.DWELLER_NIGHT_DREAD.get();
        if (!sky) rise += Config.DWELLER_ENCLOSED_DREAD.get();
        // boredom: nothing happening for ages at low tiers makes it fester faster
        int t = tier(state.anger);
        if (t <= 1 && state.sinceStalk > Config.DWELLER_BOREDOM_DELAY_TICKS.get()) {
            rise += Config.DWELLER_BOREDOM_BOOST.get();
        }
        if (state.tier0Ticks >= Config.DWELLER_TIER0_STUCK_TICKS.get()) {
            rise += Config.DWELLER_TIER0_STUCK_BOOST.get();
        }

        // counterplay subtracts
        double calm = 0.0;
        if (bright) calm += Config.DWELLER_LIGHT_CALM.get() * (light / 15.0);
        if (company > 0) calm += Config.DWELLER_COMPANY_CALM.get() * Math.min(company, 3);
        if (day && sky) calm += Config.DWELLER_DAYLIGHT_CALM.get();
        // the big one: ignoring it while it's here genuinely calms it
        if (state.entity != null && state.entity.isAlive() && !isObserving(target, state.entity, level)) {
            calm += Config.DWELLER_IGNORE_CALM.get();
        }

        return (rise - calm) / 20.0;
    }

    // lull: genuine quiet, which is what makes the rest land

    void tickLull(ServerPlayer target, State state, int tier) {
        if (state.entity != null) {
            despawn(state);
        }
        state.heat = Math.max(0.0, state.heat - 0.05);
        // asleep at tier 1+: the bedside vigil comes now
        if (target.isSleeping() && tier >= 1) {
            enterStalk(target, state, tier);
            return;
        }
        // the world still stirs between encounters
        tickAmbientEvents(target, state, tier);
        if (--state.timer <= 0) {
            enterTell(target, state, tier);
        }
    }

    /** mostly atmospheric meddling, now and then something interactive */
    void tickAmbientEvents(ServerPlayer target, State state, int tier) {
        state.ambientEventCd -= chaosStep(state);
        if (state.ambientEventCd > 0) {
            return;
        }
        double frac = dreadFrac(state);
        state.ambientEventCd = (int) Mth.lerp((float) frac, 500.0F, 240.0F) + target.getRandom().nextInt(280);
        ServerLevel level = target.serverLevel();
        RandomSource r = target.getRandom();
        // a very rare explode from tier 1
        if (tier >= 1 && r.nextInt(100) < 2) {
            explodeUntamedMob(target, level);
            return;
        }
        int roll = r.nextInt(100);
        if (roll < 12) {
            interactionEvent(target, state, level);
        } else if (roll < 24) {
            knockEvent(target, state, level);
        } else if (roll < 40) {
            ambientFootsteps(target, state, r);
        } else if (roll < 49) {
            double a = r.nextDouble() * Math.PI * 2;
            double d = 14.0 + r.nextDouble() * 16.0;
            playToVictimAt(target, WitchModSounds.DWELLER_BANG.get(),
                    target.getX() + Math.cos(a) * d, target.getY(), target.getZ() + Math.sin(a) * d, 0.35F, 0.8F);
        } else if (roll < 57) {
            Vec3 b = target.position().add(directionBehind(target).scale(3.0));
            playToVictimAt(target, WitchModSounds.DWELLER_WIND.get(), b.x, b.y + 1.0, b.z, 0.55F, 1.0F);
        } else if (roll < 65) {
            DwellerEvents.WHISPER.run(this, target, state, level);
        } else if (roll < 73) {
            ambientSettle(target, level, r);
        } else if (roll < 80) {
            ambientMobUnease(target, level, r);
        } else if (roll < 86 && frac > 0.35) {
            // a far quiet scream, a red herring
            double a = r.nextDouble() * Math.PI * 2;
            double d = 22.0 + r.nextDouble() * 18.0;
            playToVictimAt(target, WitchModSounds.DWELLER_SCREAM.get(),
                    target.getX() + Math.cos(a) * d, target.getY(), target.getZ() + Math.sin(a) * d, 0.3F, 1.0F);
        } else if (roll < 91 && tier >= 1) {
            breakShapeEvent(target, level);
        } else if (roll < 95 && tier >= 1) {
            if (itemPoltergeist(target, level)) {
                addInteractDread(state);
            }
        } else if (roll < 98 && tier >= 1) {
            if (snuffOneLight(target, level)) {
                playToVictim(target, SoundEvents.FIRE_EXTINGUISH, 0.7F, 0.5F);
                addInteractDread(state);
            }
        } else {
            playToVictim(target, WitchModSounds.DWELLER_MOOD.get(), 0.4F + 0.3F * (float) frac, 0.9F);
        }
    }

    /** circling, running at you, or sneaking up behind */
    void ambientFootsteps(ServerPlayer target, State state, RandomSource r) {
        int variant = r.nextInt(3);
        if (variant == 0) {
            double a0 = r.nextDouble() * Math.PI * 2;
            double d = 5.0 + r.nextDouble() * 4.0;
            for (int i = 0; i < 5; i++) {
                double a = a0 + i * (Math.PI * 2 / 5) * (r.nextBoolean() ? 1 : -1);
                double sx = target.getX() + Math.cos(a) * d;
                double sz = target.getZ() + Math.sin(a) * d;
                state.pending.add(new Pending((t, l) ->
                        playToVictimAt(t, WitchModSounds.DWELLER_STEP.get(), sx, t.getY(), sz, 0.6F, 1.0F), i * 3 + 1));
            }
        } else if (variant == 1) {
            double a = r.nextDouble() * Math.PI * 2;
            double startD = 12.0 + r.nextDouble() * 6.0;
            Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a));
            for (int i = 0; i < 8; i++) {
                double d = startD * (1.0 - i / 8.0) + 1.5;
                double sx = target.getX() + dir.x * d;
                double sz = target.getZ() + dir.z * d;
                state.pending.add(new Pending((t, l) ->
                        playToVictimAt(t, WitchModSounds.DWELLER_STEP.get(), sx, t.getY(), sz, 0.85F, 1.25F), i * 2 + 1));
            }
        } else {
            Vec3 behind = directionBehind(target);
            for (int i = 0; i < 6; i++) {
                double d = 7.0 * (1.0 - i / 6.0) + 1.0;
                double sx = target.getX() + behind.x * d;
                double sz = target.getZ() + behind.z * d;
                state.pending.add(new Pending((t, l) ->
                        playToVictimAt(t, WitchModSounds.DWELLER_STEP.get(), sx, t.getY(), sz, 0.35F, 0.85F), i * 6 + 1));
            }
        }
    }

    /** shatters a shape out of a wall nearby but out of view */
    boolean breakShapeEvent(ServerPlayer target, ServerLevel level) {
        RandomSource r = target.getRandom();
        BlockPos origin = target.blockPosition();
        BlockPos anchor = null;
        for (int i = 0; i < 40; i++) {
            BlockPos p = origin.offset(r.nextInt(13) - 6, r.nextInt(5) - 1, r.nextInt(13) - 6);
            BlockState st = level.getBlockState(p);
            if (isCarvable(st) && !clearLineOfSight(level, target.getEyePosition(), p.getCenter())) {
                anchor = p.immutable();
                break;
            }
        }
        if (anchor == null) {
            return false;
        }
        boolean alongX = Math.abs(target.getX() - anchor.getX()) <= Math.abs(target.getZ() - anchor.getZ());
        List<BlockPos> shape = carveShape(anchor, alongX, r);
        boolean any = false;
        for (BlockPos p : shape) {
            if (isCarvable(level.getBlockState(p))) {
                level.destroyBlock(p, true);  // dropped, so it's recoverable
                any = true;
            }
        }
        if (any) {
            playToVictimAt(target, SoundEvents.STONE_BREAK, anchor.getX() + 0.5, anchor.getY() + 0.5, anchor.getZ() + 0.5, 1.0F, 0.7F);
            particleToVictim(target, ParticleTypes.SMOKE, anchor.getX() + 0.5, anchor.getY() + 0.5, anchor.getZ() + 0.5, 12, 0.4, 0.4, 0.4, 0.01);
        }
        return any;
    }

    private static List<BlockPos> carveShape(BlockPos c, boolean alongX, RandomSource r) {
        List<BlockPos> out = new ArrayList<>();
        java.util.function.BiFunction<Integer, Integer, BlockPos> at =
                (h, v) -> alongX ? c.offset(h, v, 0) : c.offset(0, v, h);
        switch (r.nextInt(3)) {
            case 0 -> {
                for (int d = -1; d <= 1; d++) {
                    out.add(at.apply(d, 0));
                    out.add(at.apply(0, d));
                }
            }
            case 1 -> {
                for (int v = -1; v <= 2; v++) {
                    out.add(at.apply(0, v));
                }
            }
            default -> {
                out.add(at.apply(-1, 0));
                out.add(at.apply(1, 0));
                out.add(at.apply(0, 1));
                out.add(at.apply(0, -1));
                out.add(at.apply(-1, 1));
                out.add(at.apply(1, 1));
                out.add(at.apply(-1, -1));
                out.add(at.apply(1, -1));
            }
        }
        return out;
    }

    /** ordinary building blocks only, never containers, ores or valuables */
    static boolean isCarvable(BlockState st) {
        if (st.isAir() || !st.getFluidState().isEmpty()) {
            return false;
        }
        if (st.getDestroySpeed(null, BlockPos.ZERO) < 0) {
            return false;  // unbreakable
        }
        return st.is(BlockTags.MINEABLE_WITH_PICKAXE) || st.is(BlockTags.MINEABLE_WITH_AXE)
                || st.is(BlockTags.MINEABLE_WITH_SHOVEL) || st.getBlock() == Blocks.GLASS
                || st.is(BlockTags.PLANKS) || st.is(BlockTags.LOGS);
    }

    private void ambientSettle(ServerPlayer target, ServerLevel level, RandomSource r) {
        BlockPos origin = target.blockPosition();
        for (int i = 0; i < 24; i++) {
            BlockPos pos = origin.offset(r.nextInt(11) - 5, r.nextInt(7) - 3, r.nextInt(11) - 5);
            BlockState st = level.getBlockState(pos);
            if (!st.isAir() && st.getFluidState().isEmpty()) {
                playToVictimAt(target, st.getSoundType().getStepSound(),
                        pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 0.5F, 0.6F + r.nextFloat() * 0.2F);
                return;
            }
        }
        playToVictim(target, WitchModSounds.DWELLER_MOOD.get(), 0.4F, 0.9F);
    }

    private void ambientMobUnease(ServerPlayer target, ServerLevel level, RandomSource r) {
        List<Animal> mobs = level.getEntitiesOfClass(Animal.class, target.getBoundingBox().inflate(16.0), Animal::isAlive);
        if (mobs.isEmpty()) {
            playToVictimAt(target, WitchModSounds.DWELLER_STEP.get(),
                    target.getX(), target.getY(), target.getZ(), 0.5F, 1.0F);
            return;
        }
        Animal m = mobs.get(r.nextInt(mobs.size()));
        if (r.nextFloat() < 0.30F) {
            // the panic spreads, passive and hostile alike
            double radius = 8.0;
            List<Mob> around = level.getEntitiesOfClass(Mob.class, m.getBoundingBox().inflate(radius),
                    e -> e.isAlive() && !(e instanceof SpaghettiManEntity) && !(e instanceof WatcherEyesEntity));
            for (Mob e : around) {
                spookMob(e, target.position(), level);
            }
        } else {
            spookMob(m, target.position(), level);
        }
    }

    void spookMob(Mob m, Vec3 from, ServerLevel level) {
        Vec3 away = m.position().subtract(from);
        away = away.horizontalDistanceSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : away.normalize();
        m.setDeltaMovement(away.x * 0.5, 0.42, away.z * 0.5);
        m.hurtMarked = true;
        level.sendParticles(ParticleTypes.SMOKE, m.getX(), m.getEyeY(), m.getZ(), 3, 0.2, 0.2, 0.2, 0.01);
    }

    boolean snuffOneLight(ServerPlayer target, ServerLevel level) {
        BlockPos origin = target.blockPosition();
        RandomSource r = target.getRandom();
        for (int i = 0; i < 40; i++) {
            BlockPos pos = origin.offset(r.nextInt(13) - 6, r.nextInt(7) - 3, r.nextInt(13) - 6);
            if (isLightSource(level.getBlockState(pos))) {
                BlockPos p = pos.immutable();
                level.destroyBlock(p, true);
                particleToVictim(target, ParticleTypes.SMOKE, p.getX() + 0.5, p.getY() + 0.6, p.getZ() + 0.5, 8, 0.1, 0.2, 0.1, 0.01);
                return true;
            }
        }
        return false;
    }

    // tell: something's coming, nothing lunges yet

    void enterTell(ServerPlayer target, State state, int tier) {
        state.phase = Phase.TELL;
        int min = Config.DWELLER_TELL_MIN_TICKS.get();
        int max = Math.max(min + 1, Config.DWELLER_TELL_MAX_TICKS.get());
        // the warning shrinks as dread builds
        state.beatTotal = Math.max(20, (int) ((min + target.getRandom().nextInt(max - min)) * (1.0 - 0.30 * tier / 3.0)));
        state.timer = state.beatTotal;
        state.signGiven = false;
        state.heat = 0.2;
        playToVictim(target, SoundEvents.WARDEN_LISTENING, 0.55F, 0.5F);  // "it has noticed you"
    }

    void tickTell(ServerPlayer target, State state, int tier) {
        double p = 1.0 - state.timer / (double) Math.max(1, state.beatTotal);
        state.heat = 0.25 + 0.5 * p;
        // one mid-beat sign, audio only
        if (!state.signGiven && p >= 0.5) {
            state.signGiven = true;
            Vec3 b = target.position().add(directionBehind(target).scale(4.0));
            playToVictimAt(target, WitchModSounds.DWELLER_MOOD.get(), b.x, b.y + 1.0, b.z, 0.55F, 0.85F);
        }
        if (--state.timer <= 0) {
            enterStalk(target, state, tier);
        }
    }

    // stalk: it's here, and only moves when you look away (weeping angel style)

    void enterStalk(ServerPlayer target, State state, int tier) {
        ServerLevel level = target.serverLevel();
        // no duplicates, dont spawn while a mimic's running
        if (target.getData(WitchModAttachments.DWELLER_MIMIC) != 0L) {
            state.phase = Phase.LULL;
            state.timer = 40;
            return;
        }
        // tier 2/3: sometimes it walks right up to size you up face to face
        if (!target.isSleeping() && tier >= 2 && target.getRandom().nextFloat() < (tier >= 3 ? 0.35F : 0.22F)
                && enterSizeUp(target, state, tier)) {
            return;
        }
        // every stalk's a passive watch in one of three bands
        state.windowWatch = false;
        if (target.isSleeping() && tier >= 1) {
            state.watchTier = WATCH_CLOSE;
            ensureEntity(target, state);
            if (state.entity != null) {
                placeAt(state.entity, bedFootSpot(target, level), target, level);  // at the foot of the bed, in view
            }
        } else {
            state.watchTier = pickWatchTier(dreadFrac(state), false, target.getRandom());
            // ~40% of the time it presses up against the far side of real glass
            Vec3 spot = null;
            if (target.getRandom().nextFloat() < 0.40F) {
                Vec3 win = windowWatchSpot(target, level, 0);
                if (win != null) {
                    spot = win;
                    state.windowWatch = true;
                }
            }
            if (spot == null) {
                spot = watchSpot(target, level, state.watchTier);
            }
            ensureEntity(target, state);
            if (state.entity == null) {
                state.phase = Phase.LULL;
                state.timer = 40;
                return;
            }
            placeAt(state.entity, spot, target, level);
        }
        if (state.entity == null) {
            state.phase = Phase.LULL;
            state.timer = 40;
            return;
        }
        state.phase = Phase.STALK;
        state.watched = 0;
        state.hasBeenSeen = false;
        state.lungeTicks = 0;
        state.sizeUp = false;
        state.sinceStalk = 0;  // an encounter, boredom clock resets
        state.beatTotal = manifestLifespan(target, tier);
        state.timer = state.beatTotal;
        state.heat = state.watchTier == WATCH_CLOSE ? 0.75 : 0.55;
        if (!state.discovered) {
            state.discovered = true;
            Curses.THE_DWELLER.get().markDiscoveredByVictim(target);
        }
    }

    void tickStalk(ServerPlayer target, State state, int tier) {
        ServerLevel level = target.serverLevel();
        SpaghettiManEntity dweller = state.entity;
        if (dweller == null || !dweller.isAlive()) {
            enterRelease(target, state, tier);
            return;
        }
        if (state.sizeUp) {
            tickSizeUp(target, state, tier);
            return;
        }
        faceVictimHead(dweller, target);

        // mid-lunge, the watch rules are off
        if (state.lungeTicks > 0) {
            tickLunge(target, state, tier);
            return;
        }

        // bedside vigil, it looms over you and might wrench the bed apart
        if (target.isSleeping()) {
            boolean broke = bedVigil(target, state, tier, level);
            if (broke || --state.timer <= 0) {
                enterRelease(target, state, tier);
            }
            return;
        }

        boolean maxDread = tier >= 3;
        boolean observed = isObserving(target, dweller, level);
        double dist = dweller.distanceTo(target);
        double prox = Mth.clamp(1.0 - dist / 16.0, 0.0, 1.0);
        state.heat = Math.max(0.6, prox);

        // breathing loops while it's close and watching
        setBreathing(target, state, dist < 11.0);

        // close behind you unseen: a breath warning, and it arms a turn-to-face scare
        Vec3 dpos = dweller.position();
        boolean behind = !observed && dist < 6.5 && isBehind(target, dweller);
        if (behind) {
            state.breathArm = 12;
            if (--state.breathCd <= 0) {
                playToVictimAt(target, WitchModSounds.DWELLER_BREATH.get(), dpos.x, dpos.y + 1.4, dpos.z, 0.3F + 0.4F * (float) prox, 1.0F);
                state.breathCd = 45 + target.getRandom().nextInt(45);
            }
        } else if (state.breathCd > 0) {
            state.breathCd--;
        }
        if (state.breathArm > 0) {
            state.breathArm--;
            if (observed && dist < 7.0) {
                playToVictimAt(target, WitchModSounds.DWELLER_BREATH.get(), dpos.x, dpos.y + 1.4, dpos.z, 1.2F, 0.85F);
                state.heat = 1.0;
                state.breathArm = 0;
            }
        }

        // hard rule: get close to any watch and it blinks away, you can never reach it
        if (!state.windowWatch && dist <= Config.DWELLER_WATCH_VANISH_DISTANCE.get()) {
            addInteractDread(state);
            if (maybeBridgeChase(target, state)) {
                return;
            }
            vanishWatch(target, state, tier);
            return;
        }

        // window watch: only meant to be seen through glass, a direct line of sight and it's gone
        if (state.windowWatch && observed && clearLineOfSight(level, target.getEyePosition(), dpos.add(0, 1.6, 0))) {
            vanishWatch(target, state, tier);
            return;
        }

        if (observed) {
            state.watched++;
            state.hasBeenSeen = true;
            // max dread: holding its gaze is the trigger for the hunt
            if (maxDread && state.chaseCooldown <= 0 && state.watched >= Config.DWELLER_MAX_DREAD_LOOK_TICKS.get()) {
                beginChase(target, state);
                return;
            }
            state.anger = Math.min(Config.DWELLER_ANGER_MAX.get(),
                    state.anger + Config.DWELLER_WATCH_ANGER_PER_SECOND.get() / 20.0);
            // hard rule: stare at any watch for 3s+ and it has to go, possibly into a lunge
            if (state.watched >= Config.DWELLER_STARE_VANISH_TICKS.get()) {
                if (maybeBridgeChase(target, state)) {
                    return;
                }
                if (tier == 2) {
                    lungeScare(target, state);  // watch -> lunge bridge
                    return;
                }
                vanishWatch(target, state, tier);
                return;
            }
        } else {
            // look away after seeing it and it might just be gone when you look back
            if (state.hasBeenSeen && state.watched > 0) {
                double chance = Mth.lerp((float) dreadFrac(state), 0.70F, 0.05F);
                if (target.getRandom().nextFloat() < chance) {
                    vanishWatch(target, state, tier);
                    return;
                }
            }
            state.watched = 0;
        }
        if (--state.timer <= 0) {
            vanishWatch(target, state, tier);  // it was there, then it wasnt
        }
    }

    /** interacting costs dread, ignoring is the counterplay */
    void addInteractDread(State state) {
        state.anger = Math.min(Config.DWELLER_ANGER_MAX.get(), state.anger + Config.DWELLER_INTERACT_DREAD.get());
    }

    /** usually runs out of sight before vanishing rather than a straight poof */
    void vanishWatch(ServerPlayer target, State state, int tier) {
        SpaghettiManEntity e = state.entity;
        double runChance = switch (state.watchTier) {
            case WATCH_CLOSE -> 0.75;
            case WATCH_MEDIUM -> 0.90;
            default -> 0.97;
        };
        if (e != null && target.getRandom().nextFloat() < runChance) {
            ServerLevel level = target.serverLevel();
            Vec3 from = e.position();
            Vec3 flee = hiddenSpot(target, level, 7.0 + target.getRandom().nextDouble() * 6.0);
            Vec3 to = flee != null ? flee : behindSpot(target, 9.0);
            for (int i = 1; i <= 4; i++) {
                final double f = i / 4.0;
                state.pending.add(new Pending((t, l) -> {
                    Vec3 p = from.lerp(to, f);
                    playToVictimAt(t, WitchModSounds.DWELLER_STEP.get(), p.x, p.y, p.z, 0.6F, 1.15F);
                }, i * 2));
            }
        }
        resolveSpike(target, state, tier, false);
    }

    /** the bedside vigil */
    /** true the tick it wrenches the bed apart */
    private boolean bedVigil(ServerPlayer target, State state, int tier, ServerLevel level) {
        state.heat = 0.85;
        if (target.tickCount % 18 == 0) {
            playToVictim(target, SoundEvents.WARDEN_HEARTBEAT, 1.0F, 0.5F);
            if (target.getRandom().nextFloat() < Config.DWELLER_BED_BREAK_CHANCE.get() && breakBedUnder(target, level)) {
                playToVictim(target, SoundEvents.WOOD_BREAK, 1.0F, 0.7F);
                playToVictim(target, SoundEvents.WARDEN_ANGRY, 0.7F, 0.7F);
                state.anger = Math.min(Config.DWELLER_ANGER_MAX.get(), state.anger + 5.0);
                return true;
            }
        }
        return false;
    }

    /** weeping angel creep, wont close in past the light lurk distance while you're lit */

    // spike: exactly one payoff, then release

    void resolveSpike(ServerPlayer target, State state, int tier, boolean reachedYou) {
        RandomSource rng = target.getRandom();
        if (reachedYou) {
            // at the top this can tip into the hunt, otherwise one close hit
            if (tier >= 3 && state.chaseCooldown <= 0 && rng.nextFloat() < 0.6F) {
                beginChase(target, state);
                return;
            }
            spikeCloseEncounter(target, state, tier);
        } else {
            // you held your ground. usually it's just gone
            if (tier >= 1 && rng.nextFloat() < 0.30F) {
                oneSetPiece(target, state, tier);
            } else if (state.entity != null) {
                Vec3 p = state.entity.position();
                playToVictimAt(target, WitchModSounds.DWELLER_WIND.get(), p.x, p.y + 1.0, p.z, 0.5F, 1.0F);
            }
        }
        enterRelease(target, state, tier);
    }

    private void spikeCloseEncounter(ServerPlayer target, State state, int tier) {
        Vec3 push = target.position().subtract(state.entity != null ? state.entity.position() : target.position());
        if (push.lengthSqr() > 1.0E-4) {
            push = push.normalize().scale(0.5);
            target.push(push.x, 0.25, push.z);
            target.hurtMarked = true;
        }
        playToVictim(target, WitchModSounds.DWELLER_SCREAM.get(), 0.9F, 1.0F);  // the custom scream, not enderman
        dwellerShake(target);
        if (tier >= 2) {
            target.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false));
        }
        state.anger = Math.min(Config.DWELLER_ANGER_MAX.get(), state.anger + 6.0 + 4.0 * tier);
    }

    // release: the exhale

    void enterRelease(ServerPlayer target, State state, int tier) {
        if (state.entity != null) {
            Vec3 p = state.entity.position();
            particleToVictim(target, ParticleTypes.SMOKE, p.x, p.y + 1.0, p.z, 14, 0.3, 0.7, 0.3, 0.01);
            despawn(state);
        }
        state.phase = Phase.RELEASE;
        int min = Config.DWELLER_RELEASE_MIN_TICKS.get();
        int max = Math.max(min + 1, Config.DWELLER_RELEASE_MAX_TICKS.get());
        state.timer = min + target.getRandom().nextInt(max - min);
        if (!state.discovered) {
            state.discovered = true;
            Curses.THE_DWELLER.get().markDiscoveredByVictim(target);
        }
    }

    void tickRelease(ServerPlayer target, State state, int tier) {
        state.heat = Math.max(0.0, state.heat - 0.04);
        if (--state.timer <= 0) {
            state.phase = Phase.LULL;
            state.timer = dormantDuration(target, dreadFrac(state));
            state.ambientCd = ambientGap(target);
        }
    }

    // staged mini events

    private record Cand(int weight, BooleanSupplier fn) {}

    /** one curated set piece as an occasional alternative ending */
    void oneSetPiece(ServerPlayer target, State state, int tier) {
        ServerLevel level = target.serverLevel();
        RandomSource random = target.getRandom();
        List<Cand> pool = new ArrayList<>();
        add(pool, 10, DwellerEvents.SHADOW_PASS, target, state, level);
        add(pool, 9, DwellerEvents.INTERACTION, target, state, level);
        add(pool, 8, DwellerEvents.KNOCK, target, state, level);
        if (tier >= 2) {
            add(pool, 11, DwellerEvents.LIGHTS_OUT, target, state, level);
            add(pool, 8, DwellerEvents.EXPLODE_MOB, target, state, level);
            add(pool, 7, DwellerEvents.ITEM_POLTERGEIST, target, state, level);
        }
        if (!runWeighted(pool, random)) {
            DwellerEvents.WHISPER.run(this, target, state, level);  // nothing else landed, a whisper never fails
        }
    }

    private void add(List<Cand> pool, int weight, DwellerEvent event, ServerPlayer target, State state, ServerLevel level) {
        pool.add(new Cand(weight, () -> event.run(this, target, state, level)));
    }

    /** on failure drop that one and retry */
    static boolean runWeighted(List<Cand> pool, RandomSource random) {
        while (!pool.isEmpty()) {
            int total = 0;
            for (Cand c : pool) {
                total += c.weight();
            }
            int pick = random.nextInt(Math.max(1, total));
            int idx = 0;
            for (int i = 0; i < pool.size(); i++) {
                pick -= pool.get(i).weight();
                if (pick < 0) {
                    idx = i;
                    break;
                }
            }
            if (pool.get(idx).fn().getAsBoolean()) {
                return true;
            }
            pool.remove(idx);
        }
        return false;
    }

    static boolean sfxTrue(ServerPlayer target, SoundEvent sound, float vol, float pitch) {
        playToVictim(target, sound, vol, pitch);
        return true;
    }

    void shadowPass(ServerPlayer target, State state) {
        double a0 = target.getRandom().nextDouble() * Math.PI * 2;
        for (int i = 0; i < 6; i++) {
            double a = a0 + i * (Math.PI / 3);
            double sx = target.getX() + Math.cos(a) * 3.0;
            double sz = target.getZ() + Math.sin(a) * 3.0;
            state.pending.add(new Pending((tgt, lvl) ->
                    playToVictimAt(tgt, WitchModSounds.DWELLER_STEP.get(), sx, tgt.getY(), sz, 0.8F, 1.2F), i * 2 + 1));
        }
        playToVictim(target, WitchModSounds.DWELLER_WIND.get(), 0.7F, 1.1F);
    }

    /** a bang behind you and a hard shake, no figure */
    void startle(ServerPlayer target) {
        RandomSource r = target.getRandom();
        Vec3 behind = target.position().add(directionBehind(target).scale(1.5));
        playToVictimAt(target, WitchModSounds.DWELLER_BANG.get(), behind.x, target.getEyeY(), behind.z, 1.0F, 0.9F + r.nextFloat() * 0.2F);
        dwellerShake(target);
    }

    /** it rushes in from where it stands and stops dead in your face screaming */
    boolean lungeScare(ServerPlayer target, State state) {
        if (state.entity == null) {
            return false;
        }
        playToVictim(target, WitchModSounds.DWELLER_SCREAM.get(), 1.0F, 1.0F);
        // a visible charge, fast but followable
        state.lungeTicks = Config.DWELLER_LUNGE_MAX_TICKS.get();
        return true;
    }

    void tickLunge(ServerPlayer target, State state, int tier) {
        state.heat = 1.0;
        state.lungeTicks--;
        boolean arrived = driveLunge(target, state);
        if (arrived || state.lungeTicks <= 0) {
            if (!arrived) {
                lungeArriveScare(target, state);  // capped just short, still deliver the payoff
            }
            if (!maybeBridgeChase(target, state)) {  // a lunge can tip into the hunt
                resolveSpike(target, state, tier, false);
            }
        }
    }

    boolean driveLunge(ServerPlayer target, State state) {
        SpaghettiManEntity e = state.entity;
        if (e == null) {
            return true;
        }
        Vec3 h = e.position();
        Vec3 flat = new Vec3(target.getX() - h.x, 0, target.getZ() - h.z);
        double gap = flat.length();
        double reach = 1.5;
        if (gap <= reach) {
            lungeArriveScare(target, state);
            return true;
        }
        Vec3 dir = flat.normalize();
        double stp = Math.min(Config.DWELLER_LUNGE_SPEED.get(), gap - reach);  // slower than before, still urgent
        placeAt(e, h.add(dir.x * stp, 0, dir.z * stp), target, target.serverLevel());
        faceVictimBody(e, dir);
        return false;
    }

    void lungeArriveScare(ServerPlayer target, State state) {
        playToVictim(target, WitchModSounds.DWELLER_BREATH.get(), 1.3F, 0.8F);
        if (target.getRandom().nextFloat() < 0.90F) {
            dwellerJumpscare(target, 60 + target.getRandom().nextInt(41));
        } else {
            dwellerShake(target);
        }
    }

    /** sizeup: right in front of you, still and passive, until you provoke it */
    boolean enterSizeUp(ServerPlayer target, State state, int tier) {
        ServerLevel level = target.serverLevel();
        if (target.getData(WitchModAttachments.DWELLER_MIMIC) != 0L) {
            return false;  // never overlap a mimic
        }
        ensureEntity(target, state);
        if (state.entity == null) {
            return false;
        }
        Vec3 spot = frontSpot(target, 4.5 + target.getRandom().nextDouble() * 2.0, level);
        placeAt(state.entity, spot, target, level);
        state.phase = Phase.STALK;
        state.sizeUp = true;
        state.windowWatch = false;
        state.watchTier = WATCH_CLOSE;
        state.watched = 0;
        state.hasBeenSeen = false;
        state.lungeTicks = 0;
        state.sinceStalk = 0;
        state.beatTotal = manifestLifespan(target, tier);
        state.timer = state.beatTotal;
        state.heat = 0.85;
        playToVictim(target, WitchModSounds.DWELLER_MOOD.get(), 0.6F, 0.7F);
        if (!state.discovered) {
            state.discovered = true;
            Curses.THE_DWELLER.get().markDiscoveredByVictim(target);
        }
        return true;
    }

    void tickSizeUp(ServerPlayer target, State state, int tier) {
        ServerLevel level = target.serverLevel();
        SpaghettiManEntity d = state.entity;
        if (d == null || !d.isAlive()) {
            enterRelease(target, state, tier);
            return;
        }
        faceVictimHead(d, target);
        if (state.lungeTicks > 0) {
            tickLunge(target, state, tier);
            return;
        }
        double dist = d.distanceTo(target);
        boolean observed = isObserving(target, d, level);
        state.heat = 0.9;
        setBreathing(target, state, dist < 12.0);
        // too close and the calm snaps
        if (dist <= Config.DWELLER_WATCH_VANISH_DISTANCE.get() + 1.0) {
            addInteractDread(state);
            sizeUpAggress(target, state, tier);
            return;
        }
        if (observed) {
            state.watched++;
            state.hasBeenSeen = true;
            state.anger = Math.min(Config.DWELLER_ANGER_MAX.get(),
                    state.anger + Config.DWELLER_WATCH_ANGER_PER_SECOND.get() / 20.0);
            if (state.watched == Config.DWELLER_SIZEUP_STARE_TICKS.get() / 2) {
                Vec3 p = d.position();
                playToVictimAt(target, WitchModSounds.DWELLER_BREATH.get(), p.x, p.y + 1.4, p.z, 0.7F, 0.85F);
            }
            if (state.watched >= Config.DWELLER_SIZEUP_STARE_TICKS.get()) {
                sizeUpAggress(target, state, tier);  // held the gaze too long, it commits
                return;
            }
        } else {
            state.watched = Math.max(0, state.watched - 1);  // looking away eases it off
        }
        if (--state.timer <= 0) {
            vanishWatch(target, state, tier);  // never provoked, it loses interest
        }
    }

    void sizeUpAggress(ServerPlayer target, State state, int tier) {
        if (maybeBridgeChase(target, state)) {
            return;
        }
        if (!lungeScare(target, state)) {
            resolveSpike(target, state, tier, true);
        }
    }

    /** a dread based roll to bridge straight into the hunt */
    boolean maybeBridgeChase(ServerPlayer target, State state) {
        if (state.chaseCooldown > 0 || state.entity == null || !state.entity.isAlive()) {
            return false;
        }
        double chance = Mth.lerp((float) dreadFrac(state),
                (float) (double) Config.DWELLER_BRIDGE_CHASE_MIN_CHANCE.get(),
                (float) (double) Config.DWELLER_BRIDGE_CHASE_MAX_CHANCE.get());
        if (target.getRandom().nextFloat() >= chance) {
            return false;
        }
        beginChase(target, state);
        return true;
    }

    static Vec3 frontSpot(ServerPlayer target, double dist, ServerLevel level) {
        Vec3 look = target.getViewVector(1.0F);
        Vec3 flat = new Vec3(look.x, 0, look.z);
        flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : flat.normalize();
        return groundSnap(target, target.position().add(flat.scale(dist)));
    }

    /** interaction: it meddles with the doors and chests around you */
    boolean interactionEvent(ServerPlayer target, State state, ServerLevel level) {
        RandomSource r = target.getRandom();
        BlockPos origin = target.blockPosition();
        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-7, -4, -7), origin.offset(7, 4, 7))) {
            if (isInteractable(level.getBlockState(p))) {
                candidates.add(p.immutable());
            }
        }
        if (candidates.isEmpty()) {
            return false;
        }
        java.util.Collections.shuffle(candidates, new java.util.Random(r.nextLong()));
        int count = Math.min(r.nextFloat() < 0.82F ? 1 : 2 + r.nextInt(3), candidates.size());  // usually 1, rarely 2-4
        boolean any = false;
        for (int i = 0; i < count; i++) {
            any |= interactWith(target, state, level, candidates.get(i));
        }
        return any;
    }

    static boolean isInteractable(BlockState st) {
        if ((st.is(BlockTags.DOORS) || st.is(BlockTags.TRAPDOORS) || st.is(BlockTags.FENCE_GATES))
                && st.hasProperty(BlockStateProperties.OPEN)) {
            return true;
        }
        Block b = st.getBlock();
        return b instanceof ChestBlock || b instanceof EnderChestBlock || b instanceof BarrelBlock;
    }

    private boolean interactWith(ServerPlayer target, State state, ServerLevel level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        Block b = st.getBlock();
        double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
        if ((st.is(BlockTags.DOORS) || st.is(BlockTags.TRAPDOORS) || st.is(BlockTags.FENCE_GATES))
                && st.hasProperty(BlockStateProperties.OPEN)) {
            boolean open = st.getValue(BlockStateProperties.OPEN);
            level.setBlock(pos, st.setValue(BlockStateProperties.OPEN, !open), 3);
            if (st.is(BlockTags.DOORS)) {  // keep both halves in step
                for (BlockPos n : new BlockPos[]{pos.above(), pos.below()}) {
                    BlockState ns = level.getBlockState(n);
                    if (ns.is(BlockTags.DOORS) && ns.hasProperty(BlockStateProperties.OPEN)) {
                        level.setBlock(n, ns.setValue(BlockStateProperties.OPEN, !open), 3);
                    }
                }
            }
            SoundEvent s = st.is(BlockTags.TRAPDOORS)
                    ? (open ? SoundEvents.WOODEN_TRAPDOOR_CLOSE : SoundEvents.WOODEN_TRAPDOOR_OPEN)
                    : st.is(BlockTags.FENCE_GATES)
                    ? (open ? SoundEvents.FENCE_GATE_CLOSE : SoundEvents.FENCE_GATE_OPEN)
                    : (open ? SoundEvents.WOODEN_DOOR_CLOSE : SoundEvents.WOODEN_DOOR_OPEN);
            playToVictimAt(target, s, x, y, z, 1.0F, 0.85F);
            return true;
        }
        // containers: the real lid animation
        RandomSource r = target.getRandom();
        if (b instanceof BarrelBlock && st.hasProperty(BlockStateProperties.OPEN)) {
            level.setBlock(pos, st.setValue(BlockStateProperties.OPEN, true), 3);
            playToVictimAt(target, SoundEvents.BARREL_OPEN, x, y, z, 0.8F, 1.0F);
            state.pending.add(new Pending((tgt, lvl) -> {
                BlockState now = lvl.getBlockState(pos);
                if (now.getBlock() instanceof BarrelBlock && now.hasProperty(BlockStateProperties.OPEN)) {
                    lvl.setBlock(pos, now.setValue(BlockStateProperties.OPEN, false), 3);
                    playToVictimAt(tgt, SoundEvents.BARREL_CLOSE, x, y, z, 0.8F, 1.0F);
                }
            }, 25 + r.nextInt(25)));
            return true;
        }
        if (b instanceof ChestBlock || b instanceof EnderChestBlock) {
            boolean ender = b instanceof EnderChestBlock;
            level.blockEvent(pos, b, 1, 1);  // 1 viewer = open
            playToVictimAt(target, ender ? SoundEvents.ENDER_CHEST_OPEN : SoundEvents.CHEST_OPEN, x, y, z, 0.8F, 1.0F);
            state.pending.add(new Pending((tgt, lvl) -> {
                Block nb = lvl.getBlockState(pos).getBlock();
                if (nb instanceof ChestBlock || nb instanceof EnderChestBlock) {
                    lvl.blockEvent(pos, nb, 1, 0);  // 0 viewers = close
                    playToVictimAt(tgt, ender ? SoundEvents.ENDER_CHEST_CLOSE : SoundEvents.CHEST_CLOSE, x, y, z, 0.8F, 1.0F);
                }
            }, 25 + r.nextInt(25)));
            return true;
        }
        return false;
    }

    boolean itemPoltergeist(ServerPlayer target, ServerLevel level) {
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, target.getBoundingBox().inflate(8.0), ItemEntity::isAlive);
        if (items.isEmpty()) {
            return false;
        }
        RandomSource r = target.getRandom();
        for (ItemEntity it : items) {
            it.setDeltaMovement((r.nextDouble() - 0.5) * 0.4, 0.4 + r.nextDouble() * 0.3, (r.nextDouble() - 0.5) * 0.4);
            it.hurtMarked = true;
            level.sendParticles(ParticleTypes.ENCHANT, it.getX(), it.getY() + 0.3, it.getZ(), 6, 0.2, 0.2, 0.2, 0.02);
        }
        playToVictim(target, SoundEvents.ENCHANTMENT_TABLE_USE, 0.6F, 0.6F);
        return true;
    }

    void dwellerShake(ServerPlayer target) {
        target.setData(WitchModAttachments.DWELLER_SHAKE_END, target.level().getGameTime() + Config.DWELLER_SHAKE_TICKS.get());
    }

    /** gibs a nearby untamed mob, a jumpscare and a real danger sign */
    boolean explodeUntamedMob(ServerPlayer target, ServerLevel level) {
        List<Mob> nearby = level.getEntitiesOfClass(Mob.class,
                target.getBoundingBox().inflate(14.0),
                e -> e.isAlive() && !(e instanceof SpaghettiManEntity) && !(e instanceof WatcherEyesEntity)
                        && !(e instanceof net.minecraft.world.entity.OwnableEntity oe && oe.getOwnerUUID() != null)
                        && !(e instanceof net.minecraft.world.entity.TamableAnimal ta && ta.isTame()));
        if (nearby.isEmpty()) {
            return false;
        }
        Mob poor = nearby.get(target.getRandom().nextInt(nearby.size()));
        double x = poor.getX();
        double y = poor.getY() + 0.3;
        double z = poor.getZ();
        poor.hurt(level.damageSources().magic(), 1000.0F);
        bloodyBurst(level, x, y, z);
        level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0F, 1.0F);
        shakeNearbyPlayers(target, level);
        // everything nearby bolts
        for (Mob e : level.getEntitiesOfClass(Mob.class, target.getBoundingBox().inflate(18.0),
                e -> e.isAlive() && e != poor && !(e instanceof SpaghettiManEntity) && !(e instanceof WatcherEyesEntity))) {
            spookMob(e, new Vec3(x, y, z), level);
        }
        // a real damaging shockwave done by hand, no block damage
        double power = Math.max(0.5, Config.DWELLER_EXPLODE_ENTITY_POWER.get());
        double radius = 2.0 + power;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
                net.minecraft.world.phys.AABB.ofSize(new Vec3(x, y, z), radius * 2, radius * 2, radius * 2),
                le -> le.isAlive() && le != poor && !(le instanceof SpaghettiManEntity))) {
            double d = Math.sqrt(e.distanceToSqr(x, y, z));
            if (d > radius) {
                continue;
            }
            double falloff = 1.0 - d / radius;
            e.hurt(level.damageSources().magic(), (float) (power * 2.0 * falloff));
            Vec3 kb = e.position().subtract(x, y, z);
            if (kb.horizontalDistanceSqr() > 1.0E-4) {
                kb = kb.normalize().scale(0.6 * falloff);
                e.push(kb.x, 0.3 * falloff, kb.z);
                if (e instanceof ServerPlayer sp) {
                    sp.hurtMarked = true;
                }
            }
        }
        return true;
    }

    // possession + behind (tier 2+)

    /** tagged so a stuck one can always be found and freed */
    static final String POSSESSED_TAG = "witchmod_possessed";

    /** a possession can never permanently brick a mob */
    static void freeStuckPossessed(ServerLevel level, net.minecraft.world.phys.AABB box) {
        for (net.minecraft.world.entity.Mob m : level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, box,
                e -> e.getTags().contains(POSSESSED_TAG))) {
            m.setNoAi(false);
            m.removeTag(POSSESSED_TAG);
        }
    }

    boolean possessionEvent(ServerPlayer target, State state, ServerLevel level) {
        // self heal first, free any stuck ones
        freeStuckPossessed(level, target.getBoundingBox().inflate(64.0));
        state.possessedId = -1;
        List<net.minecraft.world.entity.animal.Animal> mobs = level.getEntitiesOfClass(
                net.minecraft.world.entity.animal.Animal.class, target.getBoundingBox().inflate(16.0),
                e -> e.isAlive()
                        && !(e instanceof net.minecraft.world.entity.TamableAnimal ta && ta.isTame())
                        && !(e instanceof net.minecraft.world.entity.OwnableEntity oe && oe.getOwnerUUID() != null));
        if (mobs.isEmpty()) {
            return false;
        }
        net.minecraft.world.entity.animal.Animal poor = mobs.get(target.getRandom().nextInt(mobs.size()));
        poor.setNoAi(true);
        poor.setDeltaMovement(Vec3.ZERO);
        poor.addTag(POSSESSED_TAG);
        state.possessedId = poor.getId();
        state.possessPhase = 0;
        state.possessTimer = 30 + target.getRandom().nextInt(50);
        state.possessCd = Config.DWELLER_POSSESS_COOLDOWN.get();
        playToVictimAt(target, WitchModSounds.DWELLER_MOOD.get(), poor.getX(), poor.getEyeY(), poor.getZ(), 0.6F, 0.5F);
        return true;
    }

    private static void releasePossessed(State state, ServerLevel level) {
        if (state.possessedId >= 0 && level.getEntity(state.possessedId) instanceof net.minecraft.world.entity.Mob mob) {
            mob.setNoAi(false);
            mob.removeTag(POSSESSED_TAG);
        }
        state.possessedId = -1;
    }

    void tickPossession(ServerPlayer target, State state, ServerLevel level) {
        if (state.possessedId < 0) {
            return;
        }
        net.minecraft.world.entity.Entity e = level.getEntity(state.possessedId);
        if (!(e instanceof net.minecraft.world.entity.Mob mob) || !mob.isAlive()) {
            state.possessedId = -1;
            return;
        }
        if (state.possessPhase == 0) {
            // still, violently snapping its head about. noai on purpose so it doesnt wander
            mob.setNoAi(true);
            mob.setDeltaMovement(0, mob.getDeltaMovement().y, 0);
            RandomSource r = target.getRandom();
            float yaw = r.nextFloat() * 360F - 180F;
            float pitch = (r.nextFloat() - 0.5F) * 140F;
            mob.yRotO = mob.getYRot();
            mob.yBodyRotO = mob.yBodyRot;
            mob.yHeadRotO = mob.yHeadRot;
            mob.xRotO = mob.getXRot();
            mob.setYRot(yaw);
            mob.setYBodyRot(yaw);
            mob.setYHeadRot(yaw);
            mob.setXRot(pitch);
            mob.hurtMarked = true;
            if (--state.possessTimer <= 0) {
                state.possessPhase = 1;
                state.possessTimer = 220;  // give up after ~11s
                mob.setNoAi(false);
            }
            return;
        }
        double reach = 2.2;
        if (mob.distanceToSqr(target) <= reach * reach) {
            Vec3 spot = mob.position();
            boolean flash = state.entity == null && target.getRandom().nextBoolean();
            if (flash) {
                mob.discard();
                flashVanish(target, state, level, spot);
            } else {
                explodePossessed(target, state, level, mob);
            }
            state.possessedId = -1;
            return;
        }
        // real navigation and a velocity backup so it always closes in
        mob.getNavigation().moveTo(target.getX(), target.getY(), target.getZ(), 1.35);
        mob.getLookControl().setLookAt(target);
        Vec3 toYou = target.position().subtract(mob.position());
        if (toYou.horizontalDistanceSqr() > 1.0E-4) {
            Vec3 step = new Vec3(toYou.x, 0, toYou.z).normalize().scale(0.14);
            Vec3 v = mob.getDeltaMovement();
            mob.setDeltaMovement(step.x, v.y, step.z);
            mob.hurtMarked = true;
            mob.setYRot((float) (Mth.atan2(step.z, step.x) * (180.0 / Math.PI)) - 90F);
            mob.setYBodyRot(mob.getYRot());
        }
        if (--state.possessTimer <= 0) {
            releasePossessed(state, level);  // gave up, give its ai back
        }
    }

    void flashVanish(ServerPlayer target, State state, ServerLevel level, Vec3 spot) {
        SpaghettiManEntity temp = WitchModEntities.SPAGHETTI_MAN.get().create(level);
        if (temp == null) {
            return;
        }
        temp.setVictim(target.getUUID());
        temp.setPos(spot.x, surfaceY(level, spot.x, spot.z, target.getY()), spot.z);
        faceVictimBody(temp, target.position().subtract(temp.position()));
        level.addFreshEntity(temp);
        dwellerJumpscare(target, 40);
        playToVictim(target, WitchModSounds.DWELLER_SCREAM.get(), 1.0F, 1.0F);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, spot.x, spot.y + 0.6, spot.z, 25, 0.3, 0.5, 0.3, 0.02);
        state.pending.add(new Pending((t, l) -> temp.discard(), 8));  // gone in ~0.4s
    }

    void explodePossessed(ServerPlayer target, State state, ServerLevel level, net.minecraft.world.entity.Mob mob) {
        double x = mob.getX(), y = mob.getY() + 0.3, z = mob.getZ();
        mob.discard();
        bloodyBurst(level, x, y, z);
        level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0F, 1.0F);
        shakeNearbyPlayers(target, level);
        double power = Math.max(0.5, Config.DWELLER_EXPLODE_ENTITY_POWER.get());
        double radius = 2.0 + power;
        for (LivingEntity le : level.getEntitiesOfClass(LivingEntity.class,
                net.minecraft.world.phys.AABB.ofSize(new Vec3(x, y, z), radius * 2, radius * 2, radius * 2),
                l -> l.isAlive() && !(l instanceof SpaghettiManEntity))) {
            double d = Math.sqrt(le.distanceToSqr(x, y, z));
            if (d > radius) {
                continue;
            }
            double falloff = 1.0 - d / radius;
            le.hurt(level.damageSources().magic(), (float) (power * 2.0 * falloff));
            Vec3 kb = le.position().subtract(x, y, z);
            if (kb.horizontalDistanceSqr() > 1.0E-4) {
                kb = kb.normalize().scale(0.6 * falloff);
                le.push(kb.x, 0.3 * falloff, kb.z);
                if (le instanceof ServerPlayer sp) {
                    sp.hurtMarked = true;
                }
            }
        }
    }

    /** turn fast and you might catch him watching, then he's gone */
    void tickBehind(ServerPlayer target, State state, int tier) {
        float yaw = target.getYRot();
        if (!Float.isNaN(state.prevYaw) && tier >= 2 && state.behindCd <= 0
                && state.entity == null && state.possessedId < 0 && state.phase != Phase.CHASE) {
            float delta = Math.abs(Mth.wrapDegrees(yaw - state.prevYaw));
            if (delta > Config.DWELLER_BEHIND_TURN_DEGREES.get()
                    && target.getRandom().nextFloat() < Config.DWELLER_BEHIND_CHANCE.get().floatValue()) {
                behindGlimpse(target, state, target.serverLevel());
                state.behindCd = Config.DWELLER_BEHIND_COOLDOWN.get();
            }
        }
        state.prevYaw = yaw;
    }

    boolean behindGlimpse(ServerPlayer target, State state, ServerLevel level) {
        Vec3 look = target.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        if (flat.lengthSqr() < 1.0E-4) {
            flat = new Vec3(0, 0, 1);
        }
        Vec3 spot = target.position().add(flat.normalize().scale(Config.DWELLER_BEHIND_DISTANCE.get()));
        SpaghettiManEntity temp = WitchModEntities.SPAGHETTI_MAN.get().create(level);
        if (temp == null) {
            return false;
        }
        temp.setVictim(target.getUUID());
        temp.setPos(spot.x, surfaceY(level, spot.x, spot.z, target.getY()), spot.z);
        faceVictimBody(temp, target.position().subtract(temp.position()));
        level.addFreshEntity(temp);
        playToVictim(target, WitchModSounds.DWELLER_BREATH.get(), 0.6F, 0.9F);
        state.pending.add(new Pending((t, l) -> temp.discard(), Config.DWELLER_BEHIND_TICKS.get()));
        return true;
    }

    void bloodyBurst(ServerLevel level, double x, double y, double z) {
        RandomSource rr = level.random;
        DustParticleOptions blood = new DustParticleOptions(new Vector3f(0.6F, 0.0F, 0.0F), 2.5F);
        level.sendParticles(blood, x, y + 0.8, z, 140, 0.7, 0.9, 0.7, 0.3);
        level.sendParticles(blood, x, y + 0.8, z, 70, 0.25, 0.4, 0.25, 0.85);
        for (int i = 0; i < 40; i++) {
            double ang = rr.nextDouble() * Math.PI * 2;
            double sp = 0.4 + rr.nextDouble() * 0.7;
            level.sendParticles(blood, x, y + 0.8, z, 0, Math.cos(ang) * sp, 0.2 + rr.nextDouble() * 0.6, Math.sin(ang) * sp, 1.0);
        }
        level.sendParticles(ParticleTypes.CRIMSON_SPORE, x, y + 0.8, z, 70, 0.6, 0.8, 0.6, 0.1);
        level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, x, y + 0.8, z, 24, 0.4, 0.5, 0.4, 0.1);
        level.playSound(null, x, y, z, WitchModSounds.DWELLER_BANG.get(), SoundSource.HOSTILE, 0.5F, 1.0F);
        level.playSound(null, x, y, z, WitchModSounds.DWELLER_SPLATTER.get(), SoundSource.HOSTILE, 1.0F, 1.0F);
    }

    boolean breakNearbyBlock(ServerPlayer target, ServerLevel level) {
        BlockPos origin = target.blockPosition();
        RandomSource random = target.getRandom();
        for (int attempt = 0; attempt < 28; attempt++) {
            BlockPos pos = origin.offset(random.nextInt(11) - 5, random.nextInt(6) - 2, random.nextInt(11) - 5);
            if (breakable(level.getBlockState(pos))) {
                level.destroyBlock(pos, false);
                return true;
            }
        }
        return false;
    }

    static boolean breakable(BlockState st) {
        return st.is(BlockTags.DOORS) || st.is(BlockTags.TRAPDOORS) || st.is(BlockTags.WOODEN_FENCES)
                || st.getBlock() == Blocks.GLASS || st.is(BlockTags.IMPERMEABLE);
    }

    boolean snuffNearbyLight(ServerPlayer target, ServerLevel level) {
        BlockPos origin = target.blockPosition();
        int r = 7;
        boolean any = false;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -4, -r), origin.offset(r, 4, r))) {
            BlockState st = level.getBlockState(pos);
            if (isLightSource(st)) {
                BlockPos p = pos.immutable();
                level.destroyBlock(p, true);  // true = drop the item
                particleToVictim(target, ParticleTypes.SMOKE, p.getX() + 0.5, p.getY() + 0.6, p.getZ() + 0.5, 8, 0.1, 0.2, 0.1, 0.01);
                any = true;
            }
        }
        return any;
    }

    static boolean isLightSource(BlockState st) {
        return st.is(BlockTags.CANDLES) || st.is(BlockTags.CAMPFIRES)
                || st.getBlock() == Blocks.TORCH || st.getBlock() == Blocks.WALL_TORCH
                || st.getBlock() == Blocks.SOUL_TORCH || st.getBlock() == Blocks.SOUL_WALL_TORCH
                || st.getBlock() == Blocks.LANTERN || st.getBlock() == Blocks.SOUL_LANTERN
                || st.getBlock() == Blocks.GLOWSTONE || st.getBlock() == Blocks.JACK_O_LANTERN
                || st.getBlock() == Blocks.SEA_LANTERN || st.getBlock() == Blocks.SHROOMLIGHT
                || st.getBlock() == Blocks.REDSTONE_LAMP && st.hasProperty(BlockStateProperties.LIT) && st.getValue(BlockStateProperties.LIT)
                || st.getBlock() == Blocks.END_ROD;
    }

    boolean breakBedUnder(ServerPlayer target, ServerLevel level) {
        BlockPos pos = target.getSleepingPos().orElse(target.blockPosition());
        if (level.getBlockState(pos).is(BlockTags.BEDS)) {
            target.stopSleeping();
            level.destroyBlock(pos, false);
            return true;
        }
        return false;
    }

    // persistent systems, every phase

    void tickPersistent(ServerPlayer target, State state, int tier) {
        // possession auto roll (an active one ticks in ontick)
        if (tier >= 2 && state.possessedId < 0 && state.possessCd <= 0
                && target.getRandom().nextInt(Math.max(1, Config.DWELLER_POSSESS_CHANCE_DENOM.get())) == 0) {
            possessionEvent(target, state, target.serverLevel());
        }
        processPending(target, state);
        tickEyes(target, state);
        tickWatch(target, state);
        // the one readable cue
        if (state.phase != Phase.CHASE) {
            tickHeartbeat(target, state);
        }
        tickMood(target, state);
        laughOnTierUp(target, state);
        tickDarkEyes(target, state);
        // auditory hallucinations
        if (state.phase == Phase.LULL || state.phase == Phase.RELEASE || state.phase == Phase.CHASE) {
            state.hallucCd -= chaosStep(state);
            if (state.hallucCd <= 0) {
                hallucinateSound(target, state, tier);
                state.hallucCd = hallucinationGap(target, tier);
            }
        }
        // chase chaos: the world goes haywire mid-hunt too
        if (state.phase == Phase.CHASE) {
            tickAmbientEvents(target, state, tier);
        }
        // low tier: passive mobs fall silent and stare at you
        if (tier <= 1 && state.watchTimer <= 0 && state.phase == Phase.LULL
                && target.getRandom().nextInt(1200) == 0) {
            mobStare(target, state);
        }
        if (state.phase != Phase.STALK) {
            setBreathing(target, state, false);
        }
    }

    // custom sound ambience

    /** mood ambience and some red herrings, on a dread scaled timer */
    /** during a chase everything runs 4x as fast */
    static int chaosStep(State state) {
        return state.phase == Phase.CHASE ? 4 : 1;
    }

    void tickMood(ServerPlayer target, State state) {
        state.moodCd -= chaosStep(state);
        if (state.moodCd > 0) {
            return;
        }
        RandomSource r = target.getRandom();
        double frac = dreadFrac(state);
        // mood stings stay rare and unsettling, not a drone
        int base = (int) (Mth.lerp((float) frac, 600.0F, 280.0F) * 2.2F);
        state.moodCd = Math.max(460, base / 2 + r.nextInt(base));
        float vol = 0.45F + 0.45F * (float) frac;
        int roll = r.nextInt(100);
        if (roll < 8) {
            Vec3 b = target.position().add(directionBehind(target).scale(1.6 + r.nextDouble()));
            playToVictimAt(target, WitchModSounds.DWELLER_POP.get(), b.x, b.y + 1.0, b.z, 0.9F, 0.95F + r.nextFloat() * 0.1F);
            dwellerShake(target);
        } else if (roll < 20) {
            Vec3 b = target.position().add(directionBehind(target).scale(4.0 + r.nextDouble() * 6.0));
            playToVictimAt(target, WitchModSounds.DWELLER_WIND.get(), b.x, b.y + 1.0, b.z, 0.5F + 0.3F * (float) frac, 1.0F);
        } else if (roll < 25 && frac > 0.4) {
            // a scream, rare and distant. was that a chase? (no)
            double a = r.nextDouble() * Math.PI * 2;
            double d = 20.0 + r.nextDouble() * 20.0;
            playToVictimAt(target, WitchModSounds.DWELLER_SCREAM.get(),
                    target.getX() + Math.cos(a) * d, target.getY(), target.getZ() + Math.sin(a) * d, 0.35F, 1.0F);
        } else if (roll < 60) {
            BlockPos p = target.blockPosition().offset(r.nextInt(17) - 8, r.nextInt(5) - 2, r.nextInt(17) - 8);
            playMoodSound(target, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, true, vol);
        } else {
            playMoodSound(target, target.getX(), target.getY(), target.getZ(), false, vol);
        }
    }

    /** a 28% chance it's a wind gust instead */
    void playMoodSound(ServerPlayer target, double x, double y, double z, boolean positional, float vol) {
        RandomSource r = target.getRandom();
        if (r.nextFloat() < 0.28F) {
            float pitch = 0.4F + r.nextFloat() * 0.35F;
            if (positional) {
                playToVictimAt(target, WitchModSounds.DWELLER_WIND.get(), x, y, z, 0.6F, pitch);
            } else {
                playToVictim(target, WitchModSounds.DWELLER_WIND.get(), 0.6F, pitch);
            }
        } else if (positional) {
            playToVictimAt(target, WitchModSounds.DWELLER_MOOD.get(), x, y, z, vol, 1.0F);
        } else {
            playToVictim(target, WitchModSounds.DWELLER_MOOD.get(), vol, 1.0F);
        }
    }

    /** a laugh each time dread crosses a boundary */
    void laughOnTierUp(ServerPlayer target, State state) {
        double[] bounds = laughBoundaries();
        int idx = state.lastLaughBoundary;
        for (int i = bounds.length - 1; i > state.lastLaughBoundary; i--) {
            if (state.anger >= bounds[i]) {
                idx = i;
                break;
            }
        }
        if (idx <= state.lastLaughBoundary) {
            return;
        }
        boolean full = (idx % 2) == 1;  // boundaries alternate half / full
        state.lastLaughBoundary = idx;
        if (full) {
            playToVictim(target, WitchModSounds.DWELLER_LAUGH.get(), 1.0F, 1.0F);
        } else if (target.getRandom().nextFloat() < 0.5F) {
            playToVictim(target, WitchModSounds.DWELLER_LAUGH.get(), 0.45F, 1.0F);
        }
    }

    private static double[] laughBoundaries() {
        double t1 = Config.DWELLER_TIER1_THRESHOLD.get();
        double t2 = Config.DWELLER_TIER2_THRESHOLD.get();
        double t3 = Config.DWELLER_TIER3_THRESHOLD.get();
        return new double[] {t1 / 2.0, t1, (t1 + t2) / 2.0, t2, (t2 + t3) / 2.0, t3};
    }

    static boolean isBehind(ServerPlayer target, SpaghettiManEntity dweller) {
        Vec3 to = dweller.position().subtract(target.position());
        if (to.horizontalDistanceSqr() < 1.0E-4) {
            return false;
        }
        return target.getViewVector(1.0F).dot(to.normalize()) < -0.1;
    }

    /** a synced flag, the client owns the loop */
    void setBreathing(ServerPlayer target, State state, boolean on) {
        if (on != state.breathingOn) {
            state.breathingOn = on;
            target.setData(WitchModAttachments.DWELLER_BREATHING, on ? 1 : 0);
        }
    }

    /** the heartbeat, the one legible signal. silent in the lull */
    void tickHeartbeat(ServerPlayer target, State state) {
        double heat = Mth.clamp((float) state.heat, 0.0F, 1.0F);
        if (heat < 0.12) {
            state.heartbeatCd = 20;  // silent while calm, the quiet is the point
            return;
        }
        if (--state.heartbeatCd > 0) {
            return;
        }
        int min = Config.DWELLER_HEARTBEAT_MIN_TICKS.get();
        int max = Config.DWELLER_HEARTBEAT_MAX_TICKS.get();
        state.heartbeatCd = Math.max(4, (int) Mth.lerp((float) heat, (float) max, (float) min));
        playToVictim(target, SoundEvents.WARDEN_HEARTBEAT, 0.35F + 0.55F * (float) heat, 0.5F + 0.65F * (float) heat);
    }

    void processPending(ServerPlayer target, State state) {
        if (state.pending.isEmpty()) {
            return;
        }
        ServerLevel level = target.serverLevel();
        Iterator<Pending> it = state.pending.iterator();
        while (it.hasNext()) {
            Pending p = it.next();
            if (--p.delay <= 0) {
                try {
                    p.act.run(target, level);
                } catch (Exception ignored) {
                    // stale reference, drop it
                }
                it.remove();
            }
        }
    }

    // knock event

    boolean knockEvent(ServerPlayer target, State state, ServerLevel level) {
        List<BlockPos> found = new ArrayList<>();
        BlockPos origin = target.blockPosition();
        RandomSource random = target.getRandom();
        int want = Config.DWELLER_KNOCK_BLOCKS.get();
        for (int attempt = 0; attempt < 110 && found.size() < want; attempt++) {
            BlockPos pos = origin.offset(random.nextInt(17) - 8, random.nextInt(9) - 4, random.nextInt(17) - 8);
            if (isKnockable(level.getBlockState(pos)) && !found.contains(pos)) {
                found.add(pos.immutable());
            }
        }
        if (found.isEmpty()) {
            return false;
        }
        // one knock at the doomed blocks, a beat, then the lot shatters
        BlockPos centre = found.get(0);
        playToVictimAt(target, WitchModSounds.DWELLER_KNOCK.get(),
                centre.getX() + 0.5, centre.getY() + 0.5, centre.getZ() + 0.5, 1.1F, 1.0F);
        int shatterDelay = Config.DWELLER_KNOCK_SHATTER_MIN_TICKS.get()
                + random.nextInt(Math.max(1, Config.DWELLER_KNOCK_SHATTER_MAX_TICKS.get() - Config.DWELLER_KNOCK_SHATTER_MIN_TICKS.get()));
        final List<BlockPos> doomed = found;
        state.pending.add(new Pending((tgt, lvl) -> {
            boolean any = false;
            for (BlockPos at : doomed) {
                BlockState st = lvl.getBlockState(at);
                if (!st.isAir()) {
                    lvl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st),
                            at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 24, 0.3, 0.4, 0.3, 0.12);
                    lvl.sendParticles(ParticleTypes.SMOKE, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 12, 0.3, 0.4, 0.3, 0.02);
                    lvl.destroyBlock(at, false);
                    any = true;
                }
            }
            if (any) {
                double cx = centre.getX() + 0.5, cy = centre.getY() + 0.5, cz = centre.getZ() + 0.5;
                lvl.playSound(null, cx, cy, cz, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.5F, 0.7F);
                lvl.playSound(null, cx, cy, cz, WitchModSounds.DWELLER_BANG.get(), SoundSource.HOSTILE, 1.0F, 1.0F);
                shakeNearbyPlayers(tgt, lvl);
            }
        }, shatterDelay));
        return true;
    }

    static boolean isKnockable(BlockState st) {
        if (st.isAir() || !st.getFluidState().isEmpty()) {
            return false;
        }
        return st.is(BlockTags.DOORS) || st.is(BlockTags.TRAPDOORS) || st.getBlock() == Blocks.GLASS
                || st.is(BlockTags.IMPERMEABLE) || st.is(BlockTags.WOODEN_FENCES) || isCarvable(st);
    }

    /** the knock shatter is a shared jumpscare */
    void shakeNearbyPlayers(ServerPlayer origin, ServerLevel level) {
        long end = level.getGameTime() + Config.DWELLER_SHAKE_TICKS.get();
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, origin.getBoundingBox().inflate(16.0), ServerPlayer::isAlive)) {
            p.setData(WitchModAttachments.DWELLER_SHAKE_END, end);
        }
    }

    // distant watch + eyes in the dark

    static final int WATCH_FAR = 0, WATCH_MEDIUM = 1, WATCH_CLOSE = 2;

    /** far dominates when calm, close takes over near the top */
    static int pickWatchTier(double frac, boolean foreplay, RandomSource r) {
        if (foreplay) {
            int roll = r.nextInt(100);
            return roll < 3 ? WATCH_CLOSE : roll < 25 ? WATCH_MEDIUM : WATCH_FAR;  // 75 far / 22 medium / 3 close
        }
        double far = 1.0 - 0.85 * frac;
        double med = 0.35 + 0.10 * frac;
        double close = 0.05 + 0.90 * frac;
        double p = r.nextDouble() * (far + med + close);
        if (p < far) {
            return WATCH_FAR;
        }
        return p < far + med ? WATCH_MEDIUM : WATCH_CLOSE;
    }

    /** far and medium need a real clear line of sight */
    Vec3 watchSpot(ServerPlayer target, ServerLevel level, int watchTier) {
        double dMin;
        double dMax;
        boolean needLos;
        switch (watchTier) {
            case WATCH_CLOSE -> { dMin = 8.0; dMax = 16.0; needLos = false; }
            case WATCH_MEDIUM -> { dMin = 18.0; dMax = 29.0; needLos = true; }
            default -> { dMin = 30.0; dMax = 50.0; needLos = true; }
        }
        RandomSource r = target.getRandom();
        // chosen outside your view cone so you turn and find it
        for (int i = 0; i < 20; i++) {
            double d = dMin + r.nextDouble() * (dMax - dMin);
            Vec3 s = outOfViewSpot(target, d);
            if (!needLos || clearLineOfSight(level, target.getEyePosition(), s.add(0, 1.6, 0))) {
                return s;
            }
        }
        return outOfViewSpot(target, (dMin + dMax) * 0.5);
    }

    static Vec3 outOfViewSpot(ServerPlayer target, double dist) {
        Vec3 look = target.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : flat.normalize();
        RandomSource r = target.getRandom();
        double side = r.nextBoolean() ? 1 : -1;
        double rot = side * (Math.toRadians(70) + r.nextDouble() * Math.toRadians(110));  // 70-180 degrees off centre
        return groundSnap(target, target.position().add(rotateY(flat, rot).scale(dist)));
    }

    boolean forceDistantWatch(ServerPlayer target, State state) {
        enterStalk(target, state, tier(state.anger));
        return state.phase == Phase.STALK;
    }

    boolean forceWatch(ServerPlayer target, State state, int band) {
        ServerLevel level = target.serverLevel();
        int tier = tier(state.anger);
        ensureEntity(target, state);
        if (state.entity == null) {
            return false;
        }
        state.watchTier = band;
        state.windowWatch = false;
        placeAt(state.entity, watchSpot(target, level, band), target, level);
        beginWatchBeat(target, state, tier);
        return true;
    }

    boolean forceWindowWatch(ServerPlayer target, State state) {
        ServerLevel level = target.serverLevel();
        int tier = tier(state.anger);
        Vec3 spot = windowWatchSpot(target, level, 16.0);
        if (spot == null) {
            return false;  // no window to peer through
        }
        ensureEntity(target, state);
        if (state.entity == null) {
            return false;
        }
        state.watchTier = WATCH_MEDIUM;
        state.windowWatch = true;
        placeAt(state.entity, spot, target, level);
        beginWatchBeat(target, state, tier);
        return true;
    }

    private void beginWatchBeat(ServerPlayer target, State state, int tier) {
        state.phase = Phase.STALK;
        state.watched = 0;
        state.hasBeenSeen = false;
        state.sizeUp = false;
        state.lungeTicks = 0;
        state.beatTotal = manifestLifespan(target, tier);
        state.timer = state.beatTotal;
        state.heat = state.watchTier == WATCH_CLOSE ? 0.75 : 0.55;
    }

    void tickDarkEyes(ServerPlayer target, State state) {
        if (state.eyesTimer > 0 || --state.eyesCd > 0) {
            return;
        }
        state.eyesCd = 400 + target.getRandom().nextInt(600);  // 20-50s between
        int light = target.serverLevel().getMaxLocalRawBrightness(target.blockPosition());
        if (light <= Config.DWELLER_DARK_LEVEL.get() && target.getRandom().nextFloat() < 0.6F) {
            eyesEvent(target, state);
        }
    }

    // watching eyes

    boolean eyesEvent(ServerPlayer target, State state) {
        ServerLevel level = target.serverLevel();
        int min = Config.DWELLER_EYES_MIN.get();
        int max = Math.max(min, Config.DWELLER_EYES_MAX.get());
        int count = min + target.getRandom().nextInt(max - min + 1);
        double dist = Config.DWELLER_EYES_DISTANCE.get();
        RandomSource random = target.getRandom();
        for (int i = 0; i < count; i++) {
            double a = (Math.PI * 2 * i / count) + (random.nextDouble() - 0.5) * 0.6;
            double d = dist * (0.8 + random.nextDouble() * 0.4);
            Vec3 spot = groundSnap(target, target.position().add(Math.cos(a) * d, 0, Math.sin(a) * d));
            WatcherEyesEntity eyes = WitchModEntities.WATCHER_EYES.get().create(level);
            if (eyes == null) {
                continue;
            }
            eyes.setVictim(target.getUUID());
            eyes.setPos(spot.x, spot.y + 1.4 + random.nextDouble() * 0.6, spot.z);
            level.addFreshEntity(eyes);
            state.eyesIds.add(eyes.getId());
        }
        if (state.eyesIds.isEmpty()) {
            return false;
        }
        int minT = Config.DWELLER_EYES_MIN_TICKS.get();
        int maxT = Config.DWELLER_EYES_MAX_TICKS.get();
        state.eyesTimer = minT + random.nextInt(Math.max(1, maxT - minT));
        playToVictim(target, WitchModSounds.DWELLER_MOOD.get(), 0.4F, 0.7F);
        return true;
    }

    void tickEyes(ServerPlayer target, State state) {
        if (state.eyesTimer <= 0) {
            return;
        }
        ServerLevel level = target.serverLevel();
        for (int id : state.eyesIds) {
            if (level.getEntity(id) instanceof WatcherEyesEntity eyes && eyes.isAlive()) {
                Vec3 dir = target.getEyePosition().subtract(eyes.position());
                if (dir.horizontalDistanceSqr() > 1.0E-4) {
                    float yaw = (float) (Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
                    eyes.setYRot(yaw);
                    eyes.setYBodyRot(yaw);
                    eyes.setYHeadRot(yaw);
                    eyes.setXRot((float) (-(Mth.atan2(dir.y, dir.horizontalDistance()) * (180.0 / Math.PI))));
                }
            }
        }
        if (target.tickCount % 5 == 0) {
            state.eyesIds.removeIf(id -> {
                if (level.getEntity(id) instanceof WatcherEyesEntity eyes) {
                    if (eyes.distanceToSqr(target) < 9.0) {
                        eyes.discard();
                        return true;
                    }
                    return false;
                }
                return true;
            });
        }
        if (--state.eyesTimer <= 0 || state.eyesIds.isEmpty()) {
            clearEyes(target, state);
        }
    }

    void clearEyes(ServerPlayer target, State state) {
        ServerLevel level = target.serverLevel();
        for (int id : state.eyesIds) {
            if (level.getEntity(id) instanceof WatcherEyesEntity eyes && eyes.isAlive()) {
                particleToVictim(target, ParticleTypes.SMOKE, eyes.getX(), eyes.getY(), eyes.getZ(), 4, 0.1, 0.1, 0.1, 0.0);
                eyes.discard();
            }
        }
        state.eyesIds.clear();
        state.eyesTimer = 0;
    }

    // mob stare

    boolean mobStare(ServerPlayer target, State state) {
        ServerLevel level = target.serverLevel();
        List<Mob> mobs = level.getEntitiesOfClass(Mob.class, target.getBoundingBox().inflate(16.0),
                m -> m.isAlive() && !(m instanceof SpaghettiManEntity) && !(m instanceof WatcherEyesEntity)
                        && (m instanceof Animal || m instanceof net.minecraft.world.entity.npc.AbstractVillager));
        if (mobs.isEmpty()) {
            return false;
        }
        clearWatch(target, state);
        for (Mob m : mobs) {
            m.setNoAi(true);
            m.setSilent(true);
            state.watchIds.add(m.getId());
        }
        state.watchTimer = 60 + target.getRandom().nextInt(101);
        return true;
    }

    void tickWatch(ServerPlayer target, State state) {
        if (state.watchTimer <= 0) {
            return;
        }
        ServerLevel level = target.serverLevel();
        for (int id : state.watchIds) {
            if (level.getEntity(id) instanceof Mob m && m.isAlive()) {
                m.setDeltaMovement(0, Math.min(0, m.getDeltaMovement().y), 0);
                m.hurtMarked = true;
                Vec3 dir = target.position().subtract(m.position());
                if (dir.horizontalDistanceSqr() > 1.0E-4) {
                    float yaw = (float) (Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
                    m.setYRot(yaw);
                    m.setYBodyRot(yaw);
                    m.setYHeadRot(yaw);
                    m.setXRot((float) (-(Mth.atan2(dir.y, dir.horizontalDistance()) * (180.0 / Math.PI))));
                }
            }
        }
        if (--state.watchTimer <= 0) {
            clearWatch(target, state);
        }
    }

    void clearWatch(ServerPlayer target, State state) {
        ServerLevel level = target.serverLevel();
        for (int id : state.watchIds) {
            if (level.getEntity(id) instanceof Mob m) {
                m.setNoAi(false);
                m.setSilent(false);
            }
        }
        state.watchIds.clear();
        state.watchTimer = 0;
    }

    /** flash and dark: a flinch, a bright white flash, then darkness */
    void dwellerJumpscare(ServerPlayer target, int darkTicks) {
        dwellerShake(target);
        target.setData(WitchModAttachments.DWELLER_FLASH_END, target.level().getGameTime() + 8);
        target.addEffect(new MobEffectInstance(MobEffects.DARKNESS, darkTicks, 0, false, false));
    }

    // mimic (its own thing, not delusions)

    boolean mimicEvent(ServerPlayer target, State state) {
        // no duplicates
        if (state.entity != null || target.getData(WitchModAttachments.DWELLER_MIMIC) != 0L) {
            return false;
        }
        target.setData(WitchModAttachments.DWELLER_MIMIC, target.getRandom().nextLong() | 1L);  // never 0
        playToVictim(target, SoundEvents.WARDEN_LISTENING, 0.6F, 0.7F);
        state.anger = Math.min(Config.DWELLER_ANGER_MAX.get(), state.anger + 3.0);
        // end a beat after the client's longest vignette so the impostor cant linger
        state.pending.add(new Pending(
                (t, l) -> t.setData(WitchModAttachments.DWELLER_MIMIC, 0L),
                Config.DWELLER_MIMIC_BURST_TICKS.get() + 40));
        return true;
    }

    /** a fake attacker vanishes, from you hitting it or it reaching you */

    // static hooks from the event handler

    /** unhittable, swallow the swing so no bad packet goes out */
    public static boolean onDwellerAttacked(ServerPlayer attacker, Entity entity) {
        State s = STATES.get(attacker.getUUID());
        if (s == null || entity != s.entity) {
            return false;
        }
        CurseTheDweller self = (CurseTheDweller) Curses.THE_DWELLER.get();
        self.addInteractDread(s);  // swinging at it is interacting, it costs dread
        attacker.setData(WitchModAttachments.DWELLER_DREAD, (float) (s.anger / Config.DWELLER_ANGER_MAX.get()));
        if (s.phase == Phase.STALK) {
            self.vanishWatch(attacker, s, tier(s.anger));
        } else if (s.phase == Phase.FOREPLAY) {
            self.despawn(s);
            s.timer = foreplayWatchGap(attacker);
        }
        return true;
    }

    /** dying to the hunt is the one thing that wipes dread */
    public static void onVictimDeath(ServerPlayer player) {
        State s = STATES.get(player.getUUID());
        if (s == null) {
            return;
        }
        if (s.phase == Phase.CHASE) {
            s.anger = 0.0;  // it caught you, a clean slate
        }
        CurseTheDweller self = (CurseTheDweller) Curses.THE_DWELLER.get();
        self.despawn(s);
        self.clearEyes(player, s);
        self.clearWatch(player, s);
        s.pending.clear();
        s.phase = Phase.LULL;
        s.heat = 0.0;
        s.chaseCooldown = Config.DWELLER_CHASE_COOLDOWN_TICKS.get();
        s.timer = dormantDuration(player, dreadFrac(s));
        int t = tier(s.anger);
        player.setData(WitchModAttachments.DWELLER_ACTIVE, t);
        player.setData(WitchModAttachments.DWELLER_DREAD, (float) (s.anger / Config.DWELLER_ANGER_MAX.get()));
        player.setData(WitchModAttachments.DWELLER_ANGER, s.anger);  // persist through the death
    }

    static double tierStart(int tier) {
        return switch (tier) {
            case 1 -> Config.DWELLER_TIER1_THRESHOLD.get();
            case 2 -> Config.DWELLER_TIER2_THRESHOLD.get();
            case 3 -> Config.DWELLER_TIER3_THRESHOLD.get();
            default -> 0.0;
        };
    }

    private String setTierDebug(ServerPlayer target, State state, int tier) {
        if (state.phase == Phase.FOREPLAY) {
            state.phase = Phase.LULL;
            state.timer = dormantDuration(target, 0.0);
        }
        state.anger = Mth.clamp((float) tierStart(tier) + 0.5F, 0.0F, (float) (double) Config.DWELLER_ANGER_MAX.get());
        target.setData(WitchModAttachments.DWELLER_DREAD, (float) (state.anger / Config.DWELLER_ANGER_MAX.get()));
        target.setData(WitchModAttachments.DWELLER_ACTIVE, tier(state.anger));
        return "dread set to TIER " + tier + " (" + String.format("%.1f", state.anger) + ")";
    }

    // auditory hallucinations

    void hallucinateSound(ServerPlayer target, State state, int tier) {
        RandomSource random = target.getRandom();
        double a = random.nextDouble() * Math.PI * 2;
        double d = 3.0 + random.nextDouble() * (6.0 + 5.0 * tier);
        double x = target.getX() + Math.cos(a) * d;
        double z = target.getZ() + Math.sin(a) * d;
        double y = target.getY() + (random.nextDouble() - 0.4) * 3.0;
        int roll = random.nextInt(100);
        if (roll < 14) {
            int steps = 3 + random.nextInt(3);
            for (int i = 0; i < steps; i++) {
                double f = 1.0 - i / (double) steps;
                double sx = target.getX() + Math.cos(a) * d * f;
                double sz = target.getZ() + Math.sin(a) * d * f;
                state.pending.add(new Pending((tgt, lvl) ->
                        playToVictimAt(tgt, WitchModSounds.DWELLER_STEP.get(), sx, tgt.getY(), sz, 0.7F, 1.0F), i * 5 + 1));
            }
        } else if (roll < 24) {
            int hits = 3 + random.nextInt(4);
            for (int i = 0; i < hits; i++) {
                state.pending.add(new Pending((tgt, lvl) ->
                        playToVictimAt(tgt, SoundEvents.STONE_HIT, x, y - 2, z, 0.8F, 0.9F), i * (3 + random.nextInt(4)) + 1));
            }
            state.pending.add(new Pending((tgt, lvl) ->
                    playToVictimAt(tgt, SoundEvents.STONE_BREAK, x, y - 2, z, 0.8F, 0.9F), hits * 5 + 4));
        } else if (roll < 31) {
            playToVictimAt(target, SoundEvents.CHEST_OPEN, x, y, z, 0.8F, 1.0F);
            state.pending.add(new Pending((tgt, lvl) ->
                    playToVictimAt(tgt, SoundEvents.CHEST_CLOSE, x, y, z, 0.8F, 1.0F), 25 + random.nextInt(20)));
        } else if (roll < 37) {
            playToVictimAt(target, random.nextBoolean() ? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.WOODEN_DOOR_CLOSE, x, y, z, 0.9F, 1.0F);
        } else if (roll < 43) {
            int rounds = 2 + random.nextInt(3);
            for (int i = 0; i < rounds; i++) {
                state.pending.add(new Pending((tgt, lvl) ->
                        playToVictimAt(tgt, random.nextBoolean() ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_CRIT, x, y, z, 0.9F, 1.0F), i * 12 + 1));
                state.pending.add(new Pending((tgt, lvl) ->
                        playToVictimAt(tgt, SoundEvents.ZOMBIE_HURT, x, y, z, 0.9F, 1.0F), i * 12 + 5));
            }
            if (random.nextBoolean()) {
                state.pending.add(new Pending((tgt, lvl) ->
                        playToVictimAt(tgt, SoundEvents.ZOMBIE_DEATH, x, y, z, 0.9F, 1.0F), rounds * 12 + 6));
            }
        } else if (roll < 48) {
            playToVictimAt(target, SoundEvents.GENERIC_EAT, x, y, z, 0.7F, 1.0F);
            state.pending.add(new Pending((tgt, lvl) ->
                    playToVictimAt(tgt, SoundEvents.PLAYER_BURP, x, y, z, 0.7F, 1.0F), 20 + random.nextInt(15)));
        } else if (roll < 53) {
            // the swing lands then it cries, the order sells it
            SoundEvent cry = switch (random.nextInt(4)) {
                case 0 -> SoundEvents.COW_HURT;
                case 1 -> SoundEvents.PIG_HURT;
                case 2 -> SoundEvents.SHEEP_HURT;
                default -> SoundEvents.CHICKEN_HURT;
            };
            playToVictimAt(target, SoundEvents.PLAYER_ATTACK_STRONG, x, y, z, 0.8F, 1.0F);
            state.pending.add(new Pending((tgt, lvl) -> playToVictimAt(tgt, cry, x, y, z, 0.9F, 1.0F), 4 + random.nextInt(4)));
        } else if (roll < 58) {
            SoundEvent amb = switch (random.nextInt(3)) {
                case 0 -> SoundEvents.SKELETON_AMBIENT;
                case 1 -> SoundEvents.SPIDER_AMBIENT;
                default -> SoundEvents.ZOMBIE_AMBIENT;
            };
            playToVictimAt(target, amb, x, y, z, 0.8F, 1.0F);
        } else if (roll < 63) {
            playToVictimAt(target, random.nextBoolean() ? SoundEvents.VILLAGER_AMBIENT : SoundEvents.VILLAGER_TRADE, x, y, z, 0.8F, 1.0F);
        } else if (roll < 68) {
            playToVictimAt(target, SoundEvents.AMBIENT_CAVE.value(), x, y, z, 1.0F, 1.0F);  // the cave that isnt there
        } else if (roll < 72) {
            for (int i = 0; i < 3; i++) {
                state.pending.add(new Pending((tgt, lvl) ->
                        playToVictimAt(tgt, SoundEvents.PLAYER_SWIM, x, y, z, 0.8F, 1.0F), i * 6 + 1));
            }
            state.pending.add(new Pending((tgt, lvl) -> playToVictimAt(tgt, SoundEvents.PLAYER_SPLASH, x, y, z, 0.8F, 1.0F), 20));
        } else if (roll < 76) {
            playToVictimAt(target, SoundEvents.ENDERMAN_TELEPORT, x, y, z, 0.9F, 1.0F);
        } else if (roll < 80) {
            playToVictimAt(target, SoundEvents.TNT_PRIMED, x, y, z, 0.8F, 1.0F);
            state.pending.add(new Pending((tgt, lvl) ->
                    playToVictimAt(tgt, SoundEvents.GENERIC_EXPLODE.value(), x + 6, y, z + 6, 0.6F, 1.0F), 34));
        } else if (roll < 83) {
            Vec3 behind = target.position().add(directionBehind(target).scale(3.0));
            playToVictimAt(target, SoundEvents.CREEPER_PRIMED, behind.x, behind.y + 1.0, behind.z, 1.0F, 1.0F);
            state.pending.add(new Pending((tgt, lvl) -> {
                playToVictimAt(tgt, SoundEvents.GENERIC_EXPLODE.value(), behind.x, behind.y + 1.0, behind.z, 0.9F, 1.0F);
                dwellerShake(tgt);
            }, 30));
        } else if (roll < 86) {
            playToVictimAt(target, SoundEvents.ANVIL_LAND, x, y, z, 0.7F, 1.0F);
        } else if (roll < 89) {
            playToVictimAt(target, SoundEvents.ARROW_SHOOT, x, y, z, 0.9F, 1.0F);
        } else if (roll < 92) {
            playToVictimAt(target, random.nextBoolean() ? SoundEvents.ITEM_PICKUP : SoundEvents.EXPERIENCE_ORB_PICKUP, x, y, z, 0.6F, 1.0F);
        } else if (roll < 95) {
            playToVictimAt(target, SoundEvents.PLAYER_BIG_FALL, x, y, z, 0.8F, 1.0F);
            state.pending.add(new Pending((tgt, lvl) -> playToVictimAt(tgt, WitchModSounds.DWELLER_STEP.get(), x, y, z, 0.6F, 1.0F), 6 + random.nextInt(6)));
        } else {
            playToVictimAt(target, WitchModSounds.DWELLER_MOOD.get(), x, y, z, 0.5F, 0.9F);
        }
    }

    // ambient dread

    // the hunt (survivable)

    void beginChase(ServerPlayer target, State state) {
        state.phase = Phase.CHASE;
        state.chaseTicks = 0;
        state.chaseCount++;
        state.chaseStuck = 0;
        state.heat = 1.0;
        // ~20-35s, a bit longer at higher dread
        int cmin = Config.DWELLER_CHASE_MIN_TICKS.get();
        int cmax = Math.max(cmin + 1, Config.DWELLER_CHASE_MAX_TICKS.get());
        double fdur = dreadFrac(state);
        int lo = (int) Mth.lerp((float) fdur, cmin, cmin + (cmax - cmin) * 0.5F);
        state.chaseMaxThisRun = lo + target.getRandom().nextInt(Math.max(1, cmax - lo));
        // bridge: a watch/sizeup/lunge already out erupts into the hunt where it stands
        boolean hadEntity = state.entity != null && state.entity.isAlive();
        double curDist = hadEntity ? state.entity.distanceTo(target) : Double.MAX_VALUE;
        ensureEntity(target, state);
        if (state.entity != null) {
            boolean keepPlace = hadEntity && curDist >= Config.DWELLER_CHASE_MIN_START_DISTANCE.get();
            if (!keepPlace) {
                double startDist;
                if (hadEntity) {
                    // a bridge that was too close, push it back to the close chase distance
                    startDist = Config.DWELLER_CLOSE_CHASE_DISTANCE.get();
                } else {
                    double closeChance = Mth.lerp((float) dreadFrac(state),
                            (float) (double) Config.DWELLER_CLOSE_CHASE_MIN_CHANCE.get(),
                            (float) (double) Config.DWELLER_CLOSE_CHASE_MAX_CHANCE.get());
                    startDist = target.getRandom().nextFloat() < closeChance
                            ? Config.DWELLER_CLOSE_CHASE_DISTANCE.get()
                            : Config.DWELLER_CHASE_START_DISTANCE.get();
                }
                Vec3 spot = target.position().add(directionBehind(target).scale(startDist));
                placeAt(state.entity, groundSnap(target, spot), target, target.serverLevel());
            }
        }
        state.sizeUp = false;
        state.lungeTicks = 0;
        state.chaseLungeTicks = 0;
        state.chaseLungeCd = 0;
        state.chaseLastDist = state.entity != null ? state.entity.distanceTo(target) : 6.0;
        state.chaseStepDist = 0.0;
        // real physics for the hunt: gravity, collision, step up, pathfinding
        enterPhysicsMode(state.entity);
        setBreathing(target, state, false);  // the chase has its own soundscape
        target.setData(WitchModAttachments.DWELLER_ACTIVE, 3);
        // the scream at its starting spot so it comes from where it lunges
        Vec3 at = state.entity != null ? state.entity.position() : target.position();
        playToVictimAt(target, WitchModSounds.DWELLER_SCREAM.get(), at.x, at.y + 1.0, at.z, 1.2F, 1.0F);
    }

    /** the hunt: it actually sprints after you with real pathfinding */
    void driveChase(ServerPlayer target, State state) {
        ensureEntity(target, state);
        SpaghettiManEntity dweller = state.entity;
        if (dweller == null) {
            return;
        }
        Vec3 you = target.position();
        double dist = dweller.distanceTo(target);
        if (dist <= Config.DWELLER_TOUCH_DISTANCE.get()) {
            finale(target, state);  // it caught you
            return;
        }
        // nowhere's safe: bumping into any passive mob mid-hunt might be it
        if (Config.DWELLER_PASSIVE_COLLISION_KILL.get()
                && target.level() instanceof ServerLevel chaseLevel && collidedWithPassive(target, chaseLevel)) {
            finale(target, state);
            return;
        }

        if (state.chaseLungeCd > 0) {
            state.chaseLungeCd--;
        }
        // mid-leap, ai's frozen and it's under pure physics, dont reassert navigation
        if (state.chaseLungeTicks > 0) {
            driveChaseLunge(target, state);
            return;
        }
        enterPhysicsMode(dweller);
        if (dreadFrac(state) >= Config.DWELLER_CHASE_LUNGE_MIN_FRAC.get() && state.chaseLungeCd <= 0
                && dist <= Config.DWELLER_CHASE_LUNGE_RANGE.get() && dweller.onGround()) {
            startChaseLunge(target, state, dweller.position(), you, dist);
            return;
        }

        // speed scales with dread and ramps across the hunt
        double f = dreadFrac(state);
        double rampProg = Mth.clamp(state.chaseTicks / (double) Config.DWELLER_CHASE_RAMP_TICKS.get(), 0.0, 1.0);
        // near a real sprint, building a bit, deliberately catchable-ish
        double rampMult = Mth.lerp((float) rampProg, 0.85F, 1.0F);
        double sprint = Config.DWELLER_CHASE_SPRINT.get() * rampMult * (1.0 + 0.18 * f);

        // repath a few times a second
        if (dweller.tickCount % 5 == 0 || dweller.getNavigation().isDone()) {
            boolean pathed = dweller.getNavigation().moveTo(you.x, you.y, you.z, sprint);
            if (!pathed) {
                // no path right now, nudge straight at you
                dweller.getMoveControl().setWantedPosition(you.x, you.y, you.z, sprint);
            }
        }
        dweller.getLookControl().setLookAt(target.getX(), target.getEyeY(), target.getZ());

        // ground pathing crawls in water so drive it directly
        if (dweller.isInWater()) {
            Vec3 toYou = new Vec3(you.x - dweller.getX(), 0, you.z - dweller.getZ());
            if (toYou.lengthSqr() > 1.0E-4) {
                toYou = toYou.normalize().scale(Config.DWELLER_CHASE_WATER_SPEED.get());
            }
            Vec3 dm = dweller.getDeltaMovement();
            dweller.setDeltaMovement(toYou.x, Math.max(dm.y, 0.06), toYou.z);
            dweller.hasImpulse = true;
        }

        // footsteps off the actual distance moved so the cadence follows its speed
        double moved = dweller.position().distanceTo(new Vec3(dweller.xo, dweller.yo, dweller.zo));
        state.chaseStepDist += moved;
        double stride = Config.DWELLER_CHASE_STRIDE.get();
        if (state.chaseStepDist >= stride && moved > 0.01) {
            state.chaseStepDist -= stride;
            Vec3 fp = dweller.position();
            float pitch = 0.9F + 0.3F * (float) rampMult + target.getRandom().nextFloat() * 0.1F;
            playToVictimAt(target, WitchModSounds.DWELLER_STEP.get(), fp.x, fp.y + 0.1, fp.z, 0.85F, pitch);
        }

        // stuck detection: it has to keep closing, only after a long stretch of failing does it teleport
        double newDist = dweller.distanceTo(target);
        boolean progressing = newDist < state.chaseLastDist - 0.02;
        if (progressing) {
            state.chaseStuck = 0;
        } else {
            state.chaseStuck += dweller.getNavigation().isDone() ? 2 : 1;
        }
        state.chaseLastDist = newDist;
        int stuckThreshold = (int) (Config.DWELLER_CHASE_STUCK_TICKS.get() * (1.0 + f));
        if (state.chaseStuck >= stuckThreshold && dist > 5.0 && !dweller.isInWater()) {
            chaseTeleport(target, dweller);
            state.chaseStuck = 0;
            state.chaseLastDist = dweller.distanceTo(target);
        }

        if (target.tickCount % 6 == 0) {
            float q = (float) (1.0 - Mth.clamp(dist / 16.0, 0.0, 1.0));
            playToVictim(target, SoundEvents.WARDEN_HEARTBEAT, 1.0F, 1.1F + 0.5F * q);
        }

        state.chaseTicks++;
        if (state.chaseTicks >= state.chaseMaxThisRun) {
            loseTrail(target, state);
        }
    }

    static void enterPhysicsMode(SpaghettiManEntity e) {
        if (e == null) {
            return;
        }
        if (e.isNoAi()) {
            e.setNoAi(false);
        }
        e.setNoGravity(false);
        e.noPhysics = false;
        // deliberately not setsprinting, that stacks a hidden +30%
        var speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getBaseValue() != Config.DWELLER_CHASE_MOVE_SPEED.get()) {
            speed.setBaseValue(Config.DWELLER_CHASE_MOVE_SPEED.get());
        }
        if (e.getNavigation() instanceof GroundPathNavigation gpn) {
            gpn.setCanFloat(true);
            gpn.setCanOpenDoors(true);
        }
    }

    /** a real dodgeable physics leap at you */
    void startChaseLunge(ServerPlayer target, State state, Vec3 here, Vec3 you, double dist) {
        SpaghettiManEntity e = state.entity;
        if (e == null) {
            return;
        }
        boolean camping = you.y > here.y + Config.DWELLER_CHASE_LUNGE_CLIMB_HEIGHT.get();
        Vec3 flat = new Vec3(you.x - here.x, 0, you.z - here.z);
        flat = flat.lengthSqr() < 1.0E-4 ? directionBehind(target).scale(-1) : flat.normalize();
        double vh = (camping ? Config.DWELLER_CHASE_LUNGE_CLIMB_SPEED.get() : Config.DWELLER_CHASE_LUNGE_SPEED.get()) / 20.0;
        double vy = camping ? Config.DWELLER_CHASE_LUNGE_CLIMB_UP.get() : 0.42;
        e.getNavigation().stop();
        e.setNoAi(true);  // freeze the ai so it cant override the leap, gravity still applies
        e.setDeltaMovement(flat.x * vh, vy, flat.z * vh);
        e.hasImpulse = true;
        e.hurtMarked = true;
        state.chaseLungeTicks = Config.DWELLER_CHASE_LUNGE_TICKS.get();
        state.chaseLungeCd = Config.DWELLER_CHASE_LUNGE_COOLDOWN_TICKS.get();
        state.heat = 1.0;
        faceVictimBody(e, flat);
        Vec3 p = e.position();
        playToVictimAt(target, SoundEvents.RAVAGER_ROAR, p.x, p.y + 1.0, p.z, 1.3F, 0.5F);
        playToVictimAt(target, WitchModSounds.DWELLER_WIND.get(), p.x, p.y + 1.0, p.z, 0.9F, 0.8F);
    }

    void driveChaseLunge(ServerPlayer target, State state) {
        SpaghettiManEntity e = state.entity;
        if (e == null) {
            state.chaseLungeTicks = 0;
            return;
        }
        faceVictimBody(e, target.position().subtract(e.position()));
        if (e.distanceTo(target) <= Config.DWELLER_TOUCH_DISTANCE.get()) {
            finale(target, state);
            return;
        }
        state.chaseLungeTicks--;
        boolean landed = e.onGround() && state.chaseLungeTicks < Config.DWELLER_CHASE_LUNGE_TICKS.get() - 2;
        if (landed || state.chaseLungeTicks <= 0) {
            state.chaseLungeTicks = 0;
            state.chaseLastDist = e.distanceTo(target);
            state.chaseStuck = 0;
            state.chaseStepDist = 0.0;
        }
    }

    /** the fallback blink when it cant path to you */
    void chaseTeleport(ServerPlayer target, SpaghettiManEntity dweller) {
        Vec3 from = dweller.position();
        particleToVictim(target, ParticleTypes.PORTAL, from.x, from.y + 1.0, from.z, 18, 0.3, 0.6, 0.3, 0.2);
        double ang = target.getRandom().nextDouble() * Math.PI * 2;
        double d = Config.DWELLER_CHASE_TELEPORT_DISTANCE.get() * (0.6 + target.getRandom().nextDouble() * 0.5);
        Vec3 spot = groundSnap(target, target.position().add(Math.cos(ang) * d, 0, Math.sin(ang) * d));
        dweller.setPos(spot.x, spot.y, spot.z);
        faceVictimBody(dweller, target.position().subtract(spot));
        particleToVictim(target, ParticleTypes.PORTAL, spot.x, spot.y + 1.0, spot.z, 18, 0.3, 0.6, 0.3, 0.2);
        // wind at both ends instead of a teleport pop
        playToVictimAt(target, WitchModSounds.DWELLER_WIND.get(), from.x, from.y + 1.0, from.z, 0.9F, 1.0F);
        playToVictimAt(target, WitchModSounds.DWELLER_WIND.get(), spot.x, spot.y + 1.0, spot.z, 0.9F, 1.0F);
    }

    /** lost the trail (anti-softlock), back to watching but dread stays maxed */
    void loseTrail(ServerPlayer target, State state) {
        despawn(state);
        state.phase = Phase.RELEASE;
        state.heat = 0.4;
        state.timer = Config.DWELLER_RELEASE_MIN_TICKS.get();
        // the cooldown shrinks with dread
        state.chaseCooldown = chaseCooldownFor(state);
        playToVictim(target, SoundEvents.WARDEN_DEATH, 0.7F, 1.1F);
    }

    static int chaseCooldownFor(State state) {
        double t3 = Config.DWELLER_TIER3_THRESHOLD.get();
        double max = Config.DWELLER_ANGER_MAX.get();
        double f = Mth.clamp((float) ((state.anger - t3) / Math.max(1.0, max - t3)), 0.0F, 1.0F);
        return (int) Mth.lerp((float) f, Config.DWELLER_CHASE_COOLDOWN_TICKS.get(), Config.DWELLER_CHASE_MIN_COOLDOWN_TICKS.get());
    }

    private boolean collidedWithPassive(ServerPlayer target, ServerLevel level) {
        return !level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(0.1),
                e -> e != target && e.isAlive()
                        && !(e instanceof net.minecraft.world.entity.player.Player)
                        && !(e instanceof net.minecraft.world.entity.monster.Enemy)
                        && !(e instanceof SpaghettiManEntity)
                        && !(e instanceof com.oliver.witchmod.entities.WatcherEyesEntity)).isEmpty();
    }

    void finale(ServerPlayer target, State state) {
        ServerLevel level = target.serverLevel();
        double x = target.getX(), y = target.getY(), z = target.getZ();
        RandomSource rr = target.getRandom();
        bloodyBurst(level, x, y + 0.7, z);
        // a real explosion but no terrain damage, oliver's call
        float power = (float) (double) Config.DWELLER_FINALE_EXPLOSION_POWER.get();
        if (power > 0.0F) {
            level.explode(null, x, y + 0.5, z, power, Level.ExplosionInteraction.NONE);
        }

        // your head and a splatter of redstone placed on the ground
        placeRemains(level, target, rr);

        // treat the touch as instant death even if the kill gets refused (creative etc)
        state.anger = 0.0;
        despawn(state);
        clearEyes(target, state);
        state.pending.clear();
        state.phase = Phase.LULL;
        state.heat = 0.0;
        setBreathing(target, state, false);
        state.chaseCooldown = Config.DWELLER_CHASE_COOLDOWN_TICKS.get();
        state.timer = dormantDuration(target, dreadFrac(state));
        target.setData(WitchModAttachments.DWELLER_ACTIVE, 0);
        target.setData(WitchModAttachments.DWELLER_DREAD, 0.0F);
        target.setData(WitchModAttachments.DWELLER_ANGER, 0.0);
        // the kill itself, skipped in creative
        if (!target.isCreative()) {
            target.hurt(com.oliver.witchmod.data.WitchModDamageTypes.theDweller(level), Float.MAX_VALUE);
        }
    }

    private void placeRemains(ServerLevel level, ServerPlayer target, RandomSource rr) {
        double x = target.getX(), y = target.getY(), z = target.getZ();
        boolean placedHead = false;
        double gy = surfaceY(level, x, z, y);
        BlockPos headPos = BlockPos.containing(x, gy, z);
        if (level.getBlockState(headPos).canBeReplaced()
                && level.getBlockState(headPos.below()).isFaceSturdy(level, headPos.below(), net.minecraft.core.Direction.UP)) {
            level.setBlockAndUpdate(headPos, Blocks.PLAYER_HEAD.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.SkullBlock.ROTATION, rr.nextInt(16)));
            if (level.getBlockEntity(headPos) instanceof net.minecraft.world.level.block.entity.SkullBlockEntity sbe) {
                sbe.setOwner(new ResolvableProfile(target.getGameProfile()));
            }
            placedHead = true;
        }
        boolean placedRedstone = false;
        for (int i = 0; i < 5; i++) {
            double ox = x + (rr.nextDouble() - 0.5) * 3.0;
            double oz = z + (rr.nextDouble() - 0.5) * 3.0;
            double oy = surfaceY(level, ox, oz, y);
            BlockPos rp = BlockPos.containing(ox, oy, oz);
            if (level.getBlockState(rp).canBeReplaced()
                    && level.getBlockState(rp.below()).isFaceSturdy(level, rp.below(), net.minecraft.core.Direction.UP)) {
                level.setBlockAndUpdate(rp, Blocks.REDSTONE_WIRE.defaultBlockState());
                placedRedstone = true;
            }
        }
        if (!placedHead) {
            ItemStack head = new ItemStack(Items.PLAYER_HEAD);
            head.set(DataComponents.PROFILE, new ResolvableProfile(target.getGameProfile()));
            spawnScattered(level, x, y, z, head, rr);
        }
        if (!placedRedstone) {
            spawnScattered(level, x, y, z, new ItemStack(Items.REDSTONE, 3 + rr.nextInt(5)), rr);
        }
    }

    static void spawnScattered(ServerLevel level, double x, double y, double z, ItemStack stack, RandomSource r) {
        ItemEntity e = new ItemEntity(level, x, y + 0.5, z, stack);
        e.setDeltaMovement((r.nextDouble() - 0.5) * 0.5, 0.25 + r.nextDouble() * 0.35, (r.nextDouble() - 0.5) * 0.5);
        e.setYRot(r.nextFloat() * 360.0F);
        level.addFreshEntity(e);
    }

    // manifestation spots

    Vec3 pickManifestSpot(ServerPlayer target, ServerLevel level, State state) {
        int tier = tier(state.anger);
        if (target.isSleeping() && tier >= 1) {
            return bedsideSpot(target);
        }
        double frac = dreadFrac(state);
        double dist = manifestDistance(target, state);
        // counterplay: lit up, it keeps its distance
        if (inBrightLight(target)) {
            dist = Math.max(dist, Config.DWELLER_LIGHT_LURK_DISTANCE.get() + 3.0);
        }
        // low dread: it wants to be seen, a distant figure in plain view
        double inViewChance = Mth.lerp((float) frac, 0.8F, 0.15F);
        if (target.getRandom().nextDouble() < inViewChance) {
            Vec3 v = visibleInViewSpot(target, level, dist);
            if (v != null) {
                return v;
            }
        }
        int roll = target.getRandom().nextInt(100);
        if (tier >= 2 && roll < 45) {
            return inViewSpot(target, dist);
        }
        if (tier >= 1 && roll < 62) {
            Vec3 win = windowWatchSpot(target, level, dist);
            if (win != null) {
                return win;
            }
        }
        if (roll < 82) {
            return peripheralSpot(target, dist);
        }
        return behindSpot(target, dist);
    }

    @Nullable
    static Vec3 visibleInViewSpot(ServerPlayer target, ServerLevel level, double dist) {
        for (int i = 0; i < 8; i++) {
            Vec3 s = inViewSpot(target, dist);
            if (clearLineOfSight(level, target.getEyePosition(), s.add(0, 1.6, 0))) {
                return s;
            }
        }
        return null;
    }

    static Vec3 inViewSpot(ServerPlayer target, double dist) {
        Vec3 look = target.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z).normalize();
        double rot = (target.getRandom().nextDouble() * 2 - 1) * 0.35;
        return groundSnap(target, target.position().add(rotateY(flat, rot).scale(dist)));
    }

    static Vec3 peripheralSpot(ServerPlayer target, double dist) {
        Vec3 look = target.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z).normalize();
        RandomSource r = target.getRandom();
        double side = r.nextBoolean() ? 1 : -1;
        double rot = side * (1.05 + r.nextDouble() * 0.5);
        return groundSnap(target, target.position().add(rotateY(flat, rot).scale(dist)));
    }

    static Vec3 behindSpot(ServerPlayer target, double dist) {
        return groundSnap(target, target.position().add(directionBehind(target).scale(dist)));
    }

    static Vec3 bedsideSpot(ServerPlayer target) {
        RandomSource random = target.getRandom();
        double angle = random.nextDouble() * Math.PI * 2;
        return groundSnap(target, target.position().add(Math.cos(angle) * 1.4, 0, Math.sin(angle) * 1.4));
    }

    /** a couple of blocks past the foot end, facing you */
    static Vec3 bedFootSpot(ServerPlayer target, ServerLevel level) {
        BlockPos bed = target.getSleepingPos().orElse(target.blockPosition());
        BlockState st = level.getBlockState(bed);
        if (st.getBlock() instanceof BedBlock && st.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            Direction facing = st.getValue(BlockStateProperties.HORIZONTAL_FACING);  // points foot -> head
            BlockPos foot = st.getValue(BedBlock.PART) == BedPart.HEAD ? bed.relative(facing.getOpposite()) : bed;
            Direction away = facing.getOpposite();
            Vec3 spot = Vec3.atBottomCenterOf(foot).add(away.getStepX() * 1.7, 0, away.getStepZ() * 1.7);
            return groundSnap(target, spot);
        }
        return bedsideSpot(target);
    }

    @Nullable
    static Vec3 windowWatchSpot(ServerPlayer target, ServerLevel level, double dist) {
        BlockPos origin = target.blockPosition();
        RandomSource r = target.getRandom();
        List<BlockPos> glass = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-6, -2, -6), origin.offset(6, 3, 6))) {
            if (isGlass(level.getBlockState(p))) {
                glass.add(p.immutable());
            }
        }
        if (glass.isEmpty()) {
            return null;
        }
        java.util.Collections.shuffle(glass, new java.util.Random(r.nextLong()));
        for (BlockPos g : glass) {
            Vec3 gc = Vec3.atCenterOf(g);
            Vec3 dir = new Vec3(gc.x - target.getX(), 0, gc.z - target.getZ());
            if (dir.horizontalDistanceSqr() < 0.25) {
                continue;  // glass right on top of you, no far side
            }
            dir = dir.normalize();
            // pressed against the outside of the pane
            Vec3 spot = groundSnap(target, new Vec3(gc.x + dir.x * 1.05, g.getY(), gc.z + dir.z * 1.05));
            // the glass has to actually be between you and it
            if (!clearLineOfSight(level, target.getEyePosition(), spot.add(0, 1.4, 0))) {
                return spot;
            }
        }
        return null;
    }

    static boolean isGlass(BlockState st) {
        if (st.is(BlockTags.IMPERMEABLE)) {
            return true;
        }
        Block b = st.getBlock();
        return b == Blocks.GLASS_PANE || b instanceof net.minecraft.world.level.block.StainedGlassPaneBlock;
    }

    @Nullable
    static Vec3 hiddenSpot(ServerPlayer target, ServerLevel level, double dist) {
        for (int i = 0; i < 6; i++) {
            Vec3 spot = peripheralSpot(target, dist);
            if (!clearLineOfSight(level, target.getEyePosition(), spot.add(0, 1.6, 0))) {
                return spot;
            }
        }
        return null;
    }

    // entity plumbing

    void ensureEntity(ServerPlayer target, State state) {
        if (state.entity == null || !state.entity.isAlive()) {
            ServerLevel level = target.serverLevel();
            SpaghettiManEntity dweller = WitchModEntities.SPAGHETTI_MAN.get().create(level);
            if (dweller == null) {
                return;
            }
            dweller.setVictim(target.getUUID());
            Vec3 spot = behindSpot(target, Config.DWELLER_FAR_DISTANCE.get());
            dweller.setPos(spot.x, spot.y, spot.z);
            level.addFreshEntity(dweller);
            state.entity = dweller;
        }
        // no duplicates, bin any stray dwellers for this victim
        ServerLevel level = target.serverLevel();
        for (SpaghettiManEntity other : level.getEntitiesOfClass(SpaghettiManEntity.class,
                target.getBoundingBox().inflate(80.0),
                e -> e != state.entity && e.getVictim().map(u -> u.equals(target.getUUID())).orElse(false))) {
            other.discard();
        }
    }

    void despawn(State state) {
        if (state.entity != null && state.entity.isAlive()) {
            state.entity.discard();
        }
        state.entity = null;
    }

    static void placeAt(@Nullable SpaghettiManEntity dweller, Vec3 spot, ServerPlayer target, ServerLevel level) {
        if (dweller == null) {
            return;
        }
        dweller.setPos(spot.x, surfaceY(level, spot.x, spot.z, target.getY()), spot.z);
        faceVictimBody(dweller, target.position().subtract(dweller.position()));
    }

    static void faceVictimBody(SpaghettiManEntity dweller, Vec3 dir) {
        if (dir.horizontalDistanceSqr() < 1.0E-4) {
            return;
        }
        float yaw = (float) (Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
        dweller.setYRot(yaw);
        dweller.setYBodyRot(yaw);
        dweller.setYHeadRot(yaw);
    }

    static void faceVictimHead(SpaghettiManEntity dweller, ServerPlayer target) {
        Vec3 dir = target.getEyePosition().subtract(dweller.getEyePosition());
        if (dir.horizontalDistanceSqr() < 1.0E-4) {
            return;
        }
        float yaw = (float) (Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
        dweller.setYHeadRot(yaw);
        float pitch = (float) (-(Mth.atan2(dir.y, dir.horizontalDistance()) * (180.0 / Math.PI)));
        dweller.setXRot(Mth.clamp(pitch, -40.0F, 40.0F));
    }

    // observation / geometry / environment

    static boolean isObserving(ServerPlayer target, SpaghettiManEntity dweller, ServerLevel level) {
        Vec3 eye = target.getEyePosition();
        Vec3 to = dweller.position().add(0, dweller.getBbHeight() * 0.7, 0);
        Vec3 dir = to.subtract(eye);
        double len = dir.length();
        if (len < 0.6) {
            return true;
        }
        double dot = target.getLookAngle().dot(dir.scale(1.0 / len));
        return dot >= Config.DWELLER_VIEW_CONE_DOT.get() && clearLineOfSight(level, eye, to);
    }

    static boolean clearLineOfSight(ServerLevel level, Vec3 from, Vec3 to) {
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceTo(from) >= to.distanceTo(from) - 0.6;
    }

    static boolean inBrightLight(ServerPlayer target) {
        return target.serverLevel().getMaxLocalRawBrightness(target.blockPosition()) >= Config.DWELLER_LIGHT_LEVEL.get();
    }

    static boolean isDark(ServerPlayer target) {
        ServerLevel level = target.serverLevel();
        return level.getMaxLocalRawBrightness(target.blockPosition()) <= 7 || !level.isDay();
    }

    static int nearbyPlayers(ServerPlayer target) {
        double r = Config.DWELLER_COMPANY_RADIUS.get();
        return target.serverLevel().getEntitiesOfClass(ServerPlayer.class,
                target.getBoundingBox().inflate(r), p -> p != target && p.isAlive() && !p.isSpectator()).size();
    }

    static Vec3 directionBehind(ServerPlayer target) {
        double yaw = Math.toRadians(target.getYRot());
        Vec3 facing = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 behind = facing.scale(-1);
        double rot = (target.getRandom().nextDouble() * 2 - 1) * 1.1;
        return rotateY(behind, rot);
    }

    static Vec3 rotateY(Vec3 v, double rot) {
        double c = Math.cos(rot), s = Math.sin(rot);
        return new Vec3(v.x * c - v.z * s, 0, v.x * s + v.z * c);
    }

    static Vec3 groundSnap(ServerPlayer target, Vec3 spot) {
        return new Vec3(spot.x, surfaceY(target.serverLevel(), spot.x, spot.z, target.getY()), spot.z);
    }

    /** floor near the player's height, not the world surface */
    static double surfaceY(ServerLevel level, double x, double z, double refY) {
        int ix = Mth.floor(x);
        int iz = Mth.floor(z);
        int top = Mth.floor(refY) + 3;
        int bottom = Mth.floor(refY) - 24;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = top; y >= bottom; y--) {
            pos.set(ix, y, iz);
            BlockState st = level.getBlockState(pos);
            // stands on water so it can haunt you at sea
            if (st.getFluidState().is(FluidTags.WATER)) {
                BlockState above = level.getBlockState(pos.above());
                if (!above.getFluidState().is(FluidTags.WATER) && !above.blocksMotion()) {
                    return y + 1.0;
                }
                continue;
            }
            if (st.blocksMotion() && !level.getBlockState(pos.above()).blocksMotion()) {
                return y + 1.0;
            }
        }
        return refY;
    }

    static void setFlicker(ServerPlayer target, int ticks) {
        target.setData(WitchModAttachments.DWELLER_FLICKER, target.serverLevel().getGameTime() + ticks);
    }

    // tier / timing

    static int tier(double anger) {
        if (anger >= Config.DWELLER_TIER3_THRESHOLD.get()) return 3;
        if (anger >= Config.DWELLER_TIER2_THRESHOLD.get()) return 2;
        if (anger >= Config.DWELLER_TIER1_THRESHOLD.get()) return 1;
        return 0;
    }

    /** a smooth slide from far to close as dread climbs */
    static double manifestDistance(ServerPlayer target, State state) {
        double frac = Mth.clamp((float) (state.anger / Config.DWELLER_ANGER_MAX.get()), 0.0F, 1.0F);
        double far = Config.DWELLER_FAR_DISTANCE.get();
        double near = Config.DWELLER_INSPECT_DISTANCE.get();
        double dist = far + (near - far) * frac;
        double jitter = 0.85 + target.getRandom().nextDouble() * 0.3;
        return Math.max(near, dist * jitter);
    }

    static double dreadFrac(State state) {
        return Mth.clamp((float) (state.anger / Config.DWELLER_ANGER_MAX.get()), 0.0F, 1.0F);
    }

    static int dormantDuration(ServerPlayer target, double dreadFrac) {
        int min = Config.DWELLER_DORMANT_MIN_TICKS.get();
        int max = Config.DWELLER_DORMANT_MAX_TICKS.get();
        double f = Mth.clamp((float) dreadFrac, 0.0F, 1.0F);
        // downtime stays substantial always, encounters are never constant
        int hi = (int) Mth.lerp(f, max, min + (max - min) * 0.45);
        int lo = min + (int) ((hi - min) * 0.25);
        return lo + target.getRandom().nextInt(Math.max(1, hi - lo));
    }

    static int manifestLifespan(ServerPlayer target, int tier) {
        int min = Config.DWELLER_MANIFEST_MIN_TICKS.get();
        int max = Config.DWELLER_MANIFEST_MAX_TICKS.get();
        double scale = 1.0 + 0.9 * tier;
        int lo = (int) (min * scale);
        int hi = (int) (max * scale);
        return lo + target.getRandom().nextInt(Math.max(1, hi - lo));
    }

    static int ambientGap(ServerPlayer target) {
        int min = Config.DWELLER_AMBIENT_MIN_TICKS.get();
        int max = Config.DWELLER_AMBIENT_MAX_TICKS.get();
        return min + target.getRandom().nextInt(Math.max(1, max - min));
    }

    static int eventGap(ServerPlayer target, int tier) {
        int min = Config.DWELLER_EVENT_INTERVAL_MIN_TICKS.get();
        int max = Config.DWELLER_EVENT_INTERVAL_MAX_TICKS.get();
        double scale = 1.0 - 0.22 * tier;
        return (int) Math.max(20, (min + target.getRandom().nextInt(Math.max(1, max - min))) * scale);
    }

    static int hallucinationGap(ServerPlayer target, int tier) {
        int min = Config.DWELLER_HALLUCINATION_MIN_TICKS.get();
        int max = Config.DWELLER_HALLUCINATION_MAX_TICKS.get();
        // rare and impactful, rarest early on
        double mult = switch (tier) {
            case 0 -> 2.2;
            case 1 -> 1.4;
            case 2 -> 1.0;
            default -> 0.7;
        };
        return (int) Math.max(40, (min + target.getRandom().nextInt(Math.max(1, max - min))) * mult);
    }

    // victim only feedback

    static void playToVictim(ServerPlayer target, SoundEvent sound, float volume, float pitch) {
        playToVictimAt(target, sound, target.getX(), target.getY(), target.getZ(), volume, pitch);
    }

    static void playToVictimAt(ServerPlayer target, SoundEvent sound, double x, double y, double z, float volume, float pitch) {
        Holder<SoundEvent> holder = Holder.direct(sound);
        target.connection.send(new ClientboundSoundPacket(holder, SoundSource.HOSTILE,
                x, y, z, volume, pitch, target.getRandom().nextLong()));
    }

    static void particleToVictim(ServerPlayer target, ParticleOptions particle, double x, double y, double z,
                                         int count, double dx, double dy, double dz, double speed) {
        target.connection.send(new ClientboundLevelParticlesPacket(particle, true, x, y, z,
                (float) dx, (float) dy, (float) dz, (float) speed, count));
    }

    @Override
    public int hookPriority() {
        return 60;
    }

    /** death doesnt end it, just knocks dread down a tier (two mid-hunt) */
    @Override
    public void onDeath(ServerPlayer self, LivingDeathEvent event) {
        onVictimDeath(self);
    }

    @Override
    public void onAttack(ServerPlayer self, Entity target, AttackEntityEvent event) {
        if (onDwellerAttacked(self, target)) {
            event.setCanceled(true);
        }
    }
}
