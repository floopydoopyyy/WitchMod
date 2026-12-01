package com.oliver.witchmod.effects.blessings.puppeteer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.network.WitchModNetwork;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.blessings.puppeteer.Holds;
import com.oliver.witchmod.effects.blessings.puppeteer.Lunges;
import com.oliver.witchmod.effects.blessings.puppeteer.PuppetGroup;
import com.oliver.witchmod.effects.blessings.puppeteer.PuppetMove;
import com.oliver.witchmod.effects.blessings.puppeteer.PuppetType;
import com.oliver.witchmod.effects.blessings.puppeteer.Puppets;
import com.oliver.witchmod.effects.blessings.puppeteer.mob.EndermiteBehaviour;
import com.oliver.witchmod.effects.blessings.puppeteer.mob.HorseBehaviour;
import com.oliver.witchmod.effects.blessings.puppeteer.mob.PiglinBehaviour;
import com.oliver.witchmod.effects.blessings.puppeteer.mob.SlimeBehaviour;

import static com.oliver.witchmod.effects.blessings.puppeteer.client.PuppetCamera.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.client.PuppeteerClient.*;

/**
 * your own puppet's movement, all client side since that's where movement lives: anchoring, hops, horse leaps,
 * burrowing, lunges, dives, hovering
 */
@EventBusSubscriber(modid = WitchMod.MODID, value = Dist.CLIENT)
public final class PuppetMovement {
    private PuppetMovement() {}

    static net.minecraft.world.phys.Vec3 lungeDir;

    static long lungeFor;

    /** a lunge you ran into a wall with, stopped before the server's timer ends it */
    static long lungeStopped;

    /** sitting still on purpose (guardian beam, axolotl playing dead) */
    static boolean holdingStill(Player p) {
        if (PiglinBehaviour.bartering(p)) {
            return true;  // a piglin admiring gold is rooted
        }
        PuppetType t = PuppetType.byId(typeOf(p));
        if (t == PuppetType.KILLER_RABBIT || t == PuppetType.SILVERFISH) {
            return p.getData(WitchModAttachments.PUPPET_FUSE) > 0;
        }
        if (t == PuppetType.WOLF) {
            return p.getData(WitchModAttachments.PUPPET_FUSE) > 0 && !(p == Minecraft.getInstance().player && held);
        }
        if (t == null || (t.move() != PuppetMove.BEAM && t.move() != PuppetMove.PLAY_DEAD)) {
            return false;
        }
        return p.getData(WitchModAttachments.PUPPET_FUSE) > 0
                || (p == Minecraft.getInstance().player && held
                && p.level().getGameTime() >= p.getData(WitchModAttachments.PUPPET_ACTION_READY));
    }

    static long lungeTick(Player p) {
        long start = p.getData(WitchModAttachments.PUPPET_LUNGE_START);
        PuppetType t = PuppetType.byId(typeOf(p));
        if (start == 0L || t == null || start == lungeStopped
                || (t.move() != PuppetMove.LUNGE && t != PuppetType.PHANTOM
                && t != PuppetType.KILLER_RABBIT && t != PuppetType.WOLF && t != PuppetType.VEX && t.group() != PuppetGroup.GOAT
                && t != PuppetType.FOX && t.group() != PuppetGroup.VINDICATOR)) {
            return -1L;
        }
        long tick = p.level().getGameTime() - start;
        try {
            return tick >= 0 && tick < Lunges.lungeWindup(t) + Lunges.lungeTicks(p, t) ? tick : -1L;
        } catch (IllegalStateException e) {
            return -1L;
        }
    }

    static boolean anchored(Player p) {
        return binding(p) || holdingStill(p) || lungeTick(p) >= 0
                || com.oliver.witchmod.effects.blessings.puppeteer.mob.PandaBehaviour.rollTick(p) >= 0
                || com.oliver.witchmod.effects.blessings.puppeteer.mob.ArmadilloBehaviour.curled(p)
                || com.oliver.witchmod.effects.blessings.puppeteer.mob.SnifferBehaviour.busy(p)
                || com.oliver.witchmod.effects.blessings.puppeteer.mob.WardenBehaviour.rooted(p)
                || shulkerRooted(p) || com.oliver.witchmod.effects.blessings.puppeteer.mob.PhantomBehaviour.teleportCharging(p);
    }

