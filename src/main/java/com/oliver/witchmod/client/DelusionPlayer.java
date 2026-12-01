package com.oliver.witchmod.client;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.mojang.authlib.GameProfile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;

/**
 * one fake player. a remoteplayer that only exists in this client's level, wearing a real player's skin and name
 * (vanilla gives us both for free). it wanders, mines, dances, twerks, whatever real players do, and stares back if you
 * watch it too long
 */
public final class DelusionPlayer extends RemotePlayer {
    /** fake ids come from the top of the int range down, well clear of real ones */
    private static final AtomicInteger FAKE_IDS = new AtomicInteger(Integer.MAX_VALUE - 1);

    /** fractions of holding w, actual speed is the attribute */
    private static final float FULL_THROTTLE = 1.0F;
    private static final float SNEAK_THROTTLE = 0.3F;       // vanilla's slow movement factor
    private static final float FLY_THROTTLE = 0.6F;

    private static final int JUMP_COOLDOWN_TICKS = 10;      // vanilla's nojumpdelay, it's private
    private static final int STUCK_WINDOW_TICKS = 12;
    private static final double STUCK_MIN_TRAVEL = 0.6;

    private static final float BODY_YAW_LIMIT = 50.0F;
    private static final float BODY_TURN_RATE = 9.0F;
    private static final float LOOK_TURN_RATE = 12.0F;

    /** realisation is never rolled, it's earned by watching */
    private enum State {
        IDLE, WANDERING, SPRINTING, SNEAKING, MINING, PUNCHING, WAVING,
        JUMPING, DANCING, TWERKING, SPINNING, FLYING, TELEPORTING, OBSERVING, REALISATION
    }

    /** weighted so the boring ones sell it */
    private static final State[] ROLLABLE = {
            State.WANDERING, State.WANDERING, State.WANDERING,
            State.IDLE, State.IDLE,
            State.SPRINTING, State.SPRINTING,
            State.MINING, State.MINING,
            State.SNEAKING,
            State.PUNCHING,
            State.JUMPING,
            State.TELEPORTING,
            State.WAVING,
            State.DANCING,
            State.TWERKING,
            State.SPINNING,
            State.FLYING,
            State.OBSERVING, State.OBSERVING,
    };

    private final PlayerInfo mirrored;
    private final RandomSource rng;

    private State state = State.IDLE;
    private int stateTicks;
    private int stateDuration = 40;
    private int lifeTicks;

    /** builds while watched, decays when you look away */
    private double seenScore;
    private int realisationRollCooldown;

    private float lookYaw;
    private float lookPitch;
    private float wishYaw;
    private float wishPitch;

    private float headingYaw;
    private float throttle;
    private boolean wishSprint;
    private boolean wishJump;
    private int flyClimb;

    private int jumpCooldown;
    private int stuckTicks;
    private Vec3 stuckAnchor = Vec3.ZERO;
    private int lastAnimatedTick = -1;

    // real players dont hold w in a straight line for 20 seconds
    private int pauseTicks;
    private int burstTicks;

    private BlockPos miningPos;
    private int miningStage;

    private int realisePhase;
    private boolean charging;

