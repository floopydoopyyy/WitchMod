package com.oliver.witchmod.effects.blessings.puppeteer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.effects.blessings.puppeteer.mob.WardenBehaviour;

/**
 * the warden's sonar. the world's only ever a dim outline up close, what lights it up is sound: waves rolling out a
 * block at a time from footsteps, sounds, your heartbeat, sniffs and roars. this keeps the waves and feeds them to the
 * sight shader, plus copies the depth buffer it needs
 */
@EventBusSubscriber(modid = WitchMod.MODID, value = Dist.CLIENT)
public final class WardenSonar {
    private WardenSonar() {}

    private static final int SLOTS = 8;

    /**
     * a wave: radius start + speed * age up to max (negative speed closes in), a band with a fading trail, for life
     * ticks. a cone (a sniff) lights only inside it. rank decides who gets a slot when there's too many
     */
    record Ping(Vec3 origin, float born, float start, float speed, float max, float width, float trail, float life,
                float r, float g, float b, float strength, int rank, Vec3 coneDir, float coneCos, boolean scan) {
        float age(float time) {
            return time - born;
        }

        float radius(float time) {
            return Mth.clamp(start + speed * Math.max(0.0F, age(time)), 0.0F, max);
        }

        float power(float time) {
            float t = age(time) / life;
            if (t < 0.0F || t >= 1.0F) {
                return 0.0F;
            }
            float in = Math.min(1.0F, age(time) / 2.0F);
            return strength * in * (1.0F - t * t);
        }
    }

    private static final List<Ping> PINGS = new ArrayList<>();

    /** roared over, they show pale for a bit */
    static final Map<Integer, Long> ECHOED = new HashMap<>();

    private static long roarAt = Long.MIN_VALUE / 2;
    private static long sniffAt = Long.MIN_VALUE / 2;
    private static float sniffShare;

    /** the shader's targets: level depth, and the sense fx for the bloom */
    private static final String DEPTH = "sonar_depth";
    private static final String FX = "sonar_fx";

    private static java.lang.reflect.Field passesField;
    private static boolean broken;

    // pings, from what the warden senses