    static boolean shulkerRooted(Player p) {
        if (!com.oliver.witchmod.effects.blessings.puppeteer.mob.ShulkerBehaviour.shulkerPuppet(p)) {
            return false;
        }
        try {
            return com.oliver.witchmod.Config.PUPPETEER_SHULKER_ROOTED.get();
        } catch (IllegalStateException e) {
            return true;
        }
    }

    /** vanilla's handleroll, hops at 7 / 15 / 23 */
    private static net.minecraft.world.phys.Vec3 rollDelta;
    private static long rollFor;

    static void tickRoll(Player p) {
        int t = com.oliver.witchmod.effects.blessings.puppeteer.mob.PandaBehaviour.rollTick(p);
        if (t < 0) {
            return;
        }
        long start = p.getData(WitchModAttachments.PUPPET_LUNGE_START);
        net.minecraft.world.phys.Vec3 v = p.getDeltaMovement();
        if (rollFor != start || rollDelta == null) {
            rollFor = start;
            float yaw = p.getYRot() * Mth.DEG_TO_RAD;
            double pace = com.oliver.witchmod.Config.PUPPETEER_PANDA_ROLL_SPEED.get()
                    * (p.getData(WitchModAttachments.PUPPET_DATA).getInt("Age") < 0 ? 0.5 : 1.0);
            rollDelta = new net.minecraft.world.phys.Vec3(v.x - Mth.sin(yaw) * pace, 0.0, v.z + Mth.cos(yaw) * pace);
            p.setDeltaMovement(rollDelta.add(0.0, 0.27, 0.0));
            return;
        }
        int counter = t + 1;
        if (counter != 7 && counter != 15 && counter != 23) {
            p.setDeltaMovement(rollDelta.x, v.y, rollDelta.z);
        } else {
            p.setDeltaMovement(0.0, p.onGround() ? 0.27 : v.y, 0.0);
        }
    }

    static void floatStrider(Player p) {
        if (!p.isInLava()) {
            return;
        }
        net.minecraft.core.BlockPos at = p.blockPosition();
        if (net.minecraft.world.phys.shapes.CollisionContext.of(p).isAbove(net.minecraft.world.level.block.LiquidBlock.STABLE_SHAPE, at, true)
                && !p.level().getFluidState(at.above()).is(net.minecraft.tags.FluidTags.LAVA)) {
            p.setOnGround(true);
        } else {
            p.setDeltaMovement(p.getDeltaMovement().scale(0.5).add(0.0, 0.05, 0.0));
        }
    }

    @SubscribeEvent
    static void onMovementInput(MovementInputUpdateEvent event) {
        Player p = event.getEntity();
        if (leapCharge > 0) {
            event.getInput().forwardImpulse = 0.0F;
            event.getInput().leftImpulse = 0.0F;
            event.getInput().jumping = false;
            return;
        }
        if (anchored(p)) {
            event.getInput().forwardImpulse = 0.0F;
            event.getInput().leftImpulse = 0.0F;
            event.getInput().jumping = false;
            if (binding(p)) {
                event.getInput().shiftKeyDown = false;  // only mid-possession, crouch + right click still leaves otherwise
            }
            return;
        }
        PuppetType own = PuppetType.byId(typeOf(p));
        Player steerer = own == null ? null : com.oliver.witchmod.effects.blessings.puppeteer.mob.RideSteering.steerer(p);
        if (steerer != null) {
            // a rider holding its stick drives forward, like a ridden pig
            event.getInput().forwardImpulse = 1.0F;
            event.getInput().leftImpulse = 0.0F;
            event.getInput().jumping = false;
            p.setYRot(steerer.getYRot());
            p.setYHeadRot(steerer.getYRot());
            return;
        }
        if (own != null && own.group() == PuppetGroup.HORSE) {
            horseInput(p, own, event.getInput());
            return;
        }
        if (EndermiteBehaviour.burrowed(p)) {
            event.getInput().forwardImpulse = 0.0F;
            event.getInput().leftImpulse = 0.0F;
            event.getInput().jumping = false;
            return;
        }
        PuppetType t = PuppetType.byId(typeOf(p));
        if (t != null && (t.group() == PuppetGroup.RABBIT || t.group() == PuppetGroup.SLIME)
                && !p.isInWater() && !p.isInLava() && !p.getAbilities().flying) {
            // rabbits and slimes only hop
            float forward = event.getInput().forwardImpulse;
            float left = event.getInput().leftImpulse;
            int pause = 0;
            if (t.group() == PuppetGroup.SLIME) {
                try {
                    pause = com.oliver.witchmod.Config.PUPPETEER_SLIME_HOP_PAUSE.get();  // the slime's boing... boing rhythm
                } catch (IllegalStateException ignored) {
                    // not synced yet, no pause
                }
            }
            if (p.onGround()) {
                if ((Math.abs(forward) > 0.01F || Math.abs(left) > 0.01F) && slimeGroundTicks >= pause) {
                    event.getInput().jumping = true;
                    float yaw = p.getYRot() * Mth.DEG_TO_RAD;
                    hopDir = new net.minecraft.world.phys.Vec3(-Mth.sin(yaw) * forward + Mth.cos(yaw) * left, 0.0,
                            Mth.cos(yaw) * forward + Mth.sin(yaw) * left).normalize();
                    // read sprint from the key, vanilla drops the flag on the ground with no input
                    hopSprint = Minecraft.getInstance().options.keySprint.isDown() || p.isSprinting();
                }
                event.getInput().forwardImpulse = 0.0F;
                event.getInput().leftImpulse = 0.0F;
            }
        }
    }