    public DelusionPlayer(ClientLevel level, PlayerInfo mirrored, long seed) {
        super(level, new GameProfile(UUID.randomUUID(), mirrored.getProfile().getName()));
        this.mirrored = mirrored;
        this.rng = RandomSource.create(seed);
        setId(FAKE_IDS.getAndDecrement());
        // remoteplayer turns physics off since packets move real ones, we need it back on
        this.noPhysics = false;
        setInvulnerable(true);
        // skin layers are normally synced and default to 0 (bald), so set them all
        getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, (byte) 0x7F);
    }

    /** wears their skin, so their slim/wide body type too */
    @Override
    public PlayerSkin getSkin() {
        return mirrored.getSkin();
    }

    /**
     * never let vanilla's crosshair pick one, attacking it would send the server an interact for an entity that doesnt
     * exist
     */
    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    /** they'd shove the real player and the server would correct it */
    @Override
    protected void pushEntities() {
    }

    /** required or they dont move at all, travel skips non-controlled entities */
    @Override
    public boolean isControlledByLocalInstance() {
        return true;
    }

    /** guarded to once per tick or the limbs swing at double speed */
    @Override
    public void calculateEntityAnimation(boolean includeHeight) {
        if (lastAnimatedTick == tickCount) {
            return;
        }
        lastAnimatedTick = tickCount;
        super.calculateEntityAnimation(includeHeight);
    }

    /** always solid, the copied player's gamemode doesnt matter */
    @Override
    public boolean isSpectator() {
        return false;
    }

    @Override
    public boolean isCreative() {
        return false;
    }

    /** pins it in a dead still stare (the dweller mimic uses this) */
    private boolean stalkerStare;

    public void setStalkerStare(boolean v) {
        this.stalkerStare = v;
    }

    @Override
    public void tick() {
        LocalPlayer victim = Minecraft.getInstance().player;
        if (victim == null) {
            return;
        }
        lifeTicks++;

        if (stalkerStare) {
            // stand still and keep facing the victim, unblinking, wrong
            throttle = 0.0F;
            wishSprint = false;
            wishJump = false;
            flyClimb = 0;
            Vec3 to = victim.getEyePosition().subtract(getEyePosition());
            if (to.horizontalDistanceSqr() > 1.0E-4) {
                this.wishYaw = (float) (Mth.atan2(to.z, to.x) * (180.0 / Math.PI)) - 90.0F;
            }
            this.wishPitch = (float) Mth.clamp(-(Mth.atan2(to.y, to.horizontalDistance()) * (180.0 / Math.PI)), -30.0, 30.0);
            applyRotation();
            applyInputs();
            super.tick();
            return;
        }

        stateTicks++;

        throttle = 0.0F;
        wishSprint = false;
        wishJump = false;
        flyClimb = 0;

        if (state != State.REALISATION && stateTicks >= stateDuration) {
            pickState();
        }
        runState(victim);
        climbObstacles();
        applyRotation();
        applyInputs();

        super.tick();

        checkStuck();
    }

    /** vanilla movement minus the bits that only make sense for a real remote player */
    @Override
    public void aiStep() {
        this.oBob = this.bob;
        this.updateSwingTime();

        if (jumpCooldown > 0) {
            jumpCooldown--;
        }
        if (this.jumping && this.onGround() && jumpCooldown == 0) {
            this.jumpFromGround();
            jumpCooldown = JUMP_COOLDOWN_TICKS;
        }
        // flight gets its lift the same way localplayer does
        if (getAbilities().flying && flyClimb != 0) {
            setDeltaMovement(getDeltaMovement().add(0.0, flyClimb * getAbilities().getFlyingSpeed() * 3.0, 0.0));
        }

        this.setSpeed((float) this.getAttributeValue(Attributes.MOVEMENT_SPEED));
        this.travel(new Vec3(this.xxa, this.yya, this.zza));

        float ground = this.onGround() && !this.isDeadOrDying()
                ? (float) Math.min(0.1, this.getDeltaMovement().horizontalDistance())
                : 0.0F;
        this.bob = this.bob + (ground - this.bob) * 0.4F;
    }

    private void applyInputs() {
        setSprinting(wishSprint);
        setJumping(wishJump);

        if (throttle <= 0.001F) {
            this.xxa = 0.0F;
            this.zza = 0.0F;
            return;
        }
        double offset = Math.toRadians(Mth.wrapDegrees(headingYaw - getYRot()));
        this.zza = (float) (Math.cos(offset) * throttle);
        this.xxa = (float) (-Math.sin(offset) * throttle);
    }

    /** vanilla step-up only clears half a block so it jumps over the rest */
    private void climbObstacles() {
        if (throttle <= 0.001F || getAbilities().flying || !onGround()) {
            return;
        }
        if (this.horizontalCollision || blockedAhead()) {
            wishJump = true;
        }
    }

    private boolean blockedAhead() {
        double rad = Math.toRadians(headingYaw);
        double ahead = 0.7;
        double x = getX() - Math.sin(rad) * ahead;
        double z = getZ() + Math.cos(rad) * ahead;

        BlockPos feet = BlockPos.containing(x, getY() + 0.1, z);
        BlockPos head = feet.above();
        BlockPos clearance = feet.above(2);
        return !isPassable(feet) && isPassable(head) && isPassable(clearance);
    }

    private boolean isPassable(BlockPos pos) {
        return level().getBlockState(pos).getCollisionShape(level(), pos).isEmpty();
    }

    /** last resort: if it's still stuck after all that, teleport it a bit */
    private void checkStuck() {
        if (throttle <= 0.001F || getAbilities().flying) {
            stuckTicks = 0;
            stuckAnchor = position();
            return;
        }
        stuckTicks++;
        if (stuckTicks < STUCK_WINDOW_TICKS) {
            return;
        }
        double covered = position().subtract(stuckAnchor).horizontalDistance();
        stuckTicks = 0;
        stuckAnchor = position();
        if (covered < STUCK_MIN_TRAVEL) {
            headingYaw += 90.0F + rng.nextFloat() * 180.0F;
            wishYaw = headingYaw;
        }
    }

    private void pickState() {
        enter(ROLLABLE[rng.nextInt(ROLLABLE.length)]);
    }

    private void enter(State next) {
        clearMining();
        setShiftKeyDown(false);
        setPose(Pose.STANDING);
        getAbilities().flying = false;
        stuckTicks = 0;
        stuckAnchor = position();
        pauseTicks = 0;
        burstTicks = 0;

        state = next;
        stateTicks = 0;
        int base = Config.DELUSIONS_STATE_SWAP_INTERVAL.get();
        stateDuration = switch (next) {
            case TELEPORTING -> 20 + rng.nextInt(40);
            case WAVING -> 30 + rng.nextInt(40);
            case SPINNING -> 30 + rng.nextInt(50);
            case OBSERVING -> 140 + rng.nextInt(180);
            case REALISATION -> Integer.MAX_VALUE;
            default -> base / 2 + rng.nextInt(base);
        };

        if (next == State.WANDERING || next == State.SPRINTING || next == State.SNEAKING) {
            headingYaw = rng.nextFloat() * 360.0F;
            wishYaw = headingYaw;
        }
        if (next == State.FLYING) {
            getAbilities().flying = true;
        }
        if (next == State.REALISATION) {
            realisePhase = 0;
            charging = rng.nextInt(100) < Config.DELUSIONS_CHARGE_CHANCE.get();
        }
    }

    private void runState(LocalPlayer victim) {
        switch (state) {
            case IDLE -> tickIdle();
            case WANDERING -> tickWalk(false);
            case SPRINTING -> tickWalk(true);
            case SNEAKING -> tickSneak();
            case MINING -> tickMining();
            case PUNCHING -> tickPunching(victim);
            case WAVING -> tickWaving(victim);
            case JUMPING -> tickJumping();
            case DANCING -> tickDancing();
            case TWERKING -> tickTwerking(victim);
            case SPINNING -> tickSpinning();
            case FLYING -> tickFlying();
            case TELEPORTING -> tickTeleporting();
            case OBSERVING -> tickObserving(victim);
            case REALISATION -> tickRealisation(victim);
        }
    }

    private void tickIdle() {
        if (stateTicks % (20 + rng.nextInt(40)) == 0) {
            wishYaw = lookYaw + (rng.nextFloat() - 0.5F) * 120.0F;
            wishPitch = (rng.nextFloat() - 0.5F) * 40.0F;
        }
    }

    private void tickWalk(boolean sprint) {
        if (pauseTicks > 0) {
            pauseTicks--;
            wishPitch = (float) Math.sin(stateTicks / 9.0) * 14.0F;
            return;
        }
        if (rng.nextInt(150) == 0) {
            pauseTicks = 6 + rng.nextInt(22);
            return;
        }

        throttle = FULL_THROTTLE;
        if (burstTicks > 0) {
            burstTicks--;
            wishSprint = true;
        } else {
            wishSprint = sprint;
            if (!sprint && rng.nextInt(220) == 0) {
                burstTicks = 20 + rng.nextInt(45);
            }
        }
        if (rng.nextInt(280) == 0) {
            wishJump = true;
        }

        if (stateTicks % (wishSprint ? 60 : 40) == 0) {
            headingYaw += (rng.nextFloat() - 0.5F) * (wishSprint ? 40.0F : 80.0F);
        }
        wishYaw = headingYaw + (float) Math.sin(stateTicks / 22.0) * 12.0F;
        wishPitch = (float) Math.sin(stateTicks / 31.0) * 6.0F;
        footsteps(wishSprint ? 6 : 9);
        if (wishSprint) {
            sprintDust();
        }
    }

    private void tickSneak() {
        setShiftKeyDown(true);
        setPose(Pose.CROUCHING);
        throttle = SNEAK_THROTTLE;
        if (stateTicks % 50 == 0) {
            headingYaw += (rng.nextFloat() - 0.5F) * 70.0F;
        }
        wishYaw = headingYaw;
        footsteps(14);
    }

    private void tickMining() {
        if (miningPos == null) {
            miningPos = findMinableBlock();
            if (miningPos == null) {
                enter(State.WANDERING);
                return;
            }
            miningStage = 0;
        }
        BlockState mined = level().getBlockState(miningPos);
        if (mined.isAir()) {
            clearMining();
            return;
        }
        faceBlock(miningPos);

        if (stateTicks % 5 == 0) {
            swing(InteractionHand.MAIN_HAND);
            playAt(mined.getSoundType(level(), miningPos, this).getHitSound(), 0.25F, 0.5F);
        }
        if (stateTicks % 8 == 0) {
            miningStage++;
            if (miningStage > 9) {
                playAt(mined.getSoundType(level(), miningPos, this).getBreakSound(), 0.8F, 0.9F);
                breakParticles(miningPos, mined);
                clearMining();
                return;
            }
            Minecraft.getInstance().levelRenderer.destroyBlockProgress(getId(), miningPos, miningStage);
        }
    }

    private void tickPunching(LocalPlayer victim) {
        if (stateTicks % 40 < 20 && distanceToSqr(victim) < 400.0) {
            faceEntity(victim);
        } else if (stateTicks % 30 == 0) {
            wishYaw = lookYaw + (rng.nextFloat() - 0.5F) * 90.0F;
        }
        if (stateTicks % 12 == 0) {
            swing(InteractionHand.MAIN_HAND);
            playAt(SoundEvents.PLAYER_ATTACK_NODAMAGE, 0.6F, 0.95F + rng.nextFloat() * 0.1F);
        }
    }

    /** there's no wave animation, this is how players wave */
    private void tickWaving(LocalPlayer victim) {
        faceEntity(victim);
        if (stateTicks % 4 == 0) {
            swing(InteractionHand.MAIN_HAND);
        }
    }

    private void tickJumping() {
        wishJump = true;
        if (stateTicks % 30 == 0) {
            wishYaw = lookYaw + (rng.nextFloat() - 0.5F) * 60.0F;
        }
    }

    private void tickDancing() {
        headingYaw = lookYaw + ((stateTicks / 6) % 2 == 0 ? 90.0F : -90.0F);
        throttle = FULL_THROTTLE;
        if (stateTicks % 14 == 0) {
            wishJump = true;
        }
        if (stateTicks % 8 == 0) {
            wishYaw = lookYaw + (rng.nextFloat() - 0.5F) * 40.0F;
        }
        if (stateTicks % 10 == 0) {
            swing(InteractionHand.MAIN_HAND);
        }
    }

    /** authenticity demanded it */
    private void tickTwerking(LocalPlayer victim) {
        faceEntity(victim);
        boolean down = (stateTicks / 3) % 2 == 0;
        setShiftKeyDown(down);
        setPose(down ? Pose.CROUCHING : Pose.STANDING);
    }

    private void tickSpinning() {
        lookYaw += 24.0F + rng.nextFloat() * 10.0F;
        wishYaw = lookYaw;
        wishPitch = (float) Math.sin(stateTicks / 8.0) * 20.0F;
    }

    private void tickFlying() {
        getAbilities().flying = true;
        throttle = FLY_THROTTLE;

        double desired = groundHeightBelow() + 4.0 + Math.sin(stateTicks / 25.0) * 1.5;
        double error = desired - getY();
        flyClimb = error > 0.4 ? 1 : (error < -0.4 ? -1 : 0);

        if (stateTicks % 45 == 0) {
            headingYaw += (rng.nextFloat() - 0.5F) * 90.0F;
        }
        wishYaw = headingYaw;
    }

    private void tickObserving(LocalPlayer victim) {
        faceEntity(victim);
        double want = Config.DELUSIONS_OBSERVE_DISTANCE.get();
        if (distanceToSqr(victim) > want * want) {
            headingYaw = lookYaw;
            throttle = FULL_THROTTLE;
            footsteps(9);
        }
    }

    private void tickTeleporting() {
        if (stateTicks % 14 != 0) {
            return;
        }
        puff(8);
        playAt(SoundEvents.ENDERMAN_TELEPORT, 0.7F, 1.0F);

        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = rng.nextDouble() * Math.PI * 2.0;
            double dist = 4.0 + rng.nextDouble() * 8.0;
            double nx = getX() + Math.cos(angle) * dist;
            double nz = getZ() + Math.sin(angle) * dist;
            Double ny = standableY(nx, nz, getY());
            if (ny != null) {
                setPos(nx, ny, nz);
                setDeltaMovement(Vec3.ZERO);
                // or it interpolates across the gap and slides there
                setOldPosAndRot();
                stuckAnchor = position();
                break;
            }
        }
        puff(8);
        playAt(SoundEvents.ENDERMAN_TELEPORT, 0.7F, 1.0F);
    }

    /** it knows. turn, stare, then either vanish or come closer */
    private void tickRealisation(LocalPlayer victim) {
        faceEntity(victim);
        switch (realisePhase) {
            case 0 -> {
                if (stateTicks >= 8) {
                    realisePhase = 1;
                    stateTicks = 0;
                    stateDuration = 30 + rng.nextInt(70);
                }
            }
            case 1 -> {
                if (stateTicks >= stateDuration) {
                    realisePhase = 2;
                    stateTicks = 0;
                    stateDuration = charging ? 70 : rng.nextInt(45);
                }
            }
            default -> {
                if (charging) {
                    headingYaw = lookYaw;
                    throttle = FULL_THROTTLE;
                    wishSprint = true;
                    footsteps(5);
                    sprintDust();
                    if (distanceToSqr(victim) < 6.25 || stateTicks >= stateDuration) {
                        DelusionManager.vanish(this, true);
                    }
                } else if (stateTicks >= stateDuration) {
                    DelusionManager.vanish(this, true);
                }
            }
        }
    }

    private void applyRotation() {
        lookYaw = approach(lookYaw, wishYaw, LOOK_TURN_RATE);
        lookPitch = Mth.clamp(approach(lookPitch, wishPitch, LOOK_TURN_RATE), -80.0F, 80.0F);
        setYRot(lookYaw);
        setYHeadRot(lookYaw);
        setXRot(lookPitch);

        if (throttle > 0.001F) {
            this.yBodyRot = approach(this.yBodyRot, headingYaw, BODY_TURN_RATE);
        }
        // the body only follows once the neck runs out of twist
        float twist = Mth.wrapDegrees(lookYaw - this.yBodyRot);
        if (Math.abs(twist) > BODY_YAW_LIMIT) {
            this.yBodyRot += twist - Math.copySign(BODY_YAW_LIMIT, twist);
        }
    }

    private static float approach(float current, float target, float maxStep) {
        return current + Mth.clamp(Mth.wrapDegrees(target - current), -maxStep, maxStep);
    }

    private void faceEntity(Entity entity) {
        faceTowards(entity.getEyePosition());
    }

    private void faceBlock(BlockPos pos) {
        faceTowards(Vec3.atCenterOf(pos));
    }

    private void faceTowards(Vec3 point) {
        Vec3 delta = point.subtract(getEyePosition());
        wishYaw = (float) (Mth.atan2(delta.z, delta.x) * (180.0 / Math.PI)) - 90.0F;
        double flat = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        wishPitch = (float) (-(Mth.atan2(delta.y, flat) * (180.0 / Math.PI)));
    }

    private BlockPos findMinableBlock() {
        BlockPos origin = blockPosition();
        for (int attempt = 0; attempt < 24; attempt++) {
            BlockPos candidate = origin.offset(rng.nextInt(5) - 2, rng.nextInt(3) - 1, rng.nextInt(5) - 2);
            BlockState state = level().getBlockState(candidate);
            if (!state.isAir() && state.getFluidState().isEmpty()
                    && state.getDestroySpeed(level(), candidate) >= 0.0F
                    && !state.getCollisionShape(level(), candidate).isEmpty()) {
                return candidate;
            }
        }
        return null;
    }

    private void clearMining() {
        if (miningPos != null) {
            // outside 0..9 clears it, otherwise the crack sticks around forever
            Minecraft.getInstance().levelRenderer.destroyBlockProgress(getId(), miningPos, -1);
            miningPos = null;
        }
        miningStage = 0;
    }

    void cleanUp() {
        clearMining();
    }

    private double groundHeightBelow() {
        BlockPos pos = blockPosition();
        for (int i = 0; i < 24; i++) {
            BlockPos check = pos.below(i);
            if (!level().getBlockState(check).getCollisionShape(level(), check).isEmpty()) {
                return check.getY() + 1.0;
            }
        }
        return getY();
    }

    private Double standableY(double x, double z, double nearY) {
        BlockPos base = BlockPos.containing(x, nearY, z);
        for (int dy = 3; dy >= -6; dy--) {
            BlockPos floor = base.offset(0, dy, 0);
            BlockPos feet = floor.above();
            if (!level().getBlockState(floor).getCollisionShape(level(), floor).isEmpty()
                    && level().getBlockState(feet).getCollisionShape(level(), feet).isEmpty()
                    && level().getBlockState(feet.above()).getCollisionShape(level(), feet.above()).isEmpty()) {
                return (double) feet.getY();
            }
        }
        return null;
    }

    private void footsteps(int interval) {
        if (!onGround() || stateTicks % interval != 0) {
            return;
        }
        BlockPos below = blockPosition().below();
        BlockState state = level().getBlockState(below);
        if (state.isAir()) {
            return;
        }
        playAt(state.getSoundType(level(), below, this).getStepSound(), 0.15F, 1.0F);
    }

    private void sprintDust() {
        if (!onGround() || stateTicks % 2 != 0) {
            return;
        }
        BlockPos below = blockPosition().below();
        BlockState state = level().getBlockState(below);
        if (state.isAir()) {
            return;
        }
        level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state),
                getX() + (rng.nextDouble() - 0.5) * 0.3, getY() + 0.1, getZ() + (rng.nextDouble() - 0.5) * 0.3,
                -getDeltaMovement().x * 4.0, 1.5, -getDeltaMovement().z * 4.0);
    }

    private void breakParticles(BlockPos pos, BlockState state) {
        for (int i = 0; i < 12; i++) {
            level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state),
                    pos.getX() + rng.nextDouble(), pos.getY() + rng.nextDouble(), pos.getZ() + rng.nextDouble(),
                    (rng.nextDouble() - 0.5) * 0.2, rng.nextDouble() * 0.2, (rng.nextDouble() - 0.5) * 0.2);
        }
    }

    void puff(int count) {
        for (int i = 0; i < count; i++) {
            level().addParticle(ParticleTypes.POOF,
                    getX() + (rng.nextDouble() - 0.5) * 0.6,
                    getY() + rng.nextDouble() * 1.8,
                    getZ() + (rng.nextDouble() - 0.5) * 0.6,
                    (rng.nextDouble() - 0.5) * 0.06, rng.nextDouble() * 0.06, (rng.nextDouble() - 0.5) * 0.06);
            level().addParticle(ParticleTypes.LARGE_SMOKE,
                    getX() + (rng.nextDouble() - 0.5) * 0.5,
                    getY() + rng.nextDouble() * 1.8,
                    getZ() + (rng.nextDouble() - 0.5) * 0.5,
                    0.0, 0.02, 0.0);
        }
    }

    void playAt(SoundEvent sound, float volume, float pitch) {
        level().playLocalSound(getX(), getY(), getZ(), sound, SoundSource.PLAYERS, volume, pitch, false);
    }

    /** builds fast while watched, bleeds away slowly */
    void updateSeen(boolean visible) {
        if (visible) {
            seenScore += 1.0;
        } else {
            seenScore = Math.max(0.0, seenScore - 0.5);
        }
        if (realisationRollCooldown > 0) {
            realisationRollCooldown--;
        }
    }

    boolean shouldRealise() {
        if (state == State.REALISATION || realisationRollCooldown > 0) {
            return false;
        }
        if (seenScore < Config.DELUSIONS_REALISATION_SEEN_TICKS.get()) {
            return false;
        }
        realisationRollCooldown = 20;
        return rng.nextInt(100) < Config.DELUSIONS_REALISATION_CHANCE.get();
    }

    void beginRealisation() {
        enter(State.REALISATION);
    }

    boolean isRealising() {
        return state == State.REALISATION;
    }

    int getLifeTicks() {
        return lifeTicks;
    }
}
