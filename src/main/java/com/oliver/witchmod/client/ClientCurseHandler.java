package com.oliver.witchmod.client;

import java.util.ArrayList;
import java.util.List;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.Window;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import com.oliver.witchmod.ClientConfig;
import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.data.WitchModSounds;
import com.oliver.witchmod.effects.blessings.puppeteer.client.PuppetCamera;

/**
 * the big client-side curse/blessing file. everything that has to happen on your own machine (movement, camera, input,
 * render tricks) lives here, driven off synced flags on the local player. yes it's huge, no it's not getting split
 * today
 */
@EventBusSubscriber(modid = WitchMod.MODID, value = Dist.CLIENT)
public final class ClientCurseHandler {
    private static final double OUTCAST_SOUND_MATCH_RADIUS = 2.0;
    /** reused, this runs every frame during a shake */
    private static final java.util.Random SHAKE_RNG = new java.util.Random();

    private static int nextRenameTick;

    private static int tickCounter;

    // builder: cached reflection into the place/break delay counters
    private static java.lang.reflect.Field rightClickDelayField;
    private static java.lang.reflect.Field destroyDelayField;
    private static boolean builderReflectInit;

    private static int gladiatorLockSlot = -1;
    // gladiator: mirror the server's weapon cooldown onto the client ticker so the attack indicator matches
    private static long gladiatorWeaponReadySeen = Long.MIN_VALUE;
    private static java.lang.reflect.Field clientAttackTickerField;
    private static boolean clientAttackTickerResolved;

    private static void setClientAttackTicker(LocalPlayer player, int ticks) {
        if (!clientAttackTickerResolved) {
            clientAttackTickerResolved = true;
            try {
                clientAttackTickerField = LivingEntity.class.getDeclaredField("attackStrengthTicker");
                clientAttackTickerField.setAccessible(true);
            } catch (ReflectiveOperationException | RuntimeException e) {
                clientAttackTickerField = null;
            }
        }
        if (clientAttackTickerField != null) {
            try {
                clientAttackTickerField.setInt(player, ticks);
            } catch (ReflectiveOperationException ignored) {
            }
        }
    }

    /** prop hunt: undo vanilla's 2px sneak offset so the block doesnt sink */
    private static final double PROPHUNT_CROUCH_LIFT = 0.125;

    private static int spiderWallJumpCooldown;
    private static boolean spiderJumpWasDown;
    private static boolean spiderAttached;

    private static boolean spiderNearWall(LocalPlayer player) {
        return !player.level().noCollision(player, player.getBoundingBox().inflate(0.12, 0.0, 0.12));
    }

    private static boolean ninjaCanDoubleJump = true;
    private static boolean ninjaJumpWasDown;
    private static boolean ninjaWasSwinging;
    private static boolean ninjaJumpArmed;  // has to release jump mid-air before the double jump arms

    /** ninja: double jump, swing whoosh, smoke. client authoritative movement */
    private static void tickNinja(Minecraft mc, LocalPlayer player) {
        boolean active = player.getData(WitchModAttachments.NINJA_ACTIVE) >= 0;
        boolean jumpDown = mc.options.keyJump.isDown();
        boolean jumpPressed = jumpDown && !ninjaJumpWasDown;
        ninjaJumpWasDown = jumpDown;
        if (!active) {
            ninjaWasSwinging = player.swinging;
            return;
        }
        if (player.onGround() || player.onClimbable() || player.isInWater()) {
            ninjaCanDoubleJump = true;
            ninjaJumpArmed = false;
        } else if (!jumpDown) {
            ninjaJumpArmed = true;
        }
        if (jumpPressed && ninjaJumpArmed && !player.onGround() && !player.onClimbable() && !player.isInWater()
                && !player.getAbilities().flying && ninjaCanDoubleJump) {
            Vec3 v = player.getDeltaMovement();
            player.setDeltaMovement(v.x, Config.NINJA_DOUBLE_JUMP_POWER.get(), v.z);
            player.hurtMarked = true;
            player.fallDistance = 0;
            ninjaCanDoubleJump = false;
            ninjaDoubleJumpFx(player);
        }
        if (player.swinging && !ninjaWasSwinging) {
            player.level().playLocalSound(player.getX(), player.getY(), player.getZ(),
                    WitchModSounds.GLADIATOR_WHIFF.get(), SoundSource.PLAYERS, 0.6F, Config.NINJA_SWING_PITCH.get().floatValue(), false);
        }
        ninjaWasSwinging = player.swinging;
        if (player.isSprinting() && tickCounter % 3 == 0) {
            player.level().addParticle(ParticleTypes.SMOKE, player.getX(), player.getY() + 0.15, player.getZ(), 0, 0.01, 0);
        }
    }

    private static void ninjaDoubleJumpFx(LocalPlayer player) {
        for (int i = 0; i < 22; i++) {
            double a = i / 22.0 * Math.PI * 2.0;
            player.level().addParticle(ParticleTypes.CLOUD,
                    player.getX() + Math.cos(a) * 0.7, player.getY() + 0.1, player.getZ() + Math.sin(a) * 0.7,
                    Math.cos(a) * 0.14, 0.03, Math.sin(a) * 0.14);
        }
        player.level().addParticle(ParticleTypes.POOF, player.getX(), player.getY() + 0.3, player.getZ(), 0, 0.1, 0);
        player.level().playLocalSound(player.getX(), player.getY(), player.getZ(),
                WitchModSounds.GLADIATOR_WHIFF.get(), SoundSource.PLAYERS, 0.8F, 0.85F, false);
    }

    @SubscribeEvent
    static void onPropHuntRender(RenderPlayerEvent.Pre event) {
        int id = event.getEntity().getData(WitchModAttachments.PROPHUNT_BLOCK);
        if (id < 0) {
            return;
        }
        event.setCanceled(true);
        BlockState state = Block.stateById(id);
        var player = event.getEntity();
        float pt = event.getPartialTick();
        double px = Mth.lerp(pt, player.xOld, player.getX());
        double py = Mth.lerp(pt, player.yOld, player.getY());
        double pz = Mth.lerp(pt, player.zOld, player.getZ());

        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        long anchor = player.getData(WitchModAttachments.PROPHUNT_ANCHOR);
        if (anchor != Long.MIN_VALUE) {
            // anchored: render at the exact cell the server pinned
            BlockPos bp = BlockPos.of(anchor);
            pose.translate(bp.getX() - px, bp.getY() - py + PROPHUNT_CROUCH_LIFT, bp.getZ() - pz);
        } else {
            pose.translate(-0.5, 0.0, -0.5);
        }
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, pose, event.getMultiBufferSource(),
                event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    /** spider: climb walls you push into, cling while crouching, wall jump off */
    private static void tickSpider(Minecraft mc, LocalPlayer player) {
        if (spiderWallJumpCooldown > 0) {
            spiderWallJumpCooldown--;
        }
        boolean jumpDown = mc.options.keyJump.isDown();
        boolean jumpPressed = jumpDown && !spiderJumpWasDown;
        spiderJumpWasDown = jumpDown;

        if ((player.getData(WitchModAttachments.SPIDER_ACTIVE) < 0 && !PuppetCamera.isSpiderPuppet(player))
                || player.onGround() || player.isInWater() || player.getAbilities().flying
                || !spiderNearWall(player)) {
            spiderAttached = false;
            return;
        }
        Vec3 v = player.getDeltaMovement();

        // wall jump only once attached so running into a wall cant fling you
        if (jumpPressed && spiderAttached && spiderWallJumpCooldown <= 0) {
            Vec3 look = player.getLookAngle();
            Vec3 flat = new Vec3(look.x, 0, look.z);
            if (flat.lengthSqr() > 1.0e-4) {
                flat = flat.normalize().scale(Config.SPIDER_WALL_JUMP_AWAY.get());
            }
            player.setDeltaMovement(flat.x, Config.SPIDER_WALL_JUMP_UP.get(), flat.z);
            player.hurtMarked = true;
            player.fallDistance = 0;
            spiderAttached = false;
            spiderWallJumpCooldown = Config.SPIDER_WALL_JUMP_COOLDOWN.get();
            player.level().playLocalSound(player.getX(), player.getY(), player.getZ(),
                    net.minecraft.sounds.SoundEvents.SPIDER_STEP, net.minecraft.sounds.SoundSource.PLAYERS, 0.5F, 1.4F, false);
            return;
        }

        if (mc.options.keyUp.isDown()) {
            player.setDeltaMovement(v.x, Config.SPIDER_CLIMB_SPEED.get(), v.z);
            player.fallDistance = 0;
            spiderAttached = true;
        } else if (player.isShiftKeyDown()) {
            player.setDeltaMovement(v.x, 0.0, v.z);
            player.fallDistance = 0;
            spiderAttached = true;
        }
    }

    private static boolean gladiatorLocked(LocalPlayer player) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && player.getData(WitchModAttachments.GLADIATOR_LOCK_END) > mc.level.getGameTime();
    }

    @SubscribeEvent
    static void onGladiatorInputLock(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && gladiatorLocked(player) && (event.isAttack() || event.isUseItem() || event.isPickBlock())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onGladiatorLockPre(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !gladiatorLocked(mc.player)) {
            return;
        }
        while (mc.options.keySwapOffhand.consumeClick()) {
        }
        while (mc.options.keyDrop.consumeClick()) {
        }
    }
    private static boolean screensaverSeen;

    private static boolean minorSeen;
    private static boolean minorWasFullscreen;
    private static boolean wasInLiquid;
    private static float loadingLockedYaw;
    private static float loadingLockedPitch;

    // pacing camera. it always rides the victim so it never becomes a mob
    private static boolean pacingCamActive;
    private static CameraType savedCameraType;
    private static Entity pacingFocus;
    private static Entity[] shotEntity = new Entity[0];
    private static boolean[] shotFront = new boolean[0];
    private static float[] shotYaw = new float[0];         // nan = let vanilla frame it
    private static float[] shotPitch = new float[0];
    private static float[] shotRoll = new float[0];
    private static int currentShot = -1;
    private static int pacingTotalTicks = 1;
    private static SoundInstance pacingTheme;

    // cutaway gag camera, an overhead standstill from the watcher's eyes
    private static boolean cutawayCamActive;
    private static CameraType cutawaySavedCamera;
    private static float cutawayLockedYaw;
    private static float cutawayLockedPitch;
    private static SoundInstance cutawayLoopSound;
    private static DwellerBreathingSound dwellerBreathing;
    private static int cutawayLoopId = -1;
    private static long cutawayStartTick;
    private static String cutawayTitle = "";
    private static String cutawayVictimName = "";

    private ClientCurseHandler() {}

    @SubscribeEvent
    static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        // loading screen, pacing and cutaway all kill every interaction key
        LocalPlayer cutawayCheck = Minecraft.getInstance().player;
        if (LoadingScreenState.isActive() || pacingCamActive
                || (cutawayCheck != null && cutawayCheck.getData(WitchModAttachments.CUTAWAY_TARGET) >= 0)) {
            event.setCanceled(true);
            return;
        }