    static boolean hopSprint;

    static int slimeGroundTicks;

    static int horseCharge;

    public static float horseJumpProgress() {
        try {
            return horseCharge <= 0 ? 0.0F : Math.min(1.0F, horseCharge / (float) com.oliver.witchmod.Config.PUPPETEER_HORSE_JUMP_CHARGE_TICKS.get());
        } catch (IllegalStateException e) {
            return 0.0F;
        }
    }

    /** like a ridden horse, hold jump to charge a leap */
    static void horseInput(Player p, PuppetType type, net.minecraft.client.player.Input input) {
        if (p.isInWater() && type == PuppetType.SKELETON_HORSE) {
            horseCharge = 0;
            return;  // a skeleton horse just carries on underwater
        }
        if (p.isInWater()) {
            horseCharge = 0;
            input.jumping = false;
            p.setSprinting(false);
            p.setDeltaMovement(p.getDeltaMovement().add(0.0, -0.02, 0.0));
            return;
        }
        boolean holding = input.jumping;
        input.jumping = false;  // never a plain player jump
        if (holding && p.onGround()) {
            horseCharge += Holds.chargeStep(p);  // dexterous fills it quicker
            return;
        }
        if (!holding && horseCharge > 0) {
            int full;
            double strength;
            try {
                full = com.oliver.witchmod.Config.PUPPETEER_HORSE_JUMP_CHARGE_TICKS.get();
                strength = HorseBehaviour.horseJump(type);
            } catch (IllegalStateException e) {
                horseCharge = 0;
                return;
            }
            float scale = horseCharge >= full ? 1.0F : 0.4F + 0.4F * horseCharge / (float) full;
            horseCharge = 0;
            if (!p.onGround()) {
                return;
            }
            net.minecraft.world.phys.Vec3 v = p.getDeltaMovement();
            double fx = 0.0;
            double fz = 0.0;
            if (input.forwardImpulse > 0.0F) {
                float yaw = p.getYRot() * Mth.DEG_TO_RAD;
                fx = -0.4 * Mth.sin(yaw) * scale;
                fz = 0.4 * Mth.cos(yaw) * scale;
            }
            p.setDeltaMovement(v.x + fx, strength * scale, v.z + fz);
            p.hasImpulse = true;
            p.level().playLocalSound(p.getX(), p.getY(), p.getZ(), net.minecraft.sounds.SoundEvents.HORSE_JUMP,
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.4F, 1.0F, false);
        }
        if (!p.onGround()) {
            horseCharge = 0;
        }
    }

    static net.minecraft.world.phys.Vec3 hopDir;