    private static float now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0.0F : mc.level.getGameTime() + mc.getTimer().getGameTimeDeltaPartialTick(false);
    }

    private static void add(Ping p) {
        PINGS.add(p);
        if (PINGS.size() > 96) {
            PINGS.remove(0);
        }
    }

    private static Ping ring(Vec3 at, float max, float speed, float width, float trail, float life, float r, float g, float b,
                             float strength, int rank) {
        return new Ping(at, now(), 0.0F, speed, max, width, trail, life, r, g, b, strength, rank, Vec3.ZERO, -2.0F, false);
    }

    static void step(Vec3 at, boolean marked, boolean sprint) {
        float r = marked ? 1.0F : 0.32F;
        float g = marked ? 0.16F : 0.78F;
        float b = marked ? 0.12F : 1.0F;
        add(ring(at, sprint ? 2.5F : 1.6F, sprint ? 0.3F : 0.22F, 0.6F, 0.6F, 14.0F, r, g, b, sprint ? 0.7F : 0.42F, 2));
    }

    static void sound(Vec3 at, int weight, boolean marked) {
        if (marked) {
            add(ring(at, 4.5F, 0.4F, 0.8F, 1.2F, 22.0F, 1.0F, 0.18F, 0.12F, 0.9F, 3));
        } else if (weight >= 2) {
            add(ring(at, 5.0F, 0.4F, 0.9F, 1.2F, 24.0F, 0.88F, 0.97F, 1.0F, 0.9F, 3));
        } else if (weight == 1) {
            add(ring(at, 2.8F, 0.3F, 0.6F, 0.8F, 18.0F, 0.4F, 0.78F, 1.0F, 0.55F, 2));
        } else {
            add(ring(at, 1.8F, 0.25F, 0.5F, 0.5F, 14.0F, 0.3F, 0.48F, 0.85F, 0.28F, 1));
        }
    }

    static void heartbeat(Vec3 feet, float share) {
        float lo;
        float hi;
        try {
            lo = com.oliver.witchmod.Config.PUPPETEER_WARDEN_HEART_REACH_MIN.get().floatValue();
            hi = com.oliver.witchmod.Config.PUPPETEER_WARDEN_HEART_REACH_MAX.get().floatValue();
        } catch (IllegalStateException e) {
            lo = 3.5F;
            hi = 10.0F;
        }
        float reach = Mth.lerp(share, lo, hi);
        if (reach <= 1.5F) {
            return;
        }
        // calm: short and deep blue, racing: wider and violet. same travel time either way
        float r = Mth.lerp(share, 0.16F, 0.55F);
        float g = Mth.lerp(share, 0.42F, 0.25F);
        add(new Ping(feet, now(), 1.2F, (reach - 1.2F) / 12.0F, reach, 0.9F, 1.4F, 16.0F, r, g, 1.0F, 0.2F + 0.1F * share, 1,
                Vec3.ZERO, -2.0F, false));
    }

    static void gather(Vec3 feet, float share) {
        add(new Ping(feet, now(), 9.0F + 3.0F * share, -0.6F, 14.0F, 0.9F, 2.0F, 18.0F, 0.45F, 0.75F, 1.0F,
                0.25F + 0.45F * share, 4, Vec3.ZERO, -2.0F, false));
    }

    static void roar(Vec3 feet) {
        float scan;
        try {
            scan = com.oliver.witchmod.Config.PUPPETEER_WARDEN_ROAR_SCAN_RADIUS.get().floatValue();
        } catch (IllegalStateException e) {
            scan = 40.0F;
        }
        if (scan <= 0.0F) {
            return;
        }
        float speed = 1.35F;
        float life = scan / speed + 26.0F;
        float t = now();
        add(new Ping(feet, t, 1.5F, speed, scan, 2.2F, 5.0F, life, 0.62F, 0.9F, 1.0F, 1.25F, 6, Vec3.ZERO, -2.0F, true));
        PuppetCamera.kick(1.3F);  // the force of it
        add(new Ping(feet, t + 9.0F, 0.0F, speed * 0.85F, scan * 0.8F, 1.4F, 3.0F, life, 0.3F, 0.55F, 1.0F, 0.55F, 5, Vec3.ZERO,
                -2.0F, false));
        roarAt = Minecraft.getInstance().level.getGameTime();
    }

    static void lock(Vec3 at) {
        add(ring(at, 6.0F, 0.5F, 0.9F, 1.5F, 22.0F, 1.0F, 0.15F, 0.1F, 1.0F, 5));
        add(new Ping(at, now() + 6.0F, 0.0F, 0.4F, 4.0F, 0.6F, 0.8F, 18.0F, 1.0F, 0.35F, 0.25F, 0.6F, 4, Vec3.ZERO, -2.0F, false));
    }

    static void sniff(Vec3 eye, Vec3 look, float range, float angle, float share) {
        float speed = Math.max(0.5F, range / 14.0F);
        add(new Ping(eye, now(), 0.0F, speed, range, 1.6F, 7.0F, range / speed + 30.0F, 0.25F, 1.0F, 0.8F, 1.0F, 5,
                look.normalize(), Mth.cos(angle * Mth.DEG_TO_RAD), false));
        sniffAt = Minecraft.getInstance().level.getGameTime();
        sniffShare = share;
    }

    // how far you see

    static float roarOpen(float pt) {
        Minecraft mc = Minecraft.getInstance();
        int ticks;
        try {
            ticks = com.oliver.witchmod.Config.PUPPETEER_WARDEN_ROAR_SCAN_TICKS.get();
        } catch (IllegalStateException e) {
            ticks = 120;
        }
        float t = (mc.level.getGameTime() - roarAt + pt) / Math.max(1, ticks);
        if (t < 0.0F || t >= 1.0F) {
            return 0.0F;
        }
        return t < 0.08F ? t / 0.08F : 1.0F - (t - 0.08F) / 0.92F * ((t - 0.08F) / 0.92F);
    }

    /** roar and sniff opened sight, a bit while a roar winds up too */
    static float extraSight(float pt) {
        Minecraft mc = Minecraft.getInstance();
        Player me = mc.player;
        float roarSight;
        float sniffSight;
        int sniffTicks;
        try {
            roarSight = com.oliver.witchmod.Config.PUPPETEER_WARDEN_ROAR_SCAN_SIGHT.get().floatValue();
            sniffSight = com.oliver.witchmod.Config.PUPPETEER_WARDEN_SNIFF_SCAN_SIGHT.get().floatValue();
            sniffTicks = com.oliver.witchmod.Config.PUPPETEER_WARDEN_SNIFF_SCAN_TICKS.get();
        } catch (IllegalStateException e) {
            return 0.0F;
        }
        float extra = roarSight * roarOpen(pt);
        float s = (mc.level.getGameTime() - sniffAt + pt) / Math.max(1, sniffTicks);
        if (s >= 0.0F && s < 1.0F) {
            extra = Math.max(extra, sniffSight * (0.4F + 0.6F * sniffShare) * (1.0F - s * s));
        }
        if (WardenBehaviour.state(me) == WardenBehaviour.ROAR_WINDUP) {
            extra = Math.max(extra, 0.15F * roarSight * WardenBehaviour.hudProgress(me));  // builds as it draws breath
        } else if (WardenBehaviour.state(me) == WardenBehaviour.SNIFFING) {
            extra = Math.max(extra, 0.3F * sniffSight * WardenBehaviour.hudProgress(me));
        }
        return extra;
    }

    // every tick

    private static int lastState = -1;
    private static long lastGather;

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !WardenSenses.active()) {
            PINGS.clear();
            ECHOED.clear();
            lastState = -1;
            return;
        }
        Player me = mc.player;
        long tick = mc.level.getGameTime();
        float time = tick;
        PINGS.removeIf(p -> p.age(time) > p.life());
        ECHOED.values().removeIf(t -> t <= tick);
        int state = WardenBehaviour.state(me);
        if (state == WardenBehaviour.ROARING && lastState != WardenBehaviour.ROARING && lastState != -1) {
            roar(me.position());
        }
        if (state == WardenBehaviour.ROAR_WINDUP && tick - lastGather >= 14) {
            lastGather = tick;
            gather(me.position(), WardenBehaviour.hudProgress(me));
        }
        lastState = state;
        // a roar's wave shows anything it rolls over, briefly
        for (Ping p : PINGS) {
            if (!p.scan()) {
                continue;
            }
            float r0 = p.radius(time - 1.0F);
            float r1 = p.radius(time);
            if (r1 <= r0) {
                continue;
            }
            for (Entity e : mc.level.getEntities(me, new net.minecraft.world.phys.AABB(p.origin(), p.origin()).inflate(r1 + 1.0),
                    e -> e instanceof LivingEntity l && l.isAlive() && !l.isSpectator())) {
                double d = e.position().distanceTo(p.origin());
                if (d >= r0 - 1.0 && d <= r1 + 0.5) {
                    ECHOED.put(e.getId(), tick + 50L);
                }
            }
        }
    }

    // every frame

    /** whether the fx go to the shader's target this frame, else wardenfx draws them on the world */
    static boolean routed() {
        return chain() != null;
    }

    private static PostChain chain() {
        if (broken || !WardenSenses.shaderRunning()) {
            return null;
        }
        PostChain c = WardenSenses.sightChain();
        return c != null && c.getTempTarget(DEPTH) != null && c.getTempTarget(FX) != null ? c : null;
    }

    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        PostChain chain = chain();
        if (chain == null || mc.player == null || mc.level == null) {
            return;
        }
        try {
            RenderTarget main = mc.getMainRenderTarget();
            RenderTarget depth = chain.getTempTarget(DEPTH);
            if (main.isStencilEnabled() && !depth.isStencilEnabled()) {
                depth.enableStencil();  // the depth formats have to match to copy
            }
            depth.copyDepthFrom(main);
            RenderTarget fx = chain.getTempTarget(FX);
            fx.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
            fx.clear(Minecraft.ON_OSX);
            fx.bindWrite(true);
            float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            WardenFx.draw(mc, event.getCamera(), new Matrix4f(event.getModelViewMatrix()), pt);
            main.bindWrite(true);
            uniforms(mc, chain, event, pt);
        } catch (Throwable t) {
            broken = true;  // never again this session, wardenfx goes back to drawing on the world
            WitchMod.LOGGER.warn("warden sonar couldn't run, falling back", t);
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<PostPass> passes(PostChain chain) throws ReflectiveOperationException {
        if (passesField == null) {
            passesField = PostChain.class.getDeclaredField("passes");
            passesField.setAccessible(true);
        }
        return (List<PostPass>) passesField.get(chain);
    }

    private static void uniforms(Minecraft mc, PostChain chain, RenderLevelStageEvent event, float pt) throws ReflectiveOperationException {
        Matrix4f proj = event.getProjectionMatrix();
        float tanFov = 1.0F / proj.m11();
        float aspect = proj.m11() / proj.m00();
        Matrix4f view = event.getModelViewMatrix();
        Vec3 cam = event.getCamera().getPosition();
        float time = mc.level.getGameTime() + pt;
        List<Ping> live = new ArrayList<>();
        for (Ping p : PINGS) {
            if (p.power(time) > 0.003F) {
                live.add(p);
            }
        }
        Ping preview = sniffPreview(mc.player, pt, time);
        if (preview != null) {
            live.add(preview);
        }
        live.sort(Comparator.comparingDouble((Ping p) -> -(p.rank() * 4.0 + p.power(time)
                - p.origin().distanceTo(cam) * 0.02)));
        Vec3 coneDir = null;
        float pulse = (float) com.oliver.witchmod.ClientConfig.wardenPulseStrength();
        Matrix4f toWorld = new Matrix4f(view).invert();
        for (PostPass pass : passes(chain)) {
            var effect = pass.getEffect();
            // the inverse view rotation and the camera mod 16, so the shader can find each pixel's block
            effect.safeGetUniform("ViewX").set(toWorld.m00(), toWorld.m01(), toWorld.m02(), 0.0F);
            effect.safeGetUniform("ViewY").set(toWorld.m10(), toWorld.m11(), toWorld.m12(), 0.0F);
            effect.safeGetUniform("ViewZ").set(toWorld.m20(), toWorld.m21(), toWorld.m22(), 0.0F);
            effect.safeGetUniform("CamFrac").set((float) (cam.x - Math.floor(cam.x / 16.0) * 16.0),
                    (float) (cam.y - Math.floor(cam.y / 16.0) * 16.0), (float) (cam.z - Math.floor(cam.z / 16.0) * 16.0), 0.0F);
            effect.safeGetUniform("Near").set(0.05F);
            effect.safeGetUniform("Far").set(mc.gameRenderer.getDepthFar());
            effect.safeGetUniform("TanFov").set(tanFov);
            effect.safeGetUniform("Aspect").set(aspect);
            effect.safeGetUniform("Sight").set(WardenSenses.sightReach(pt));
            effect.safeGetUniform("Scan").set(roarOpen(pt));
            for (int i = 0; i < SLOTS; i++) {
                if (i >= live.size()) {
                    effect.safeGetUniform("PingC" + i).set(0.0F, 0.0F, 0.0F, 0.0F);
                    continue;
                }
                Ping p = live.get(i);
                effect.safeGetUniform("PingP" + i).set((float) (p.origin().x - cam.x), (float) (p.origin().y - cam.y),
                        (float) (p.origin().z - cam.z), p.radius(time));
                effect.safeGetUniform("PingC" + i).set(p.r(), p.g(), p.b(), p.power(time) * pulse);
                effect.safeGetUniform("PingS" + i).set(p.width(), p.trail(), p.coneCos(), p.speed() < 0.0F ? 1.0F : 0.0F);
                if (p.coneCos() > -1.5F && coneDir == null) {
                    coneDir = p.coneDir();
                }
            }
            Vec3 d = coneDir == null ? new Vec3(0.0, 1.0, 0.0) : coneDir;
            effect.safeGetUniform("ConeDir").set((float) d.x, (float) d.y, (float) d.z, 0.0F);
            Ping shock = null;
            for (Ping p : live) {
                if (p.scan() && (shock == null || p.power(time) > shock.power(time))) {
                    shock = p;
                }
            }
            if (shock == null) {
                effect.safeGetUniform("ShockC").set(0.0F, 1.0F, 0.0F, 0.0F);
            } else {
                effect.safeGetUniform("ShockP").set((float) (shock.origin().x - cam.x), (float) (shock.origin().y - cam.y),
                        (float) (shock.origin().z - cam.z), shock.radius(time));
                // bends hardest early, eases as it spreads
                float spread = shock.radius(time) / Math.max(1.0F, shock.max());
                effect.safeGetUniform("ShockC").set(shock.power(time) * (1.0F - 0.7F * spread), 1.6F, 0.0F, 0.0F);
            }
        }
    }

    private static Ping sniffPreview(Player me, float pt, float time) {
        if (WardenBehaviour.state(me) != WardenBehaviour.SNIFFING) {
            return null;
        }
        float share = Math.max(0.0F, WardenBehaviour.hudProgress(me));
        double range;
        double angle;
        try {
            range = Mth.lerp(share, com.oliver.witchmod.Config.PUPPETEER_WARDEN_SNIFF_MIN_RANGE.get(),
                    com.oliver.witchmod.Config.PUPPETEER_WARDEN_SNIFF_MAX_RANGE.get());
            angle = Mth.lerp(share, com.oliver.witchmod.Config.PUPPETEER_WARDEN_SNIFF_MIN_ANGLE.get(),
                    com.oliver.witchmod.Config.PUPPETEER_WARDEN_SNIFF_MAX_ANGLE.get());
        } catch (IllegalStateException e) {
            return null;
        }
        float sweep = 0.5F - 0.5F * Mth.cos(time * 0.18F);  // in and out, like breath drawn
        float radius = (float) range * (0.25F + 0.75F * sweep);
        return new Ping(me.getEyePosition(pt), time - 10.0F, radius, 0.0F, radius, 1.2F, 2.5F, 1.0E9F, 0.25F, 1.0F, 0.8F,
                0.18F + 0.25F * share, 7, me.getViewVector(pt), Mth.cos((float) angle * Mth.DEG_TO_RAD), false);
    }

    static boolean broken() {
        return broken;
    }

    /** how lit a point is right now, the motes flare as a front passes */
    static float lightAt(Vec3 at, float time) {
        float sum = 0.0F;
        for (Ping p : PINGS) {
            float power = p.power(time);
            if (power <= 0.01F) {
                continue;
            }
            Vec3 to = at.subtract(p.origin());
            double d = to.length();
            if (p.coneCos() > -1.5F && d > 1.0E-3 && to.scale(1.0 / d).dot(p.coneDir()) < p.coneCos()) {
                continue;
            }
            float x = (float) (d - p.radius(time)) / Math.max(0.05F, p.width());
            sum += power * (float) Math.exp(-x * x);
        }
        return sum;
    }

    static void clearAll() {
        PINGS.clear();
        ECHOED.clear();
        lastState = -1;
    }
}