        // delusions: swinging at one pops it, cancelled so the swing doesnt hit whatever's behind
        LocalPlayer player = Minecraft.getInstance().player;
        if (event.isAttack() && player != null && DelusionManager.onAttack(player)) {
            event.setSwingHand(true);
            event.setCanceled(true);
        }
    }

    /** social outcast: players and villagers just arent drawn unless they're right next to you */
    /** you can see a dweller if it's yours (or if you're spectating its victim) */
    private static boolean canSeeDweller(java.util.UUID victim) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null) {
            return false;
        }
        return me.getUUID().equals(victim) || me.getData(WitchModAttachments.DWELLER_ACTIVE) >= 0;
    }

    @SubscribeEvent
    static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
        // the spaghetti man is a private horror, only its victim sees it
        if (event.getEntity() instanceof com.oliver.witchmod.entities.SpaghettiManEntity dweller) {
            if (!canSeeDweller(dweller.getVictim().orElse(null))) {
                event.setCanceled(true);
                return;
            }
        }
        if (event.getEntity() instanceof com.oliver.witchmod.entities.WatcherEyesEntity watcher) {
            if (!canSeeDweller(watcher.getVictim().orElse(null))) {
                event.setCanceled(true);
                return;
            }
        }

        // immortality: hide the model while rebuilding so the particle silhouette shows
        if (event.getEntity() instanceof net.minecraft.world.entity.player.Player p && isImmortalityRebuilding(p)) {
            event.setCanceled(true);
            return;
        }

        // unseen: cloaked players are hidden unless you're close
        LocalPlayer viewer = Minecraft.getInstance().player;
        if (viewer != null && event.getEntity() instanceof net.minecraft.world.entity.player.Player other
                && other != viewer && other.getData(WitchModAttachments.UNSEEN_ACTIVE) >= 0) {
            double reveal = Config.UNSEEN_REVEAL_DISTANCE.get();
            boolean shouldRender = viewer.distanceToSqr(other) <= reveal * reveal;
            boolean wasRendered = UNSEEN_RENDERED.getOrDefault(other.getId(), Boolean.TRUE);
            if (shouldRender != wasRendered) {
                UNSEEN_RENDERED.put(other.getId(), shouldRender);
                spawnUnseenTransition(other, shouldRender);
            }
            if (!shouldRender) {
                event.setCanceled(true);
                return;
            }
        }

        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.getData(WitchModAttachments.SOCIAL_OUTCAST_ACTIVE) < 0) {
            return;
        }
        if (isOutcastHidden(player, event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** social outcast: hidden people are silent too, footsteps would give it away */
    @SubscribeEvent
    static void onPlaySound(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (sound == null || player == null || mc.level == null
                || player.getData(WitchModAttachments.SOCIAL_OUTCAST_ACTIVE) < 0) {
            return;
        }
        // only categories entities make, blocks and ambient are the world
        SoundSource source = sound.getSource();
        if (source != SoundSource.PLAYERS && source != SoundSource.NEUTRAL && source != SoundSource.VOICE) {
            return;
        }
        Vec3 origin = new Vec3(sound.getX(), sound.getY(), sound.getZ());
        AABB around = new AABB(origin, origin).inflate(OUTCAST_SOUND_MATCH_RADIUS);
        for (LivingEntity nearby : mc.level.getEntitiesOfClass(LivingEntity.class, around)) {
            if (isOutcastHidden(player, nearby)) {
                event.setSound(null);
                return;
            }
        }
    }

    /** shared by render and audio so they never disagree */
    private static boolean isOutcastHidden(LocalPlayer player, LivingEntity entity) {
        if (entity == player) {
            return false;
        }
        boolean hideable = entity instanceof Player
                || (entity instanceof Villager && Config.OUTCAST_HIDES_VILLAGERS.get());
        if (!hideable) {
            return false;
        }
        double reveal = Config.OUTCAST_REVEAL_DISTANCE.get();
        if (entity.distanceToSqr(player) <= reveal * reveal) {
            return false;
        }
        return !player.getData(WitchModAttachments.SOCIAL_OUTCAST_REVEALED).contains(entity.getId());
    }

    @SubscribeEvent
    static void onMovementInput(MovementInputUpdateEvent event) {
        Input input = event.getInput();

        // loading screen / pacing / cutaway: you're not playing right now
        if (LoadingScreenState.isActive() || pacingCamActive || isImmortalityRebuilding(event.getEntity())
                || event.getEntity().getData(WitchModAttachments.CUTAWAY_TARGET) >= 0) {
            input.forwardImpulse = 0.0F;
            input.leftImpulse = 0.0F;
            input.up = false;
            input.down = false;
            input.left = false;
            input.right = false;
            input.jumping = false;
            input.shiftKeyDown = false;
            return;
        }

        Minecraft mc = Minecraft.getInstance();

        // hiccups: a short input lock, not slowness, so fov doesnt jump
        if (mc.player != null && mc.level != null
                && mc.level.getGameTime() < mc.player.getData(WitchModAttachments.HICCUPS_FREEZE_END)) {
            input.forwardImpulse = 0.0F;
            input.leftImpulse = 0.0F;
            input.up = false;
            input.down = false;
            input.left = false;
            input.right = false;
            return;
        }

        // backseat driver: the ai has the wheel, your steering's cut
        if (mc.player != null && mc.level != null
                && mc.level.getGameTime() < event.getEntity().getData(WitchModAttachments.BACKSEAT_EPISODE_END)) {
            float wanted = event.getEntity().getData(WitchModAttachments.BACKSEAT_DRIVE_YAW);
            // ease onto the heading so it looks like turning not teleporting
            float turned = mc.player.getYRot() + Mth.clamp(Mth.degreesDifference(mc.player.getYRot(), wanted), -8.0F, 8.0F);
            mc.player.setYRot(turned);
            mc.player.yHeadRot = turned;
            mc.player.yBodyRot = turned;

            input.leftImpulse = 0.0F;
            input.forwardImpulse = 1.0F;
            input.up = true;
            input.down = false;
            input.left = false;
            input.right = false;
            input.jumping = false;
            return;
        }

        // siren's call: full longing and the water steers, same trick as backseat driver
        if (mc.player != null && event.getEntity().getData(WitchModAttachments.SIREN_PULL_ACTIVE) >= 0) {
            float wanted = event.getEntity().getData(WitchModAttachments.SIREN_PULL_YAW);
            float turned = mc.player.getYRot()
                    + Mth.clamp(Mth.degreesDifference(mc.player.getYRot(), wanted), -8.0F, 8.0F);
            mc.player.setYRot(turned);
            mc.player.yBodyRot = turned;
            input.leftImpulse = 0.0F;
            input.forwardImpulse = 1.0F;
            input.up = true;
            input.down = false;
            input.left = false;
            input.right = false;
            return;
        }

        // gluttony: no sprint under the cutoff. has to be client side since sprinting is client authoritative
        if (mc.player != null && mc.player.getData(WitchModAttachments.STICKY_ACTIVE) >= 0) {
            mc.options.keyDrop.setDown(false);
        }

        // thirst does the same thing for the same reason
        if (mc.player != null && (isGluttonySprintBlocked(mc.player) || isThirstSprintBlocked(mc.player))) {
            mc.options.keySprint.setDown(false);
            mc.player.setSprinting(false);
        }

        // moonwalker: w does nothing, everything else works
        if (event.getEntity().getData(WitchModAttachments.MOONWALKER_ACTIVE) >= 0 && input.forwardImpulse > 0.0F) {
            input.forwardImpulse = 0.0F;
            input.up = false;
        }

        // wonky: a subtle wander you cant quite walk straight against
        if (mc.player != null && mc.player.getData(WitchModAttachments.WONKY_ACTIVE) >= 0
                && (Math.abs(input.forwardImpulse) > 0.0F || Math.abs(input.leftImpulse) > 0.0F)) {
            double phase = mc.level.getGameTime() * (2.0 * Math.PI / Config.WONKY_PERIOD_TICKS.get());
            double strength = Config.WONKY_DRIFT_STRENGTH.get();
            if (mc.player.isSprinting()) {
                strength *= Config.WONKY_SPRINT_MULTIPLIER.get();
            }
            input.leftImpulse += (float) (Math.sin(phase) * strength);
        }

        // vertigo: high up your feet wander too
        if (mc.player != null && mc.player.getData(WitchModAttachments.VERTIGO_ACTIVE) >= 0) {
            // dizzy heights synergy: lower onset, stronger weave
            boolean dizzy = mc.player.getData(WitchModAttachments.WONKY_ACTIVE) >= 0;
            double startY = Config.VERTIGO_MOVEMENT_START_Y.get() * (dizzy ? Config.DIZZY_HEIGHTS_START_MULT.get() : 1.0);
            double t = vertigoRamp(mc.player.getY(), startY);
            if (t > 0.0) {
                boolean moving = Math.abs(input.forwardImpulse) > 0.0F || Math.abs(input.leftImpulse) > 0.0F;
                double factor = moving ? 1.0 : (dizzy ? 0.9 : 0.6);
                double strength = Config.VERTIGO_MOVEMENT_STRENGTH.get() * (dizzy ? Config.DIZZY_HEIGHTS_SWAY_MULT.get() : 1.0);
                double phase = System.nanoTime() / 1.0e9 * 1.9;
                input.leftImpulse += (float) (Math.sin(phase) * strength * t * factor);
            }
        }

        // stick drift: a phantom stick input in a fixed direction
        if (mc.player != null && mc.player.getData(WitchModAttachments.STICK_DRIFT_MODE) == 1) {
            float intensity = stickDriftIntensity(mc.player, mc.level.getGameTime());
            if (intensity > 0.0F) {
                double angle = mc.player.getData(WitchModAttachments.STICK_DRIFT_ANGLE);
                double push = intensity * Config.STICKDRIFT_MOVE_SCALE.get();
                input.leftImpulse += (float) (Math.cos(angle) * push);
                input.forwardImpulse += (float) (Math.sin(angle) * push);
            }
        }
    }

    private static boolean isImmortalityRebuilding(net.minecraft.world.entity.player.Player player) {
        long end = player.getData(WitchModAttachments.IMMORTALITY_RECOVERY_END);
        return end > 0L && player.level().getGameTime() < end;
    }

    /** jesus: stand on water unless crouching */
    private static void tickJesus(LocalPlayer player) {
        if (player.getData(WitchModAttachments.JESUS_ACTIVE) < 0
                || player.isShiftKeyDown() || player.getAbilities().flying) {
            return;
        }
        Double surface = waterSurfaceAt(player.level(), player.getX(), player.getY(), player.getZ());
        if (surface == null || player.getY() > surface + 0.2) {
            return;
        }
        net.minecraft.world.phys.Vec3 dm = player.getDeltaMovement();
        if (player.getY() < surface - 0.05) {
            player.setDeltaMovement(dm.x, Math.max(dm.y, 0.15), dm.z);
        } else {
            player.setPos(player.getX(), surface, player.getZ());
            if (dm.y < 0.0) {
                player.setDeltaMovement(dm.x, 0.0, dm.z);
            }
            player.setOnGround(true);
            player.resetFallDistance();
        }
    }

    private static net.minecraft.world.phys.Vec3 bouncyPrevVel;
    private static boolean bouncyPrevGround;

    private static int coyoteLastGroundTick = -100;
    private static boolean coyoteUsed;
    private static boolean coyoteDepartedByJump;
    private static boolean coyotePrevGround;

    /** coyote: late jump after walking off a ledge (not after jumping, nice try) */
    private static void tickCoyote(Minecraft mc, LocalPlayer player) {
        if (player.getData(WitchModAttachments.COYOTE_ACTIVE) < 0) {
            return;
        }
        boolean ground = player.onGround();
        net.minecraft.world.phys.Vec3 cur = player.getDeltaMovement();

        if (ground) {
            coyoteLastGroundTick = tickCounter;
            coyoteUsed = false;
        } else if (coyotePrevGround) {
            coyoteDepartedByJump = cur.y > 0.15;  // rising = a real jump, ~0 = walked off
        }

        if (!ground && !coyoteDepartedByJump && !coyoteUsed
                && tickCounter - coyoteLastGroundTick <= Config.COYOTE_TICKS.get()
                && mc.options.keyJump.isDown() && cur.y < 0.3) {
            player.setDeltaMovement(cur.x, 0.42, cur.z);
            coyoteUsed = true;
        }

        if (!ground) {
            edgeMagnetism(player, cur);
        }
        coyotePrevGround = ground;
    }

    private static final net.minecraft.core.particles.DustParticleOptions LEADER_GOLD =
            new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1.0F, 0.84F, 0.2F), 1.0F);

    /** leader: golden ring around the leader, client side */
    private static void tickLeader(Minecraft mc, LocalPlayer player) {
        if (player.getData(WitchModAttachments.LEADER_ACTIVE) < 0 || tickCounter % 4 != 0) {
            return;
        }
        double radius = Config.LEADER_RADIUS.get();
        int points = (int) Mth.clamp(radius * 5.0, 32, 140);
        double y = player.getY() + 0.1;
        for (int i = 0; i < points; i++) {
            if (!ClientConfig.particleAllowed()) {
                continue;  // density pref thins the ring
            }
            double a = 2.0 * Math.PI * i / points;
            player.level().addParticle(LEADER_GOLD,
                    player.getX() + radius * Math.cos(a), y, player.getZ() + radius * Math.sin(a), 0.0, 0.0, 0.0);
        }
    }

    private static final net.minecraft.core.particles.DustParticleOptions GUARDIAN_HALO =
            new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1.0F, 0.92F, 0.55F), 0.7F);

    /** guardian angel: halo and trail drawn client side off the synced marker */
    private static void tickGuardianFx(Minecraft mc) {
        if (mc.level == null) {
            return;
        }
        long now = mc.level.getGameTime();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof net.minecraft.world.entity.animal.allay.Allay allay)) {
                continue;
            }
            int kind = allay.getData(WitchModAttachments.GUARDIAN_RENDER);
            if (kind <= 0) {
                continue;
            }
            double x = allay.getX();
            double y = allay.getY();
            double z = allay.getZ();
            if (kind != 9 && now % 3 == 0 && ClientConfig.particleAllowed()) {
                double ha = now * 0.25;
                for (int i = 0; i < 3; i++) {
                    double a = ha + i * (Math.PI * 2.0 / 3.0);
                    mc.level.addParticle(GUARDIAN_HALO, x + Math.cos(a) * 0.28, y + 0.72, z + Math.sin(a) * 0.28, 0, 0, 0);
                }
            }
            net.minecraft.core.particles.ParticleOptions trail = switch (kind) {
                case 2 -> ParticleTypes.ANGRY_VILLAGER;
                case 3 -> ParticleTypes.HAPPY_VILLAGER;
                case 4 -> ParticleTypes.SPLASH;
                case 5 -> ParticleTypes.NOTE;
                case 6 -> ParticleTypes.HEART;
                case 7 -> ParticleTypes.FIREWORK;
                case 1 -> ParticleTypes.END_ROD;
                default -> null;
            };
            int cadence = (kind == 3 || kind == 5 || kind == 6 || kind == 7) ? 4 : 7;
            if (trail != null && now % cadence == 0 && ClientConfig.particleAllowed()) {
                mc.level.addParticle(trail, x, y + 0.3, z, 0.0, 0.0, 0.0);
            }
        }
    }

    /** farmer's spirit: ring and motes near crops, client side */
    private static void tickFarmersSpirit(Minecraft mc, LocalPlayer player) {
        if (player.getData(WitchModAttachments.FARMERS_SPIRIT_ACTIVE) < 0 || tickCounter % 4 != 0) {
            return;
        }
        var level = player.level();
        int radius = Config.FARMSPIRIT_RADIUS.get();
        net.minecraft.core.BlockPos centre = player.blockPosition();
        boolean anyCrop = false;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius) {
                    continue;
                }
                for (int dy = -2; dy <= 2; dy++) {
                    net.minecraft.core.BlockPos p = centre.offset(dx, dy, dz);
                    net.minecraft.world.level.block.state.BlockState s = level.getBlockState(p);
                    boolean crop = s.getBlock() instanceof net.minecraft.world.level.block.BonemealableBlock
                            && !(s.getBlock() instanceof net.minecraft.world.level.block.GrassBlock);
                    if (crop || s.getBlock() instanceof net.minecraft.world.level.block.FarmBlock) {
                        anyCrop = true;
                    }
                    if (crop && ((net.minecraft.world.level.block.BonemealableBlock) s.getBlock())
                            .isValidBonemealTarget(level, p, s) && player.getRandom().nextInt(4) == 0) {
                        level.addParticle(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
                                p.getX() + 0.5, p.getY() + 0.6, p.getZ() + 0.5, 0.0, 0.0, 0.0);
                    }
                }
            }
        }
        if (!anyCrop) {
            return;
        }
        int points = 56;
        double y = player.getY() + 0.1;
        for (int i = 0; i < points; i++) {
            if (!ClientConfig.particleAllowed()) {
                continue;
            }
            double a = 2.0 * Math.PI * i / points;
            level.addParticle(net.minecraft.core.particles.ParticleTypes.COMPOSTER,
                    player.getX() + radius * Math.cos(a), y, player.getZ() + radius * Math.sin(a), 0.0, 0.0, 0.0);
        }
    }

    /** nudges you onto a ledge ahead, only on the way down, only up to a cap */
    private static void edgeMagnetism(LocalPlayer player, net.minecraft.world.phys.Vec3 cur) {
        if (cur.y >= 0.0) {
            return;
        }
        net.minecraft.world.phys.Vec3 flat = new net.minecraft.world.phys.Vec3(cur.x, 0.0, cur.z);
        double speed = flat.length();
        double cap = Config.COYOTE_ASSIST_MAX_SPEED.get();
        if (speed < 0.03 || speed >= cap) {
            return;
        }
        net.minecraft.world.phys.Vec3 dir = flat.scale(1.0 / speed);
        if (!landableLedgeAhead(player, dir)) {
            return;
        }
        double target = Math.min(cap, speed + Config.COYOTE_EDGE_MAGNETISM.get());
        player.setDeltaMovement(dir.x * target, cur.y, dir.z * target);
    }

    private static boolean landableLedgeAhead(LocalPlayer player, net.minecraft.world.phys.Vec3 dir) {
        var level = player.level();
        double feetY = player.getY();
        for (double d = 0.5; d <= 2.0; d += 0.5) {
            int bx = net.minecraft.util.Mth.floor(player.getX() + dir.x * d);
            int bz = net.minecraft.util.Mth.floor(player.getZ() + dir.z * d);
            for (int topY = net.minecraft.util.Mth.floor(feetY + 0.3); topY >= net.minecraft.util.Mth.floor(feetY - 1.5); topY--) {
                net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(bx, topY, bz);
                boolean solid = !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
                boolean airAbove = level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
                if (solid && airAbove && feetY >= topY + 0.8) {
                    return true;
                }
            }
        }
        return false;
    }

    /** bouncy: rebound off floors, more if you hold jump, walls and ceilings too */
    private static void tickBouncy(Minecraft mc, LocalPlayer player) {
        if (player.getData(WitchModAttachments.BOUNCY_ACTIVE) < 0) {
            bouncyPrevVel = null;
            return;
        }
        net.minecraft.world.phys.Vec3 prev = bouncyPrevVel;
        net.minecraft.world.phys.Vec3 cur = player.getDeltaMovement();
        boolean ground = player.onGround();
        double synergyMult = player.getData(WitchModAttachments.BOUNCY_ACTIVE) >= 2
                ? Config.BOUNCY_LOWGRAV_RESTITUTION_MULT.get() : 1.0;
        double rest = Config.BOUNCY_RESTITUTION.get() * synergyMult;
        double cap = Config.BOUNCY_LANDING_MAX.get() * synergyMult;

        double impactSpeed = prev != null ? -prev.y : 0.0;
        double minBounce = Config.BOUNCY_MIN_FALL_VELOCITY.get();

        // a landing is either a normal touchdown or the frame bouncy would've eaten
        boolean landedGrounded = ground && !bouncyPrevGround;
        boolean landedJumped = !ground && prev != null && prev.y < -0.1 && cur.y > 0.05;

        // not holding jump means only real falls bounce, otherwise normal landing spams it
        double threshold = mc.options.keyJump.isDown() ? 0.1 : minBounce;

        boolean bounced = false;
        if ((landedGrounded || landedJumped) && impactSpeed > threshold && !player.isShiftKeyDown()) {
            // cur.y already has the auto jump in it so it stacks
            double up = Math.max(0.0, cur.y) + Math.min(cap, impactSpeed * rest);
            player.setDeltaMovement(cur.x, Math.min(cap + 0.5, up), cur.z);
            bounced = true;
        } else if (prev != null && player.horizontalCollision
                && prev.horizontalDistanceSqr() > Config.BOUNCY_WALL_MIN_SPEED.get() * Config.BOUNCY_WALL_MIN_SPEED.get()) {
            player.setDeltaMovement(-prev.x * rest, cur.y, -prev.z * rest);
            bounced = true;
        } else if (prev != null && player.verticalCollision && !ground && prev.y > 0.15) {
            player.setDeltaMovement(cur.x, -prev.y * rest, cur.z);
            bounced = true;
        }
        if (bounced) {
            player.hurtMarked = true;
            player.resetFallDistance();
            // tell the server so everyone sees the bounce
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new com.oliver.witchmod.network.WitchModNetwork.BouncyBoingPayload(
                            player.getX(), player.getY(), player.getZ()));
        }
        bouncyPrevVel = player.getDeltaMovement();
        bouncyPrevGround = ground;
    }

    private static Double waterSurfaceAt(net.minecraft.world.level.Level level, double px, double py, double pz) {
        int x = net.minecraft.util.Mth.floor(px);
        int z = net.minecraft.util.Mth.floor(pz);
        int startY = net.minecraft.util.Mth.floor(py);
        int baseY;
        if (level.getFluidState(new net.minecraft.core.BlockPos(x, startY, z)).is(net.minecraft.tags.FluidTags.WATER)) {
            baseY = startY;
        } else if (level.getFluidState(new net.minecraft.core.BlockPos(x, startY - 1, z)).is(net.minecraft.tags.FluidTags.WATER)) {
            baseY = startY - 1;
        } else {
            return null;
        }
        int y = baseY;
        for (int i = 0; i < 24 && level.getFluidState(new net.minecraft.core.BlockPos(x, y + 1, z)).is(net.minecraft.tags.FluidTags.WATER); i++) {
            y++;
        }
        net.minecraft.core.BlockPos top = new net.minecraft.core.BlockPos(x, y, z);
        return top.getY() + (double) level.getFluidState(top).getHeight(level, top);
    }

    private static final java.util.Map<Integer, Boolean> UNSEEN_RENDERED = new java.util.HashMap<>();

    private static void spawnUnseenTransition(net.minecraft.world.entity.player.Player other, boolean uncloak) {
        var level = other.level();
        int count = uncloak ? 10 : 6;
        for (int i = 0; i < count; i++) {
            double px = other.getX() + (level.random.nextDouble() - 0.5) * other.getBbWidth() * 1.2;
            double py = other.getY() + level.random.nextDouble() * other.getBbHeight();
            double pz = other.getZ() + (level.random.nextDouble() - 0.5) * other.getBbWidth() * 1.2;
            level.addParticle(com.oliver.witchmod.effects.blessings.BlessingUnseen.BLACK, px, py, pz, 0.0, 0.01, 0.0);
        }
    }

    private static Double nightowlSavedGamma = null;
    private static java.lang.reflect.Field gammaValueField;

    private static Integer bedrockSavedRenderDistance = null;
    private static net.minecraft.client.CameraType bedrockSavedCamera = null;
    private static long bedrockLastMarketNonce = 0L;

    /** bedrock moment per tick bugs: hotbar drift, perspective flip, ad popups and friends */
    private static void tickBedrockClientBugs(Minecraft mc, LocalPlayer player) {
        boolean active = player.getData(WitchModAttachments.BEDROCK_ACTIVE) >= 0;
        long now = mc.level != null ? mc.level.getGameTime() : 0L;

        if (!bedrockDelayQueue.isEmpty()) {
            java.util.Iterator<DelayedSound> it = bedrockDelayQueue.iterator();
            while (it.hasNext()) {
                DelayedSound d = it.next();
                if (--d.ticks <= 0) {
                    bedrockDelayPass.add(d.sound);
                    mc.getSoundManager().play(d.sound);
                    it.remove();
                }
            }
        }

        if (active && player.tickCount % 30 == 0 && Math.random() < Config.BEDROCK_HOTBAR_DRIFT_CHANCE.get()) {
            int slot = (int) (Math.random() * 9);
            player.getInventory().selected = slot;
            if (mc.getConnection() != null) {
                mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(slot));
            }
        }

        long perspEnd = player.getData(WitchModAttachments.BEDROCK_PERSPECTIVE);
        boolean flip = perspEnd != Long.MIN_VALUE && now < perspEnd;
        if (flip && bedrockSavedCamera == null) {
            bedrockSavedCamera = mc.options.getCameraType();
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        } else if (!flip && bedrockSavedCamera != null) {
            mc.options.setCameraType(bedrockSavedCamera);
            bedrockSavedCamera = null;
        }

        // a new nonce means a fresh ad, how exciting
        long nonce = player.getData(WitchModAttachments.BEDROCK_MARKETPLACE);
        if (nonce != 0L && nonce != bedrockLastMarketNonce) {
            bedrockLastMarketNonce = nonce;
            if (!(mc.screen instanceof com.oliver.witchmod.client.MarketplaceAdScreen)) {
                int count = Math.max(1, Config.BEDROCK_MARKETPLACE_AD_COUNT.get());
                int ad = (int) Math.floorMod(nonce, count) + 1;
                mc.setScreen(new com.oliver.witchmod.client.MarketplaceAdScreen(ad));
            }
        }
    }

    /** chunk rejection: slam render distance to 2 for a bit */
    private static void tickBedrockChunkReject(Minecraft mc, LocalPlayer player) {
        long end = player.getData(WitchModAttachments.BEDROCK_CHUNK_REJECT);
        boolean reject = end != Long.MIN_VALUE && mc.level != null && mc.level.getGameTime() < end;
        if (reject && bedrockSavedRenderDistance == null) {
            bedrockSavedRenderDistance = mc.options.renderDistance().get();
            mc.options.renderDistance().set(2);
        } else if (!reject && bedrockSavedRenderDistance != null) {
            mc.options.renderDistance().set(bedrockSavedRenderDistance);
            bedrockSavedRenderDistance = null;
        }
    }

    private static boolean dwellerShaderActive = false;
    private static boolean dwellerShaderFailed = false;
    private static java.lang.reflect.Field postEffectField;
    private static final net.minecraft.resources.ResourceLocation DWELLER_SHADER =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.oliver.witchmod.WitchMod.MODID, "shaders/post/dweller.json");

    /** dweller: drains colour gradually as dread climbs */
    private static void tickDwellerShader(Minecraft mc, LocalPlayer player) {
        float dread = player.getData(WitchModAttachments.DWELLER_DREAD);
        boolean want = dread > 0.06F && ClientConfig.postShadersEnabled() && ClientConfig.screenShaderIntensity() > 0.0;
        if (want && !dwellerShaderActive && !dwellerShaderFailed) {
            try {
                mc.gameRenderer.loadEffect(DWELLER_SHADER);
                dwellerShaderActive = true;
            } catch (Throwable t) {
                dwellerShaderFailed = true;
            }
        } else if (!want && dwellerShaderActive) {
            mc.gameRenderer.shutdownEffect();
            dwellerShaderActive = false;
        }
        if (dwellerShaderActive) {
            float amount = net.minecraft.util.Mth.clamp((dread - 0.06F) / (0.85F - 0.06F), 0.0F, 1.0F);
            amount = amount * amount * amount;  // barely there till dread's high
            amount *= (float) ClientConfig.screenShaderIntensity();
            try {
                if (postEffectField == null) {
                    postEffectField = net.minecraft.client.renderer.GameRenderer.class.getDeclaredField("postEffect");
                    postEffectField.setAccessible(true);
                }
                Object pc = postEffectField.get(mc.gameRenderer);
                if (pc instanceof net.minecraft.client.renderer.PostChain chain) {
                    chain.setUniform("DreadAmount", amount);
                }
            } catch (Throwable ignored) {
                // uniform not available, shader runs at full strength anyway
            }
        }

        // deep enough and all music dies
        if (player.getData(WitchModAttachments.DWELLER_ACTIVE) >= 2) {
            mc.getMusicManager().stopPlaying();
        }
    }

    /** nightowl: gamma past the slider clamp via reflection, restored after */
    private static void tickNightowlBrightness(Minecraft mc, LocalPlayer player) {
        boolean active = player.getData(WitchModAttachments.NIGHTOWL_ACTIVE) >= 0;
        net.minecraft.client.OptionInstance<Double> gamma = mc.options.gamma();
        if (active) {
            if (nightowlSavedGamma == null) {
                nightowlSavedGamma = gamma.get();
            }
            setGammaRaw(gamma, 15.0);  // re-assert in case something resets it
        } else if (nightowlSavedGamma != null) {
            setGammaRaw(gamma, nightowlSavedGamma);
            nightowlSavedGamma = null;
        }
    }

    private static void setGammaRaw(net.minecraft.client.OptionInstance<Double> gamma, double value) {
        try {
            if (gammaValueField == null) {
                gammaValueField = net.minecraft.client.OptionInstance.class.getDeclaredField("value");
                gammaValueField.setAccessible(true);
            }
            gammaValueField.set(gamma, value);
        } catch (ReflectiveOperationException e) {
            gamma.set(value);  // fallback clamps to 1, still better than nothing
        }
    }

    private static float stickDriftIntensity(LocalPlayer player, long now) {
        if (now >= player.getData(WitchModAttachments.STICK_DRIFT_END)) {
            return 0.0F;
        }
        return player.getData(WitchModAttachments.STICK_DRIFT_INTENSITY);
    }

    /** stick drift camera: rotates your real aim, not just the view */
    private static void tickStickDriftCamera(LocalPlayer player) {
        if (player.getData(WitchModAttachments.STICK_DRIFT_MODE) != 0) {
            return;
        }
        float intensity = stickDriftIntensity(player, player.level().getGameTime());
        if (intensity <= 0.0F) {
            return;
        }
        double angle = player.getData(WitchModAttachments.STICK_DRIFT_ANGLE);
        double deg = intensity * Config.STICKDRIFT_CAMERA_SCALE.get();
        player.setYRot(player.getYRot() + (float) (Math.cos(angle) * deg));
        player.setXRot(Mth.clamp(player.getXRot() + (float) (Math.sin(angle) * deg), -90.0F, 90.0F));
    }

    private static net.minecraft.world.entity.HumanoidArm leftHandedSavedArm = null;
    private static float leftHandedSwayYaw;
    private static float leftHandedSwayPitch;

    /** left handed: renders the main hand on the wrong side, real setting restored after */
    private static void tickLeftHanded(Minecraft mc, LocalPlayer player) {
        boolean active = player.getData(WitchModAttachments.LEFT_HANDED_ACTIVE) >= 0;
        if (active) {
            if (leftHandedSavedArm == null) {
                leftHandedSavedArm = mc.options.mainHand().get();
            }
            net.minecraft.world.entity.HumanoidArm flipped = leftHandedSavedArm == net.minecraft.world.entity.HumanoidArm.RIGHT
                    ? net.minecraft.world.entity.HumanoidArm.LEFT : net.minecraft.world.entity.HumanoidArm.RIGHT;
            if (mc.options.mainHand().get() != flipped) {
                mc.options.mainHand().set(flipped);
            }
            double amp = Config.LEFT_HANDED_DRIFT_DEGREES.get();
            double clock = System.nanoTime() / 1.0e9;
            float curYaw = (float) (Math.sin(clock * 2.2) * amp);
            float curPitch = (float) (Math.sin(clock * 1.6) * amp * 0.5);
            if (amp > 0.0 && isAiming(player)) {
                player.setYRot(player.getYRot() + (curYaw - leftHandedSwayYaw));
                player.setXRot(Mth.clamp(player.getXRot() + (curPitch - leftHandedSwayPitch), -90.0F, 90.0F));
            }
            leftHandedSwayYaw = curYaw;    // keep tracking the phase so it doesnt jump on resume
            leftHandedSwayPitch = curPitch;
        } else if (leftHandedSavedArm != null) {
            mc.options.mainHand().set(leftHandedSavedArm);
            leftHandedSavedArm = null;
        }
    }

    private static boolean isAiming(LocalPlayer player) {
        if (player.isUsingItem()) {
            return true;
        }
        for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
            net.minecraft.world.item.ItemStack s = player.getItemInHand(hand);
            if (s.getItem() instanceof net.minecraft.world.item.CrossbowItem) {
                net.minecraft.world.item.component.ChargedProjectiles charged =
                        s.get(net.minecraft.core.component.DataComponents.CHARGED_PROJECTILES);
                if (charged != null && !charged.isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** left handed: typing comes out as spam, commands are left alone */
    @SubscribeEvent
    static void onLeftHandedChat(net.neoforged.neoforge.client.event.ClientChatEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.getData(WitchModAttachments.LEFT_HANDED_ACTIVE) < 0) {
            return;
        }
        String msg = event.getMessage();
        if (msg.startsWith("/")) {
            return;
        }
        StringBuilder sb = new StringBuilder(msg.length());
        for (int i = 0; i < msg.length(); i++) {
            char c = msg.charAt(i);
            sb.append(Character.isWhitespace(c) ? c : (char) ('a' + SHAKE_RNG.nextInt(26)));
        }
        event.setMessage(sb.toString());
    }

    private static net.minecraft.world.phys.Vec3 iceSkatesPrev = net.minecraft.world.phys.Vec3.ZERO;
    private static boolean iceSkatesWasSprinting;

    /** ice skates: only braking's affected, not top speed */
    private static void tickIceSkates(LocalPlayer player) {
        if (player.getData(WitchModAttachments.ICE_SKATES_ACTIVE) < 0) {
            iceSkatesPrev = net.minecraft.world.phys.Vec3.ZERO;
            iceSkatesWasSprinting = false;
            return;
        }
        net.minecraft.world.phys.Vec3 v = player.getDeltaMovement();
        boolean input = Math.abs(player.zza) > 1.0e-4F || Math.abs(player.xxa) > 1.0e-4F;
        if (input) {
            iceSkatesWasSprinting = player.isSprinting();
        } else if (player.onGround() && !player.isShiftKeyDown() && !player.getAbilities().flying) {
            // no input = trying to stop, but no
            double slip = iceSkatesWasSprinting ? Config.ICE_SKATES_SPRINT_SLIP.get() : Config.ICE_SKATES_SLIP.get();
            double cap = iceSkatesWasSprinting ? Config.ICE_SKATES_SPRINT_CAP.get() : Config.ICE_SKATES_CAP.get();
            double nx = iceSkatesPrev.x * slip;
            double nz = iceSkatesPrev.z * slip;
            double sp = Math.sqrt(nx * nx + nz * nz);
            if (sp > cap) {
                nx = nx / sp * cap;
                nz = nz / sp * cap;
            }
            player.setDeltaMovement(nx, v.y, nz);
        }
        iceSkatesPrev = player.getDeltaMovement();
    }

    /** vertigo camera wobble, grows with height */
    private static void applyVertigo(Minecraft mc, ViewportEvent.ComputeCameraAngles event) {
        if (mc.player == null || mc.player.getData(WitchModAttachments.VERTIGO_ACTIVE) < 0) {
            return;
        }
        boolean dizzy = mc.player.getData(WitchModAttachments.WONKY_ACTIVE) >= 0;
        double startY = Config.VERTIGO_CAMERA_START_Y.get() * (dizzy ? Config.DIZZY_HEIGHTS_START_MULT.get() : 1.0);
        double t = vertigoRamp(mc.player.getY(), startY);
        if (t <= 0.0) {
            return;
        }
        double strength = Config.VERTIGO_CAMERA_STRENGTH.get() * t * (dizzy ? Config.DIZZY_HEIGHTS_SWAY_MULT.get() : 1.0)
                * ClientConfig.cameraShakeMultiplier();  // the shake slider eases this too
        if (strength <= 0.0) {
            return;
        }
        double clock = System.nanoTime() / 1.0e9;
        event.setRoll((float) (event.getRoll() + Math.sin(clock * 1.7) * strength));
        event.setPitch((float) (event.getPitch() + Math.sin(clock * 1.3) * strength * 0.5));
        event.setYaw((float) (event.getYaw() + Math.cos(clock * 1.1) * strength * 0.5));
    }

    private static double vertigoRamp(double y, double startY) {
        double maxY = Math.max(startY + 1, Config.VERTIGO_MAX_Y.get());
        return Mth.clamp((y - startY) / (maxY - startY), 0.0, 1.0);
    }

    private static boolean narratorPrevFocused = true;
    private static boolean narratorPrevPaused;
    private static int narratorUnfocusedTicks;
    /** pause-on-lost-focus, stashed while the narrator needs it off */
    private static Boolean narratorSavedPauseOnLostFocus;

    /** narrator: tells the server about client-only stuff like tabbing out */
    private static void tickNarratorClient(Minecraft mc, LocalPlayer player) {
        boolean focused = GLFW.glfwGetWindowAttrib(mc.getWindow().getWindow(), GLFW.GLFW_FOCUSED) == GLFW.GLFW_TRUE;
        boolean paused = mc.isPaused();
        boolean narratorActive = player.getData(WitchModAttachments.NARRATOR_ACTIVE) >= 0;
        // no pause on tab-out while cursed, or the narrator would miss it
        if (narratorActive) {
            if (narratorSavedPauseOnLostFocus == null) {
                narratorSavedPauseOnLostFocus = mc.options.pauseOnLostFocus;
                mc.options.pauseOnLostFocus = false;
            }
        } else if (narratorSavedPauseOnLostFocus != null) {
            mc.options.pauseOnLostFocus = narratorSavedPauseOnLostFocus;
            narratorSavedPauseOnLostFocus = null;
        }
        if (narratorActive) {
            if (narratorPrevFocused && !focused) {
                sendNarratorEvent("tabbed_out");
                narratorUnfocusedTicks = 0;
            } else if (!narratorPrevFocused && focused) {
                sendNarratorEvent("returned");
                narratorUnfocusedTicks = 0;
            } else if (!focused) {
                narratorUnfocusedTicks++;
                int threshold = Config.NARRATOR_TAB_SPAM_SECONDS.get() * 20;
                int interval = Math.max(1, Config.NARRATOR_TAB_SPAM_INTERVAL_TICKS.get());
                if (narratorUnfocusedTicks >= threshold && narratorUnfocusedTicks % interval == 0) {
                    sendNarratorEvent("tabbed_out_long");
                }
            } else if (!narratorPrevPaused && paused) {
                sendNarratorEvent("paused");
            }
        } else {
            narratorUnfocusedTicks = 0;
        }
        narratorPrevFocused = focused;
        narratorPrevPaused = paused;
    }

    private static void sendNarratorEvent(String category) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new com.oliver.witchmod.network.WitchModNetwork.NarratorClientEventPayload(category));
    }

    /** narrator: swinging at nothing, only the client knows */
    @SubscribeEvent
    static void onNarratorWhiff(PlayerInteractEvent.LeftClickEmpty event) {
        if (event.getEntity() instanceof LocalPlayer player
                && player.getData(WitchModAttachments.NARRATOR_ACTIVE) >= 0) {
            sendNarratorEvent("whiff");
        }
    }

    /** organised: stash button on the inventory screen */
    @SubscribeEvent
    static void onInventoryScreenInit(net.neoforged.neoforge.client.event.ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen screen)) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.getData(WitchModAttachments.ORGANISED_ACTIVE) < 0) {
            return;
        }
        int x = screen.getGuiLeft() + 88 - 8;
        int y = screen.getGuiTop() + 166 + 4;
        OrganisedButton button = new OrganisedButton(x, y,
                b -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                        new com.oliver.witchmod.network.WitchModNetwork.OpenOrganisedPayload()));
        button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                net.minecraft.network.chat.Component.translatable("witchmod.gui.organised_stash")));
        event.addListener(button);
    }

    @SubscribeEvent
    static void onStashScreenInit(net.neoforged.neoforge.client.event.ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen screen)
                || !(screen.getMenu() instanceof net.minecraft.world.inventory.ChestMenu chest)
                || chest.getRowCount() != 1
                || !screen.getTitle().getString().equals("Stash")) {
            return;
        }
        net.minecraft.client.gui.components.Button back = net.minecraft.client.gui.components.Button.builder(
                net.minecraft.network.chat.Component.literal("◀ Inventory"),
                b -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.player != null) {
                        mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundContainerClosePacket(
                                mc.player.containerMenu.containerId));
                        mc.player.containerMenu = mc.player.inventoryMenu;
                        mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
                    }
                })
                .bounds(screen.getGuiLeft(), screen.getGuiTop() - 22, 90, 20)
                .build();
        event.addListener(back);
    }

    /** spotlight: the pillar is drawn locally off a synced flag */
    private static void tickSpotlight(Minecraft mc) {
        if (mc.level == null || tickCounter % 2 != 0) {
            return;
        }
        double gap = Config.SPOTLIGHT_BEAM_GAP.get();
        double top = gap + Config.SPOTLIGHT_BEAM_HEIGHT.get();
        double spin = tickCounter * 0.16;
        double radius = 0.38;
        for (Player p : mc.level.players()) {
            if (p.getData(WitchModAttachments.SPOTLIGHT_ACTIVE) < 0) {
                continue;
            }
            for (double y = gap; y <= top; y += 0.5) {
                double angle = y * 1.15 + spin;
                for (int strand = 0; strand < 2; strand++) {
                    if (!ClientConfig.particleAllowed()) {
                        continue;
                    }
                    double a = angle + strand * Math.PI;
                    mc.level.addParticle(ParticleTypes.END_ROD,
                            p.getX() + Math.cos(a) * radius, p.getY() + y, p.getZ() + Math.sin(a) * radius, 0, 0, 0);
                }
            }
            if (mc.level.random.nextInt(3) == 0) {
                mc.level.addParticle(ParticleTypes.FIREWORK,
                        p.getX(), p.getY() + gap + mc.level.random.nextDouble() * (top - gap), p.getZ(), 0, 0.03, 0);
            }
        }
    }

    /** bell: the consume ramp, client side */
    private static void tickBellConsume(Minecraft mc) {
        if (mc.level == null) {
            return;
        }
        long now = mc.level.getGameTime();
        for (Player p : mc.level.players()) {
            long end = p.getData(WitchModAttachments.AMETHYST_CONSUME_END);
            if (end <= now) {
                continue;
            }
            boolean fizzle = p.getData(WitchModAttachments.AMETHYST_CONSUME_FIZZLE) == 1;
            int duration = fizzle ? com.oliver.witchmod.blocks.AmethystBellEffects.fizzleRampTicks()
                    : com.oliver.witchmod.blocks.AmethystBellEffects.applyRampTicks();
            float progress = net.minecraft.util.Mth.clamp((duration - (end - now)) / (float) duration, 0F, 1F);
            com.oliver.witchmod.blocks.AmethystBellEffects.emitConsume(mc.level, p, progress, fizzle);
        }
    }

    private static final net.minecraft.core.particles.DustParticleOptions GRENADE_GOLD =
            new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1.0F, 0.86F, 0.35F), 1.3F);

    /** holy grenade's cleanse motes, client side */
    private static void tickGrenadeCleanse(Minecraft mc) {
        if (mc.level == null) {
            return;
        }
        long now = mc.level.getGameTime();
        int duration = Config.GRENADE_SHOCKWAVE_TICKS.get();
        for (Player p : mc.level.players()) {
            long end = p.getData(WitchModAttachments.GRENADE_CLEANSE_END);
            if (end <= now) {
                continue;
            }
            float progress = net.minecraft.util.Mth.clamp((duration - (end - now)) / (float) duration, 0F, 1F);
            net.minecraft.util.RandomSource r = mc.level.getRandom();
            double w = p.getBbWidth() * 0.6, h = p.getBbHeight();
            double cx = p.getX(), cy = p.getY(), cz = p.getZ();
            int count = ClientConfig.scaledParticleCount(Math.round(1 + progress * progress * 12));
            for (int i = 0; i < count; i++) {
                mc.level.addParticle(GRENADE_GOLD, cx + (r.nextDouble() - 0.5) * 2 * w, cy + r.nextDouble() * h,
                        cz + (r.nextDouble() - 0.5) * 2 * w, 0.0, 0.02, 0.0);
            }
            int inward = ClientConfig.scaledParticleCount(Math.round(progress * 4));
            for (int i = 0; i < inward; i++) {
                double a = r.nextDouble() * Math.PI * 2;
                double rad = 1.6 * (1.0 - progress) + 0.5;
                double px = cx + Math.cos(a) * rad, pz = cz + Math.sin(a) * rad, py = cy + r.nextDouble() * h;
                mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.END_ROD, px, py, pz,
                        (cx - px) * 0.2, 0.0, (cz - pz) * 0.2);
            }
        }
    }

    private static boolean isThirstSprintBlocked(LocalPlayer player) {
        int thirst = player.getData(WitchModAttachments.THIRST);
        return thirst >= 0 && thirst <= Config.THIRST_SPRINT_CUTOFF.get();
    }

    private static boolean isGluttonySprintBlocked(LocalPlayer player) {
        int extra = player.getData(WitchModAttachments.GLUTTONY_HUNGER);
        if (extra < 0) {
            return false;
        }
        return player.getFoodData().getFoodLevel() + extra <= Config.GLUTTONY_SPRINT_CUTOFF.get();
    }

    /** gluttony draws both rows itself so vanilla's bar is hidden */
    @SubscribeEvent
    static void onRenderGuiLayer(RenderGuiLayerEvent.Pre event) {
        // hide the hud for the cutaway but not via hidegui, that kills chat too
        if (cutawayCamActive && CUTAWAY_HIDDEN_LAYERS.contains(event.getName())) {
            event.setCanceled(true);
            return;
        }
        if (VanillaGuiLayers.FOOD_LEVEL.equals(event.getName())
                && GluttonyHudLayer.shouldDrawCombinedBars(Minecraft.getInstance())) {
            event.setCanceled(true);
        }
    }

    private static final java.util.Set<net.minecraft.resources.ResourceLocation> CUTAWAY_HIDDEN_LAYERS = java.util.Set.of(
            VanillaGuiLayers.DEBUG_OVERLAY, VanillaGuiLayers.CROSSHAIR, VanillaGuiLayers.HOTBAR,
            VanillaGuiLayers.PLAYER_HEALTH, VanillaGuiLayers.FOOD_LEVEL, VanillaGuiLayers.EXPERIENCE_BAR,
            VanillaGuiLayers.ARMOR_LEVEL, VanillaGuiLayers.AIR_LEVEL, VanillaGuiLayers.SELECTED_ITEM_NAME,
            VanillaGuiLayers.JUMP_METER, VanillaGuiLayers.VEHICLE_HEALTH, VanillaGuiLayers.EFFECTS);

    private static float dwellerChaseRed;

    /** dweller chase: a red wash that scales with how close it is */
    @SubscribeEvent
    static void onDwellerChaseOverlay(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            dwellerChaseRed = 0.0F;
            return;
        }
        float target = 0.0F;
        if (mc.player.getData(WitchModAttachments.DWELLER_ACTIVE) == 3) {
            double dist = 24.0;
            for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof com.oliver.witchmod.entities.SpaghettiManEntity d
                        && d.getVictim().map(u -> u.equals(mc.player.getUUID())).orElse(false)) {
                    dist = d.distanceTo(mc.player);
                    break;
                }
            }
            target = (float) net.minecraft.util.Mth.clamp(1.0 - dist / 22.0, 0.0, 1.0);
        }
        dwellerChaseRed += (target - dwellerChaseRed) * 0.08F;
        float shown = dwellerChaseRed * (float) ClientConfig.screenShaderIntensity();
        if (shown < 0.02F) {
            return;
        }
        net.minecraft.client.gui.GuiGraphics g = event.getGuiGraphics();
        int w = g.guiWidth();
        int h = g.guiHeight();
        int flatA = (int) (shown * 40.0F);
        int edgeA = (int) (shown * 150.0F);
        int red = 0x00FF0000;
        int band = h / 3;
        g.fill(0, 0, w, h, (flatA << 24) | red);
        g.fillGradient(0, 0, w, band, (edgeA << 24) | red, red);
        g.fillGradient(0, h - band, w, h, red, (edgeA << 24) | red);
    }

    /** local flash window, the mimic reveal runs client side so it sets this directly */
    private static long dwellerFlashLocalEnd;

    public static void triggerDwellerFlash(int ticks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            dwellerFlashLocalEnd = mc.level.getGameTime() + ticks;
        }
    }

    /** dweller jumpscare flash, snaps white and fades */
    @SubscribeEvent
    static void onDwellerFlash(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        long now = mc.level.getGameTime();
        long end = Math.max(mc.player.getData(WitchModAttachments.DWELLER_FLASH_END), dwellerFlashLocalEnd);
        long left = end - now;
        if (left <= 0 || left > 8) {
            return;
        }
        float a = Mth.clamp(left / 8.0F, 0.0F, 1.0F);
        if (ClientConfig.reduceFlashing()) {
            a *= 0.25F;  // photosensitivity: just a faint pulse
        }
        net.minecraft.client.gui.GuiGraphics g = event.getGuiGraphics();
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), ((int) (a * 255) << 24) | 0x00FFFFFF);
    }

    /** cutaway letterbox and the meanwhile card */
    @SubscribeEvent
    static void onCutawayCinematic(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        if (!cutawayCamActive) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        net.minecraft.client.gui.GuiGraphics g = event.getGuiGraphics();
        int w = g.guiWidth();
        int h = g.guiHeight();
        int bar = Math.max(14, h / 9);
        g.fill(0, 0, w, bar, 0xFF000000);
        g.fill(0, h - bar, w, h, 0xFF000000);
        // family guy title card, first ~3s
        if (mc.level.getGameTime() - cutawayStartTick < 60 && !cutawayTitle.isEmpty()) {
            int ty = h - bar - 34;
            g.drawCenteredString(mc.font, cutawayTitle, w / 2, ty, 0xFFFFFFFF);
            if (!cutawayVictimName.isEmpty()) {
                g.drawCenteredString(mc.font, "with " + cutawayVictimName, w / 2, ty + 12, 0xFFB0B0B0);
            }
        }
    }

    @SubscribeEvent
    static void onCutawayRenderHand(RenderHandEvent event) {
        if (cutawayCamActive) {
            event.setCanceled(true);
        }
    }

    /** nightowl: push the fog planes out of view */
    @SubscribeEvent
    static void onRenderFog(ViewportEvent.RenderFog event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        // dweller flicker: lights out for a beat
        long flicker = player.getData(WitchModAttachments.DWELLER_FLICKER);
        if (flicker != Long.MIN_VALUE && player.level().getGameTime() < flicker) {
            event.setNearPlaneDistance(0.1F);
            event.setFarPlaneDistance(2.5F);
            event.setCanceled(true);
            return;
        }
        // dweller: fog closes in as dread rises
        float dread = player.getData(WitchModAttachments.DWELLER_DREAD);
        if (dread > 0.02F) {
            float t = net.minecraft.util.Mth.clamp((dread - 0.05F) / 0.95F, 0.0F, 1.0F);
            t = t * t * t;  // cubic ease in, only really closes near max
            float far = net.minecraft.util.Mth.lerp(t, 110.0F, 8.0F);
            // ease off during a chase so you can actually see it coming
            if (player.getData(WitchModAttachments.DWELLER_ACTIVE) == 3) {
                far = Math.max(far, 18.0F);
            }
            if (far < event.getFarPlaneDistance()) {
                event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), 1.0F));
                event.setFarPlaneDistance(far);
                event.setCanceled(true);
            }
            return;
        }
        if (player.getData(WitchModAttachments.NIGHTOWL_ACTIVE) >= 0) {
            event.setNearPlaneDistance(-8.0F);
            event.setFarPlaneDistance(1_000_000.0F);
            event.setCanceled(true);
            return;
        }
        // holy water's clear so you see further, unlike normal water
        if (player.getEyeInFluidType() == com.oliver.witchmod.blocks.WitchModFluids.PURIFYING_WATER_TYPE.get()) {
            event.setNearPlaneDistance(-4.0F);
            event.setFarPlaneDistance(48.0F);
            event.setCanceled(true);
        }
    }

    /** the grenade's lightning is visual only, mute its thunder nearby */
    @SubscribeEvent
    static void onGrenadeSilenceLightning(net.neoforged.neoforge.client.event.sound.PlaySoundEvent event) {
        net.minecraft.client.resources.sounds.SoundInstance sound = event.getSound();
        Minecraft mc = Minecraft.getInstance();
        if (sound == null || mc.level == null
                || com.oliver.witchmod.entities.HolyHandGrenadeEntity.CLIENT_BLASTS.isEmpty()) {
            return;
        }
        net.minecraft.resources.ResourceLocation loc = sound.getLocation();
        if (!loc.equals(net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_THUNDER.getLocation())
                && !loc.equals(net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_IMPACT.getLocation())) {
            return;
        }
        long now = mc.level.getGameTime();
        var blasts = com.oliver.witchmod.entities.HolyHandGrenadeEntity.CLIENT_BLASTS;
        blasts.removeIf(b -> now > b.expiry());
        for (var b : blasts) {
            double dx = sound.getX() - b.x(), dy = sound.getY() - b.y(), dz = sound.getZ() - b.z();
            if (dx * dx + dy * dy + dz * dz <= 64.0) {
                event.setSound(null);
                return;
            }
        }
    }

    @SubscribeEvent
    static void onDwellerSilenceMusic(net.neoforged.neoforge.client.event.sound.PlaySoundEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.getData(WitchModAttachments.DWELLER_ACTIVE) < 2) {
            return;
        }
        net.minecraft.client.resources.sounds.SoundInstance sound = event.getSound();
        if (sound != null && (sound.getSource() == SoundSource.MUSIC || sound.getSource() == SoundSource.RECORDS)) {
            event.setSound(null);
        }
    }

    @SubscribeEvent
    static void onBedrockNightcore(net.neoforged.neoforge.client.event.sound.PlaySoundEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        long end = player.getData(WitchModAttachments.BEDROCK_NIGHTCORE);
        if (end == Long.MIN_VALUE || player.level().getGameTime() >= end) {
            return;
        }
        net.minecraft.client.resources.sounds.SoundInstance sound = event.getSound();
        if (sound == null || sound instanceof com.oliver.witchmod.client.NightcoreSoundInstance) {
            return;
        }
        event.setSound(new com.oliver.witchmod.client.NightcoreSoundInstance(sound, Config.BEDROCK_NIGHTCORE_PITCH.get().floatValue()));
    }

    /** held back sounds for the sound delay bug */
    private static final class DelayedSound {
        final net.minecraft.client.resources.sounds.SoundInstance sound;
        int ticks;
        DelayedSound(net.minecraft.client.resources.sounds.SoundInstance sound, int ticks) {
            this.sound = sound;
            this.ticks = ticks;
        }
    }
    private static final java.util.List<DelayedSound> bedrockDelayQueue = new java.util.ArrayList<>();
    private static final java.util.Set<net.minecraft.client.resources.sounds.SoundInstance> bedrockDelayPass =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    @SubscribeEvent
    static void onBedrockSoundBugs(net.neoforged.neoforge.client.event.sound.PlaySoundEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        net.minecraft.client.resources.sounds.SoundInstance sound = event.getSound();
        if (sound == null) {
            return;
        }
        // silent creeper, the classic
        if (player.getData(WitchModAttachments.BEDROCK_ACTIVE) >= 0 && sound.getLocation().getPath().contains("creeper")) {
            event.setSound(null);
            return;
        }
        if (bedrockDelayPass.remove(sound)) {
            return;  // a replayed one, let it through
        }
        long end = player.getData(WitchModAttachments.BEDROCK_SOUND_DELAY);
        if (end != Long.MIN_VALUE && player.level().getGameTime() < end && !sound.isLooping() && bedrockDelayQueue.size() < 64) {
            bedrockDelayQueue.add(new DelayedSound(sound, Config.BEDROCK_SOUND_DELAY_AMOUNT.get()));
            event.setSound(null);
        }
    }

    @SubscribeEvent
    static void onBedrockPhantomDurability(RenderGuiLayerEvent.Post event) {
        if (!VanillaGuiLayers.HOTBAR.equals(event.getName())) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        long end = player.getData(WitchModAttachments.BEDROCK_PHANTOM_DUR);
        if (end == Long.MIN_VALUE || player.level().getGameTime() >= end) {
            return;
        }
        net.minecraft.client.gui.GuiGraphics g = event.getGuiGraphics();
        int w = g.guiWidth();
        int h = g.guiHeight();
        int itemY = h - 19;
        for (int slot = 0; slot < 9; slot++) {
            if (!player.getInventory().getItem(slot).isDamageableItem()) {
                continue;
            }
            int itemX = w / 2 - 90 + slot * 20 + 2;
            int bx = itemX + 2;
            int by = itemY + 13;
            int fill = (int) (Math.random() * 14);
            int color = 0xFF000000 | (int) (Math.random() * 0x1000000);
            g.fill(bx, by, bx + 13, by + 2, 0xFF000000);
            g.fill(bx, by, bx + fill, by + 1, color);
        }
    }

    @SubscribeEvent
    static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();

        // loading screen: hold the view still per frame too, the tick pin alone jitters
        if (LoadingScreenState.isActive()) {
            event.setYaw(loadingLockedYaw);
            event.setPitch(loadingLockedPitch);
            return;
        }

        // cutaway: hold the aim steady between ticks
        if (cutawayCamActive) {
            event.setYaw(cutawayLockedYaw);
            event.setPitch(cutawayLockedPitch);
            return;
        }

        if (!pacingCamActive || currentShot < 0 || currentShot >= shotYaw.length) {
            applyHeavyweightShake(mc, event);
            applyVertigo(mc, event);
            return;
        }
        // orbit shots pin yaw/pitch, face shots let vanilla do it
        if (!Float.isNaN(shotYaw[currentShot])) {
            event.setYaw(shotYaw[currentShot]);
            event.setPitch(shotPitch[currentShot]);
        }
        event.setRoll(shotRoll[currentShot]);
    }

    /** vanilla has no screen shake so this is ours. lots of things feed into it and they all stack */
    private static void applyHeavyweightShake(Minecraft mc, ViewportEvent.ComputeCameraAngles event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        long now = mc.level.getGameTime();
        applyShake(event, now, mc.player.getData(WitchModAttachments.HEAVYWEIGHT_SHAKE_END),
                Config.HEAVYWEIGHT_SHAKE_TICKS.get(), Config.HEAVYWEIGHT_SHAKE_STRENGTH.get());
        applyShake(event, now, mc.player.getData(WitchModAttachments.FLAT_FOOTED_SHAKE_END),
                Config.FLATFOOT_SHAKE_TICKS.get(), Config.FLATFOOT_SHAKE_STRENGTH.get());
        applyShake(event, now, mc.player.getData(WitchModAttachments.THICK_SKINNED_SHAKE_END),
                Config.THICKSKIN_SHAKE_TICKS.get(), Config.THICKSKIN_SHAKE_STRENGTH.get());
        applyShake(event, now, mc.player.getData(WitchModAttachments.BRUTE_SHAKE_END),
                Config.BRUTE_SHAKE_TICKS.get(), Config.BRUTE_SHAKE_STRENGTH.get());
        applyShake(event, now, mc.player.getData(WitchModAttachments.DWELLER_SHAKE_END),
                Config.DWELLER_SHAKE_TICKS.get(), Config.DWELLER_SHAKE_STRENGTH.get());
        applyShake(event, now, mc.player.getData(WitchModAttachments.GLADIATOR_SHAKE_END),
                Config.GLADIATOR_SHAKE_TICKS.get(), mc.player.getData(WitchModAttachments.GLADIATOR_SHAKE_STRENGTH));
        applyShake(event, now, mc.player.getData(WitchModAttachments.VOODOO_SHAKE_END),
                Config.VOODOO_SHAKE_TICKS.get(), Config.VOODOO_SHAKE_STRENGTH.get());
        applyShake(event, now, mc.player.getData(WitchModAttachments.AMETHYST_BELL_SHAKE_END),
                Config.BELL_SHAKE_TICKS.get(), Config.BELL_SHAKE_STRENGTH.get());
        applyShake(event, now, mc.player.getData(WitchModAttachments.GRENADE_SHAKE_END),
                Config.GRENADE_SHAKE_TICKS.get(), Config.GRENADE_SHAKE_STRENGTH.get());
    }

    /** one decaying jolt on the camera angles, never the real rotation */
    private static void applyShake(ViewportEvent.ComputeCameraAngles event, long now, long end,
                                   int windowTicks, double peakStrength) {
        if (now >= end) {
            return;
        }
        int window = Math.max(1, windowTicks);
        double decay = Math.min(1.0, (end - now) / (double) window);
        // the shake slider scales or mutes it all
        double strength = peakStrength * decay * decay * ClientConfig.cameraShakeMultiplier();
        if (strength <= 0.0) {
            return;
        }
        event.setYaw((float) (event.getYaw() + (SHAKE_RNG.nextDouble() - 0.5) * 2.0 * strength));
        event.setPitch((float) (event.getPitch() + (SHAKE_RNG.nextDouble() - 0.5) * 2.0 * strength));
        event.setRoll((float) (event.getRoll() + (SHAKE_RNG.nextDouble() - 0.5) * 2.0 * strength));
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        tickCounter++;
        Window window = mc.getWindow();

        // gladiator: pin the hotbar slot while committed to a parry
        if (gladiatorLocked(player)) {
            if (gladiatorLockSlot < 0) {
                gladiatorLockSlot = player.getInventory().selected;
            }
            player.getInventory().selected = gladiatorLockSlot;
        } else {
            gladiatorLockSlot = -1;
        }

        long weaponReady = player.getData(WitchModAttachments.GLADIATOR_WEAPON_READY);
        if (weaponReady != gladiatorWeaponReadySeen) {
            gladiatorWeaponReadySeen = weaponReady;
            long nowTick = mc.level.getGameTime();
            if (weaponReady > nowTick) {
                setClientAttackTicker(player, (int) player.getCurrentItemAttackStrengthDelay() - (int) (weaponReady - nowTick));
            }
        }

        tickNightowlBrightness(mc, player);

        tickDwellerShader(mc, player);

        tickBedrockChunkReject(mc, player);

        tickBedrockClientBugs(mc, player);

        tickJesus(player);

        tickBouncy(mc, player);

        tickCoyote(mc, player);

        tickFarmersSpirit(mc, player);

        tickLeader(mc, player);

        tickGuardianFx(mc);

        tickBellConsume(mc);
        tickGrenadeCleanse(mc);

        tickBuilder(mc, player);

        tickSpider(mc, player);

        tickNinja(mc, player);

        tickOceansSwim(player);

        DelusionManager.clientTick(mc);

        DwellerMimicManager.clientTick(mc);

        if (mc.player.getData(WitchModAttachments.DWELLER_BREATHING) == 1
                && (dwellerBreathing == null || dwellerBreathing.isStopped())) {
            dwellerBreathing = new DwellerBreathingSound();
            mc.getSoundManager().play(dwellerBreathing);
        }

        DelusionMisidentify.tick(mc);
        // ugly: re-assert the swapped skin every tick, other stuff keeps resetting it
        UglySkinManager.clientTick(mc);

        boolean minorActive = player.getData(WitchModAttachments.MINOR_INCONVENIENCE_ACTIVE) >= 0;
        boolean screensaverActive = player.getData(WitchModAttachments.SCREENSAVER_ACTIVE) >= 0;

        tickMinorInconvenience(mc, window, player, minorActive);

        if (screensaverActive) {
            ScreensaverState.tick(mc, player.getRandom());
            screensaverSeen = true;
        } else if (screensaverSeen) {
            ScreensaverState.reset(mc);    // curse ended mid-episode, put the window back
            screensaverSeen = false;
        }

        tickLoadingScreen(player);
        tickBadSwimmer(player);
        tickHeavyAnchor(player);
        tickLeftHanded(mc, player);
        tickIceSkates(player);
        tickSpotlight(mc);
        tickNarratorClient(mc, player);
        NarratorClient.tickSubtitle(mc);
        tickStickDriftCamera(player);
        tickPacingCamera(mc, player);
        tickCutaway(mc, player);
        tickCutawayLoop(mc, player);
    }

    private static void tickCutawayLoop(Minecraft mc, LocalPlayer player) {
        int id = player.getData(WitchModAttachments.CUTAWAY_LOOP);
        if (id == cutawayLoopId && (id < 0 || cutawayLoopSound != null)) {
            return;
        }
        if (cutawayLoopSound != null) {
            mc.getSoundManager().stop(cutawayLoopSound);
            cutawayLoopSound = null;
        }
        cutawayLoopId = id;
        if (id >= 0) {
            SoundEvent ev = switch (id) {
                case 0 -> WitchModSounds.CUTAWAY_HELICOPTER.get();
                case 1 -> WitchModSounds.CUTAWAY_TRACTORBEAM.get();
                default -> WitchModSounds.LOADING_MUSIC_GOOFY.get();
            };
            cutawayLoopSound = new CutawayLoopSound(ev, id);
            mc.getSoundManager().play(cutawayLoopSound);
        }
    }

    /** cutaway gag: hold an overhead shot on the victim while the synced target points at them */
    private static void tickCutaway(Minecraft mc, LocalPlayer player) {
        int id = player.getData(WitchModAttachments.CUTAWAY_TARGET);
        boolean spectating = id >= 0 && mc.level != null && !player.isDeadOrDying();
        if (spectating) {
            Entity victim = mc.level.getEntity(id);
            if (!cutawayCamActive) {
                // engage straight away, even before the victim's chunks load
                cutawaySavedCamera = mc.options.getCameraType();
                cutawayCamActive = true;
                cutawayStartTick = mc.level.getGameTime();
                cutawayTitle = CutawayTitles.pick(player.getRandom());
                cutawayVictimName = victim != null ? victim.getName().getString() : "";
            }
            // not hidegui, it hides chat and the gag text lives there
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            if (mc.getCameraEntity() != player) {
                mc.setCameraEntity(player);
            }
            if (victim != null) {
                cutawayVictimName = victim.getName().getString();
                // a gag can point the camera at something else (the objector, the explosion, etc)
                int lookId = player.getData(WitchModAttachments.CUTAWAY_LOOK);
                Entity look = lookId >= 0 ? mc.level.getEntity(lookId) : null;
                Entity aim = look != null ? look : victim;
                Vec3 eye = player.getEyePosition(1.0F);
                Vec3 tgt = aim.position().add(0.0, aim.getBbHeight() * 0.5, 0.0);
                double dx = tgt.x - eye.x;
                double dy = tgt.y - eye.y;
                double dz = tgt.z - eye.z;
                double horiz = Math.sqrt(dx * dx + dz * dz);
                cutawayLockedYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
                cutawayLockedPitch = (float) (-(Mth.atan2(dy, horiz) * (180.0 / Math.PI)));
                player.setYRot(cutawayLockedYaw);
                player.setXRot(cutawayLockedPitch);
                player.yHeadRot = cutawayLockedYaw;
                player.yBodyRot = cutawayLockedYaw;
            }
        } else if (cutawayCamActive) {
            if (mc.getCameraEntity() != player) {
                mc.setCameraEntity(player);
            }
            if (cutawaySavedCamera != null) {
                mc.options.setCameraType(cutawaySavedCamera);
            }
            cutawayCamActive = false;
        }
    }

    /** builder: zero vanilla's place/break delays */
    private static void tickBuilder(Minecraft mc, LocalPlayer player) {
        if (player.getData(WitchModAttachments.BUILDER_ACTIVE) < 0) {
            return;
        }
        if (!builderReflectInit) {
            builderReflectInit = true;
            try {
                rightClickDelayField = Minecraft.class.getDeclaredField("rightClickDelay");
                rightClickDelayField.setAccessible(true);
            } catch (ReflectiveOperationException ignored) {
                rightClickDelayField = null;
            }
            try {
                destroyDelayField = net.minecraft.client.multiplayer.MultiPlayerGameMode.class.getDeclaredField("destroyDelay");
                destroyDelayField.setAccessible(true);
            } catch (ReflectiveOperationException ignored) {
                destroyDelayField = null;
            }
        }
        try {
            if (rightClickDelayField != null) {
                rightClickDelayField.setInt(mc, 0);
            }
            if (destroyDelayField != null && mc.gameMode != null) {
                destroyDelayField.setInt(mc.gameMode, 0);
            }
        } catch (ReflectiveOperationException ignored) {
            // field couldn't be written this tick, whatever
        }
    }

    /** ocean's blessing: strong forward push while swimming */
    private static void tickOceansSwim(LocalPlayer player) {
        if (player.getData(WitchModAttachments.OCEANS_ACTIVE) < 0 || !player.isInWater() || player.zza <= 0.0F) {
            return;
        }
        Vec3 v = player.getDeltaMovement();
        if (v.length() >= Config.OCEANS_MAX_SPEED.get()) {
            return;
        }
        double boost = Config.OCEANS_SWIM_BOOST.get();
        if (player.hasEffect(net.minecraft.world.effect.MobEffects.DOLPHINS_GRACE)) {
            boost *= Config.OCEANS_DOLPHIN_MULT.get();
        }
        player.setDeltaMovement(v.add(player.getLookAngle().scale(boost)));
    }

    /** berserker: an air swing is a miss and misses reset the frenzy, only the client knows it missed */
    @SubscribeEvent
    static void onBerserkerMiss(PlayerInteractEvent.LeftClickEmpty event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && player.getData(WitchModAttachments.BERSERKER_ACTIVE) >= 0) {
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new com.oliver.witchmod.network.WitchModNetwork.BerserkerMissPayload());
        }
    }

    /** forgiveness: a missed swing still lands if a mob's near the crosshair */
    @SubscribeEvent
    static void onForgivenessAssist(PlayerInteractEvent.LeftClickEmpty event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null
                || player.getData(WitchModAttachments.FORGIVENESS_ACTIVE) < 0) {
            return;
        }
        net.minecraft.world.entity.Entity target = forgivenessPick(mc, player);
        if (target != null) {
            mc.gameMode.attack(player, target);
            player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        }
    }

    /** speed: keep only a bit of the sprint fov zoom, the boost would make it huge */
    @SubscribeEvent
    static void onSpeedFov(net.neoforged.neoforge.client.event.ComputeFovModifierEvent event) {
        if (event.getPlayer().getData(WitchModAttachments.SPEED_ACTIVE) >= 0) {
            float natural = event.getNewFovModifier();
            if (natural > 1.0F) {
                event.setNewFovModifier(1.0F + (natural - 1.0F) * 0.3F);
            }
        }
    }

    /** flight: a slight fov zoom while sprint gliding */
    @SubscribeEvent
    static void onFlightFov(net.neoforged.neoforge.client.event.ComputeFovModifierEvent event) {
        if (event.getPlayer().getData(WitchModAttachments.FLIGHT_ACTIVE) >= 1
                && event.getPlayer().isFallFlying() && event.getPlayer().isSprinting()) {
            event.setNewFovModifier(event.getNewFovModifier() * Config.FLIGHT_ELYTRA_FOV.get().floatValue());
        }
    }

    private static net.minecraft.world.entity.Entity forgivenessPick(Minecraft mc, LocalPlayer player) {
        double reach = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE);
        net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
        net.minecraft.world.phys.Vec3 look = player.getViewVector(1.0F);
        net.minecraft.world.phys.Vec3 end = eye.add(look.scale(reach));
        net.minecraft.world.phys.AABB search = player.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0);
        double base = com.oliver.witchmod.Config.FORGIVENESS_HITBOX_INFLATE.get();
        net.minecraft.world.entity.Entity best = null;
        double bestD = Double.MAX_VALUE;
        for (net.minecraft.world.entity.Entity e : mc.level.getEntities(player, search,
                e -> e instanceof net.minecraft.world.entity.LivingEntity && e.isPickable() && e != player && !e.isSpectator())) {
            double inf = Math.max(base, e.getBbWidth() * 0.2);
            var hit = e.getBoundingBox().inflate(inf).clip(eye, end);
            if (hit.isPresent()) {
                double d = eye.distanceToSqr(hit.get());
                if (d < bestD) {
                    bestD = d;
                    best = e;
                }
            }
        }
        return best;
    }

    /** drives the fake load and pins your real rotation so mouse input is binned */
    private static void tickLoadingScreen(LocalPlayer player) {
        boolean wasActive = LoadingScreenState.isActive();
        LoadingScreenState.tick(player);
        if (!LoadingScreenState.isActive()) {
            return;
        }
        if (!wasActive) {
            loadingLockedYaw = player.getYRot();
            loadingLockedPitch = player.getXRot();
        }
        player.setYRot(loadingLockedYaw);
        player.setXRot(loadingLockedPitch);
        player.yHeadRot = loadingLockedYaw;
        player.yBodyRot = loadingLockedYaw;
    }

    /** bad swimmer's pull. vanilla skips fluid gravity for players client side so it has to be here */
    private static void tickBadSwimmer(LocalPlayer player) {
        boolean inLiquid = (player.isInWater() || player.isInLava())
                && player.getData(WitchModAttachments.BAD_SWIMMER_ACTIVE) >= 0;

        if (inLiquid && !player.getAbilities().flying) {
            double pull = Config.BAD_SWIMMER_CONSTANT_PULL.get();
            // dead weight synergy, drops you like a stone
            if (player.getData(WitchModAttachments.HEAVY_ACTIVE) >= 0) {
                pull *= Config.DEAD_WEIGHT_PULL_MULT.get();
            }
            if (!wasInLiquid) {
                pull += Config.BAD_SWIMMER_ENTRY_PLUNGE.get();
            }
            player.setDeltaMovement(player.getDeltaMovement().subtract(0.0, pull, 0.0));

            // no swimming pose, you never learned
            mc().options.keySprint.setDown(false);
            player.setSprinting(false);
            player.setSwimming(false);
        }
        wasInLiquid = inLiquid;
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static void tickMinorInconvenience(Minecraft mc, Window window, LocalPlayer player, boolean active) {
        if (!active) {
            if (minorSeen) {
                window.setTitle("Minecraft");
                // restore fullscreen if you had it when cast
                if (minorWasFullscreen && !window.isFullscreen()) {
                    mc.options.fullscreen().set(true);
                }
                minorSeen = false;
            }
            return;
        }

        if (!minorSeen) {
            WindowTitles.reload();    // pick up list edits without a restart
            minorWasFullscreen = window.isFullscreen();
            minorSeen = true;
            nextRenameTick = 0;
        }

        // refuse fullscreen but keep it maximised so it still fills the screen
        if (window.isFullscreen()) {
            mc.options.fullscreen().set(false);
        } else {
            // leaving fullscreen restores the old small size a frame later, so maximise again after
            boolean screensaverBouncing = player.getData(WitchModAttachments.SCREENSAVER_ACTIVE) >= 0;
            if (!screensaverBouncing && !isMaximised(window)) {
                GLFW.glfwMaximizeWindow(window.getWindow());
            }
        }

        if (tickCounter >= nextRenameTick) {
            window.setTitle(WindowTitles.pick(player.getRandom()));
            int min = Config.MINOR_RENAME_MIN.get();
            int max = Math.max(min, Config.MINOR_RENAME_MAX.get());
            nextRenameTick = tickCounter + min + player.getRandom().nextInt(max - min + 1);
        }
    }

    private static boolean isMaximised(Window window) {
        return GLFW.glfwGetWindowAttrib(window.getWindow(), GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_TRUE;
    }

    /** heavy: sink like an anchor, client side for the same reason as bad swimmer */
    private static void tickHeavyAnchor(LocalPlayer player) {
        if (player.getData(WitchModAttachments.HEAVY_ACTIVE) < 0 || player.getAbilities().flying) {
            return;
        }
        if (player.isInWater() || player.isInLava()) {
            player.setDeltaMovement(player.getDeltaMovement()
                    .subtract(0.0, Config.HEAVY_WATER_PULL.get(), 0.0));
        }
    }

    private static void tickPacingCamera(Minecraft mc, LocalPlayer player) {
        long now = mc.level.getGameTime();
        long end = player.getData(WitchModAttachments.PACING_END_TICK);
        boolean active = now < end;

        if (active && !pacingCamActive) {
            startPacing(mc, player);
        }

        if (active && pacingCamActive) {
            int elapsed = (int) (now - (end - pacingTotalTicks));
            int shot = shotEntity.length == 0 ? -1
                    : (elapsed / Config.PACING_SHOT_TICKS.get()) % shotEntity.length;
            if (shot != currentShot) {
                currentShot = shot;
                applyShot(mc, player, shot);
            }
        } else if (!active && pacingCamActive) {
            endPacing(mc, player);
        }
    }

    private static void startPacing(Minecraft mc, LocalPlayer player) {
        int focusId = player.getData(WitchModAttachments.PACING_FOCUS_ID);
        pacingFocus = focusId >= 0 ? mc.level.getEntity(focusId) : player;
        if (pacingFocus == null || !pacingFocus.isAlive()) {
            pacingFocus = player;
        }

        pacingCamActive = true;
        currentShot = -1;
        pacingTotalTicks = (int) Math.max(1, player.getData(WitchModAttachments.PACING_END_TICK) - mc.level.getGameTime());
        savedCameraType = mc.options.getCameraType();

        buildShots(mc, player);
        startTheme();
    }

    private static void endPacing(Minecraft mc, LocalPlayer player) {
        pacingCamActive = false;
        currentShot = -1;
        pacingFocus = null;
        mc.setCameraEntity(player);
        if (savedCameraType != null) {
            mc.options.setCameraType(savedCameraType);
        }
        mc.gameRenderer.shutdownEffect();
        stopTheme();
    }

    private static void applyShot(Minecraft mc, LocalPlayer player, int shot) {
        Entity entity = shotEntity[shot];
        if (entity == null || !entity.isAlive()) {
            entity = pacingFocus != null ? pacingFocus : player;
        }
        mc.setCameraEntity(entity);
        mc.options.setCameraType(shotFront[shot] ? CameraType.THIRD_PERSON_FRONT : CameraType.THIRD_PERSON_BACK);
        // riding a mob loads its vision shader, kill it
        if (!(entity instanceof Player)) {
            mc.gameRenderer.shutdownEffect();
        }
        playCutSound(player);  // a click between cuts... or, rarely, the truth
    }

    /** the first few cuts are the victim, then nearby frozen faces */
    private static void buildShots(Minecraft mc, LocalPlayer player) {
        List<Entity> entities = new ArrayList<>();
        List<Boolean> fronts = new ArrayList<>();
        List<Float> yaws = new ArrayList<>();
        List<Float> pitches = new ArrayList<>();
        List<Float> rolls = new ArrayList<>();

        float base = pacingFocus.getYRot();
        float[] orbit = {35f, 125f, 215f, 305f};
        float[] tilt = {10f, 20f, -6f, 14f};

        int victimShots = 2 + player.getRandom().nextInt(3);
        for (int i = 0; i < victimShots; i++) {
            entities.add(pacingFocus);
            fronts.add(false);
            yaws.add(base + orbit[i % orbit.length]);
            pitches.add(tilt[i % tilt.length]);
            rolls.add(dutch(player));
        }

        // shuffled so repeat loops dont look the same
        List<Entity> nearby = new ArrayList<>(mc.level.getEntitiesOfClass(LivingEntity.class,
                pacingFocus.getBoundingBox().inflate(Config.PACING_FREEZE_RADIUS.get()),
                e -> e != pacingFocus));
        nearby.sort((a, b) -> Double.compare(a.distanceToSqr(pacingFocus), b.distanceToSqr(pacingFocus)));
        int cap = Math.min(nearby.size(), Config.PACING_MAX_INVOLVED.get());
        java.util.Collections.shuffle(nearby.subList(0, cap), new java.util.Random(player.getRandom().nextLong()));
        for (int i = 0; i < cap; i++) {
            entities.add(nearby.get(i));
            fronts.add(true);
            yaws.add(Float.NaN);
            pitches.add(0f);
            rolls.add(dutch(player));
        }

        int n = entities.size();
        shotEntity = entities.toArray(new Entity[0]);
        shotFront = new boolean[n];
        shotYaw = new float[n];
        shotPitch = new float[n];
        shotRoll = new float[n];
        for (int i = 0; i < n; i++) {
            shotFront[i] = fronts.get(i);
            shotYaw[i] = yaws.get(i);
            shotPitch[i] = pitches.get(i);
            shotRoll[i] = rolls.get(i);
        }
    }

    private static float dutch(LocalPlayer player) {
        return (player.getRandom().nextBoolean() ? 1 : -1) * (4f + player.getRandom().nextFloat() * 6f);
    }

    private static void playCutSound(LocalPlayer player) {
        SoundEvent sound = player.getRandom().nextInt(Config.PACING_THE_ONE_PIECE_CHANCE.get()) == 0
                ? WitchModSounds.PACING_THE_ONE_PIECE.get()
                : WitchModSounds.PACING_CLICK.get();
        float volume = (float) (double) Config.PACING_CLICK_VOLUME.get();
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0F, volume));
    }

    private static void startTheme() {
        stopTheme();
        pacingTheme = SimpleSoundInstance.forUI(WitchModSounds.PACING_THEME.get(), 1.0F,
                (float) (double) Config.PACING_THEME_VOLUME.get());
        Minecraft.getInstance().getSoundManager().play(pacingTheme);
    }

    private static void stopTheme() {
        if (pacingTheme != null) {
            Minecraft.getInstance().getSoundManager().stop(pacingTheme);
            pacingTheme = null;
        }
    }

}