    @SubscribeEvent
    static void onHop(net.neoforged.neoforge.event.entity.living.LivingEvent.LivingJumpEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getEntity() != mc.player || hopDir == null) {
            return;
        }
        PuppetType t = PuppetType.byId(typeOf(mc.player));
        if (t == null || (t.group() != PuppetGroup.RABBIT && t.group() != PuppetGroup.SLIME)) {
            hopDir = null;
            return;
        }
        double speed;
        double lift;
        try {
            if (t.group() == PuppetGroup.SLIME) {
                // bigger slimes bound further, magma cubes higher
                int size = SlimeBehaviour.slimeSize(mc.player);
                boolean magma = t == PuppetType.MAGMA_CUBE;
                speed = (magma ? com.oliver.witchmod.Config.PUPPETEER_MAGMA_CUBE_HOP_SPEED : com.oliver.witchmod.Config.PUPPETEER_SLIME_HOP_SPEED).get()
                        * (1.0 + 0.1 * size);
                lift = magma ? com.oliver.witchmod.Config.PUPPETEER_MAGMA_CUBE_HOP_LIFT.get() + 0.1 * size
                        : com.oliver.witchmod.Config.PUPPETEER_SLIME_HOP_LIFT.get();
            } else {
                boolean killer = t == PuppetType.KILLER_RABBIT;
                speed = (killer ? com.oliver.witchmod.Config.PUPPETEER_KILLER_RABBIT_HOP_SPEED : com.oliver.witchmod.Config.PUPPETEER_RABBIT_HOP_SPEED).get();
                lift = (killer ? com.oliver.witchmod.Config.PUPPETEER_KILLER_RABBIT_HOP_LIFT : com.oliver.witchmod.Config.PUPPETEER_RABBIT_HOP_LIFT).get();
                if (hopSprint) {
                    speed *= com.oliver.witchmod.Config.PUPPETEER_RABBIT_SPRINT_HOP.get();
                }
            }
        } catch (IllegalStateException e) {
            return;
        }
        net.minecraft.world.phys.Vec3 v = mc.player.getDeltaMovement();
        // a movement hop is low, the jump key gives the full jump
        double up = mc.options.keyJump.isDown() ? Math.max(v.y, lift) : lift;
        mc.player.setDeltaMovement(hopDir.x * speed, up, hopDir.z * speed);
        hopDir = null;
    }

    /** a burrowing endermite steers here, movement's client side */
    static void tickBurrow(Minecraft mc) {
        Player p = mc.player;
        if (p == null || !EndermiteBehaviour.burrowed(p) || mc.screen != null) {
            return;
        }
        double speed;
        try {
            speed = com.oliver.witchmod.Config.PUPPETEER_ENDERMITE_BURROW_SPEED.get();
        } catch (IllegalStateException e) {
            return;
        }
        int forward = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
        int strafe = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
        int rise = (mc.options.keyJump.isDown() ? 1 : 0) - (mc.options.keyShift.isDown() ? 1 : 0);
        float yaw = p.getYRot() * Mth.DEG_TO_RAD;
        net.minecraft.world.phys.Vec3 side = new net.minecraft.world.phys.Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw));
        net.minecraft.world.phys.Vec3 v;
        if (EndermiteBehaviour.inEarth(p)) {
            v = p.getLookAngle().scale(forward).add(side.scale(strafe)).add(0.0, rise, 0.0);
            v = v.lengthSqr() > 1.0E-4 ? v.normalize().scale(speed) : net.minecraft.world.phys.Vec3.ZERO;
        } else {
            net.minecraft.world.phys.Vec3 flat = new net.minecraft.world.phys.Vec3(-Mth.sin(yaw) * forward, 0.0, Mth.cos(yaw) * forward)
                    .add(side.scale(strafe));
            flat = flat.lengthSqr() > 1.0E-4 ? flat.normalize().scale(speed * 0.5) : net.minecraft.world.phys.Vec3.ZERO;
            v = new net.minecraft.world.phys.Vec3(flat.x, Math.max(-1.0, p.getDeltaMovement().y - 0.08), flat.z);
        }
        p.setDeltaMovement(v);
        p.resetFallDistance();
    }

    static void tickLunge(Player p, @org.jetbrains.annotations.Nullable PuppetType type) {
        long tick = lungeTick(p);
        if (tick < 0 || type == null) {
            lungeDir = null;
            return;
        }
        long start = p.getData(WitchModAttachments.PUPPET_LUNGE_START);
        net.minecraft.world.phys.Vec3 v = p.getDeltaMovement();
        if (type == PuppetType.VEX && tick < Lunges.lungeWindup(type)) {
            p.setDeltaMovement(v.x * 0.2, v.y * 0.4, v.z * 0.2);  // the giggle charge, hover in place
            return;
        }
        if (type == PuppetType.PHANTOM || type == PuppetType.VEX) {
            dive(p, type, start, tick);  // a 3d dash that follows your look
            return;
        }
        if (tick < Lunges.lungeWindup(type)) {
            p.setDeltaMovement(v.x * 0.3, v.y, v.z * 0.3);
            return;
        }
        net.minecraft.world.phys.Vec3 look = p.getLookAngle();
        net.minecraft.world.phys.Vec3 want = new net.minecraft.world.phys.Vec3(look.x, 0.0, look.z);
        want = want.lengthSqr() < 1.0E-4 ? new net.minecraft.world.phys.Vec3(0.0, 0.0, 1.0) : want.normalize();
        if (lungeDir == null || lungeFor != start) {
            lungeDir = want;
            lungeFor = start;
        } else {
            double have = Math.atan2(lungeDir.z, lungeDir.x);
            double diff = Mth.wrapDegrees((Math.atan2(want.z, want.x) - have) * Mth.RAD_TO_DEG);
            double turn = Mth.clamp(diff, -Lunges.lungeTurn(type), Lunges.lungeTurn(type)) * Mth.DEG_TO_RAD;
            lungeDir = new net.minecraft.world.phys.Vec3(Math.cos(have + turn), 0.0, Math.sin(have + turn));
            if (p.horizontalCollision && tick > Lunges.lungeWindup(type) + 2) {
                lungeStopped = start;  // ran into a wall
                lungeDir = null;
                return;
            }
        }
        double speed = Lunges.lungeSpeed(p, type);
        p.setDeltaMovement(lungeDir.x * speed, v.y, lungeDir.z * speed);
    }

    /** the phantom's dive: follows your look but only turns a few degrees a tick */
    static void dive(Player p, PuppetType type, long start, long tick) {
        net.minecraft.world.phys.Vec3 want = p.getLookAngle().normalize();
        if (type == PuppetType.PHANTOM) {
            want = diveAssist(p, want);
        }
        if (lungeDir == null || lungeFor != start) {
            lungeDir = want;
            lungeFor = start;
        } else {
            double max = Lunges.lungeTurn(type) * Mth.DEG_TO_RAD;
            double angle = Math.acos(Mth.clamp(lungeDir.dot(want), -1.0, 1.0));
            if (angle > 1.0E-4) {
                // slerp toward the look, capped at the turn rate
                double f = Math.min(1.0, max / angle);
                lungeDir = lungeDir.scale(Math.sin((1.0 - f) * angle)).add(want.scale(Math.sin(f * angle)))
                        .scale(1.0 / Math.sin(angle)).normalize();
            }
            if ((p.onGround() || p.horizontalCollision) && tick > 2) {
                lungeStopped = start;
                lungeDir = null;
                return;
            }
        }
        double speed = Lunges.lungeSpeed(type) * (1.0 + 0.5 * Math.max(0.0, -lungeDir.y));
        if (type == PuppetType.PHANTOM && lungeDir.y > 0.0) {
            // climbing is hard work, slower going up
            double penalty;
            try {
                penalty = com.oliver.witchmod.Config.PUPPETEER_PHANTOM_DIVE_UP_PENALTY.get();
            } catch (IllegalStateException e) {
                penalty = 0.0;
            }
            speed *= 1.0 - penalty * Math.min(1.0, lungeDir.y * 2.0);
        }
        p.setDeltaMovement(lungeDir.scale(speed));
    }

    /** bends toward whatever's alive ahead of it */
    static net.minecraft.world.phys.Vec3 diveAssist(Player p, net.minecraft.world.phys.Vec3 look) {
        double cone;
        try {
            cone = Math.cos(Math.toRadians(com.oliver.witchmod.Config.PUPPETEER_PHANTOM_DIVE_ASSIST_DEGREES.get()));
        } catch (IllegalStateException e) {
            return look;
        }
        net.minecraft.world.phys.Vec3 eye = p.getEyePosition();
        net.minecraft.world.phys.Vec3 best = null;
        double bestDot = cone;
        for (net.minecraft.world.entity.Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(40.0),
                e -> e instanceof net.minecraft.world.entity.LivingEntity l && l.isAlive() && !l.isSpectator())) {
            net.minecraft.world.phys.Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length();
            if (dist < 1.0E-3 || dist > 40.0) {
                continue;
            }
            double dot = to.scale(1.0 / dist).dot(look);
            if (dot > bestDot) {
                bestDot = dot;
                best = to.scale(1.0 / dist);
            }
        }
        return best == null ? look : look.add(best).normalize();
    }

    /** your puppet's movement each tick: flight, swimming dives, the blaze's slow fall and so on */
    static int leapCharge;

    /** breeze: hold jump to draw breath, let go to launch */
    static void tickLeap(Minecraft mc, @org.jetbrains.annotations.Nullable PuppetType own) {
        Player p = mc.player;
        boolean jumpHeld = mc.options.keyJump.isDown() && mc.screen == null;
        if (own != PuppetType.BREEZE) {
            leapCharge = 0;
            return;
        }
        int full;
        double low;
        double high;
        try {
            full = Math.max(1, com.oliver.witchmod.Config.PUPPETEER_BREEZE_LEAP_CHARGE_TICKS.get());
            low = com.oliver.witchmod.Config.PUPPETEER_BREEZE_LEAP_MIN.get();
            high = com.oliver.witchmod.Config.PUPPETEER_BREEZE_LEAP_MAX.get();
        } catch (IllegalStateException e) {
            return;
        }
        if (jumpHeld && p.onGround()) {
            if (leapCharge == 0) {
                WitchModNetwork.sendPuppetJump(0, 0);
            }
            leapCharge = Math.min(full, leapCharge + 1);
        } else if (leapCharge > 0) {
            float share = leapCharge / (float) full;
            net.minecraft.world.phys.Vec3 look = p.getLookAngle().multiply(1.0, 0.0, 1.0);
            net.minecraft.world.phys.Vec3 ahead = look.lengthSqr() < 1.0E-4 ? net.minecraft.world.phys.Vec3.ZERO : look.normalize().scale(0.25 + 0.5 * share);
            p.setDeltaMovement(ahead.x, low + (high - low) * share, ahead.z);
            WitchModNetwork.sendPuppetJump(1, leapCharge);
            leapCharge = 0;
        }
    }

    static void tickHover(Minecraft mc, @org.jetbrains.annotations.Nullable PuppetType own) {
        Player p = mc.player;
        boolean hovering = (own == PuppetType.BREEZE || own == PuppetType.ELDER_GUARDIAN) && !p.onGround() && !p.isInWater()
                && p.getData(com.oliver.witchmod.data.WitchModAttachments.PUPPET_FUSE) > 0 && !p.getAbilities().flying;
        if (own == PuppetType.PHANTOM && com.oliver.witchmod.effects.blessings.puppeteer.mob.PhantomBehaviour.teleportCharging(p)) {
            p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);  // gathering a teleport, dead still in the air
            return;
        }
        if (hovering) {
            net.minecraft.world.phys.Vec3 v = p.getDeltaMovement();
            p.setDeltaMovement(v.x * 0.85, v.y > 0.0 ? v.y * 0.7 : v.y * 0.2, v.z * 0.85);
            p.resetFallDistance();
        }
    }

    static void tickLocal(Minecraft mc, @org.jetbrains.annotations.Nullable PuppetType own) {
        tickLeap(mc, own);
        tickHover(mc, own);
        // vex and allay cant sprint fly, it'd double their speed
        if ((own == PuppetType.VEX || own == PuppetType.ALLAY) && mc.player.getAbilities().flying && mc.player.isSprinting()) {
            mc.player.setSprinting(false);
        }
        // mobs that never land cant walk, vanilla drops survival flight on the ground so re-assert it
        if (com.oliver.witchmod.effects.blessings.puppeteer.Puppets.permanentFlier(mc.player) && mc.player.getAbilities().mayfly
                && !mc.player.getAbilities().flying) {
            mc.player.getAbilities().flying = true;
            mc.player.onUpdateAbilities();
        }
        // puppets never enter swimming mode (the camera would move), so swimmers get their dive here
        if (Puppets.swimmer(own) && mc.player.isInWater() && mc.player.input.forwardImpulse > 0.0F) {
            double lookY = mc.player.getLookAngle().y;
            double rate = lookY < -0.2 ? 0.085 : 0.06;
            net.minecraft.world.phys.Vec3 v = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(v.x, v.y + (lookY - v.y) * rate, v.z);
        }
        if ((own == PuppetType.BLAZE || own == PuppetType.PARROT) && !mc.player.getAbilities().flying && !mc.player.onGround()
                && mc.player.getDeltaMovement().y < 0.0) {
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().multiply(1.0, 0.6, 1.0));
        }
        if (mc.player.onGround()) {
            slimeGroundTicks++;
        } else {
            slimeGroundTicks = 0;
        }
        tickBurrow(mc);
        tickLunge(mc.player, own);
        if (own == PuppetType.PANDA) {
            tickRoll(mc.player);
        } else if (own == PuppetType.STRIDER) {
            floatStrider(mc.player);
        }
        if (holdingStill(mc.player)) {
            // sit dead still, no drift, just gravity on land
            net.minecraft.world.phys.Vec3 v = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(0.0, mc.player.isInWater() ? 0.0 : Math.min(v.y, 0.0), 0.0);
        }
    }

    static void reset() {
        lungeDir = null;
    }
}
