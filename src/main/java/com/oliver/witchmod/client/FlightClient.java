package com.oliver.witchmod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.network.WitchModNetwork;

/**
 * flight, client half. hold jump to rise, sprint to glide forward. tells the server which mode you're in so it can
 * drain energy
 */
@EventBusSubscriber(modid = WitchMod.MODID, value = Dist.CLIENT)
public final class FlightClient {
    private static int lastMode;       // 0 none / 1 rise / 2 glide
    private static int risingTicks;
    private static int jumpHeldTicks;
    private static int fullIdleTicks;

    private FlightClient() {}

    public static boolean barHidden() {
        return fullIdleTicks > 40;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        int active = player.getData(WitchModAttachments.FLIGHT_ACTIVE);
        if (active < 1) {
            if (lastMode != 0) {
                PacketDistributor.sendToServer(new WitchModNetwork.FlightRisePayload(0));
                lastMode = 0;
            }
            risingTicks = 0;
            fullIdleTicks = 0;
            return;
        }
        // a bat disguise flies creatively, flight backs off and lets it
        if (player.getAbilities().flying) {
            if (lastMode != 0) {
                PacketDistributor.sendToServer(new WitchModNetwork.FlightRisePayload(0));
                lastMode = 0;
            }
            risingTicks = 0;
            return;
        }
        long now = player.level().getGameTime();
        boolean locked = now < player.getData(WitchModAttachments.FLIGHT_LOCKOUT_END);
        float energy = player.getData(WitchModAttachments.FLIGHT_ENERGY);
        // jump has to be held past a threshold, a tap's just a jump
        if (mc.options.keyJump.isDown()) {
            jumpHeldTicks++;
        } else {
            jumpHeldTicks = 0;
        }
        // 2 = depleted, cant rise till it refills
        boolean canFly = active == 1 && energy > 0.0F && !locked && !player.isSpectator();
        boolean jumpHeld = jumpHeldTicks >= Config.FLIGHT_HOLD_TICKS.get();
        boolean rising = canFly && jumpHeld;
        boolean elytra = player.isFallFlying() && canFly;
        boolean activeElytra = elytra && (jumpHeld || player.isSprinting());

        if (energy >= 1.0F && !rising && !activeElytra) {
            fullIdleTicks++;
        } else {
            fullIdleTicks = 0;
        }

        int mode = 0;
        double max = Config.FLIGHT_RISE_SPEED.get();
        int accel = Math.max(1, Config.FLIGHT_ACCEL_TICKS.get());
        if (elytra) {
            // adds to the elytra rather than overriding it, small extra lift
            Vec3 v = player.getDeltaMovement();
            Vec3 look = player.getLookAngle();
            boolean sprint = player.isSprinting();
            double lift = 0.0;
            if (jumpHeld) {
                risingTicks++;
                double frac = Math.min(1.0, risingTicks / (double) accel);
                lift = max * (0.22 + 0.78 * frac) * Config.FLIGHT_ELYTRA_LIFT_MULT.get();
            } else {
                risingTicks = 0;
            }
            double push = sprint ? Config.FLIGHT_ELYTRA_SPRINT_SPEED.get() : 0.0;
            if (lift != 0.0 || push != 0.0) {
                player.setDeltaMovement(v.x + look.x * push, v.y + lift, v.z + look.z * push);
            }
            mode = sprint ? 2 : (jumpHeld ? 1 : 0);
        } else if (rising) {
            risingTicks++;
            double frac = Math.min(1.0, risingTicks / (double) accel);
            double rise = max * (0.22 + 0.78 * frac);  // slow start, full after ~1s
            Vec3 v = player.getDeltaMovement();
            boolean moveKey = mc.options.keyUp.isDown() || mc.options.keyDown.isDown()
                    || mc.options.keyLeft.isDown() || mc.options.keyRight.isDown();
            if (player.isSprinting() && moveKey) {
                // sprint + a movement key trades rise for a fast glide
                mode = 2;
                rise *= Config.FLIGHT_SPRINT_RISE_MULT.get();
                Vec3 look = player.getLookAngle();
                Vec3 flat = new Vec3(look.x, 0.0, look.z);
                if (flat.lengthSqr() > 1.0e-4) {
                    flat = flat.normalize();
                }
                double h = Config.FLIGHT_SPRINT_HORIZONTAL.get();
                player.setDeltaMovement(flat.x * h, rise, flat.z * h);
            } else {
                mode = 1;
                player.setDeltaMovement(v.x, rise, v.z);
            }
            player.resetFallDistance();
        } else {
            risingTicks = 0;
        }
        if (mode != lastMode) {
            PacketDistributor.sendToServer(new WitchModNetwork.FlightRisePayload(mode));
            lastMode = mode;
        }
    }
}
