package com.oliver.witchmod.effects.blessings.puppeteer.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.blessings.puppeteer.mob.WardenBehaviour;
import com.oliver.witchmod.effects.blessings.puppeteer.mob.WardenHearing;
import com.oliver.witchmod.mixin.WardenAccessor;
import com.oliver.witchmod.network.WitchModNetwork;

/**
 * what a warden sees of its world, drawn in light through the fog and walls. footprints, sound ripples, scent,
 * lock-ons, dust, all square specks to match the blocky look. renders into the sonar's own target when the shader's up,
 * straight onto the world when it isnt
 */
@EventBusSubscriber(modid = WitchMod.MODID, value = Dist.CLIENT)
public final class WardenFx {
    private WardenFx() {}

    /** additive, no depth test, no fog. built on first use, never mid-frame */
    private static RenderType glow;

    private static RenderType glow() {
        if (glow == null) {
            glow = makeGlow();
        }
        return glow;
    }

    private static RenderType makeGlow() {
        return RenderType.create("witchmod_warden_sense", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 16384, false, false, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false));
    }

    private record Heard(Vec3 at, int entity, int kind, long born, float travel) {}

    private record Scent(int entity, Vec3 at, long born) {}

    private record Print(int entity, Vec3 at, float yaw, boolean left, long born, boolean marked, boolean sprint) {}

    private record Lock(int entity, Vec3 at, long born) {}

    private static final List<Lock> LOCKS = new ArrayList<>();
    private static final int LOCK_LIFE = 22;

    private record Mote(Vec3 base, float phase, float size) {}

    private static final List<Heard> HEARD = new ArrayList<>();
    private static final List<Print> PRINTS = new ArrayList<>();
    private static final Map<Integer, Boolean> NEXT_FOOT = new HashMap<>();
    private static final int PRINT_LIFE = 80;
    private static final List<Scent> SCENTS = new ArrayList<>();
    private static final List<Mote> MOTES = new ArrayList<>();
    private static final int MOTE_COUNT = 36;
    private static final float MOTE_RANGE = 7.5F;
    private static final RandomSource MOTE_RANDOM = RandomSource.create();

    private static final Map<UUID, Integer> LAST_FX = new HashMap<>();

    private static final int SNIFF_LIFE = 26;
    private static final int SCENT_LIFE = 28;

    // what it's told

    static void sound(Minecraft mc, WitchModNetwork.WardenHearPayload p) {
        Vec3 at = new Vec3(p.x(), p.y(), p.z());
        float travel = (float) Math.sqrt(mc.player.getEyePosition().distanceToSqr(at));
        long now = mc.level.getGameTime();
        boolean marked = (p.kind() & WardenHearing.FLAG_MARKED) != 0;
        int weight = p.kind() & 3;
        if ((p.kind() & WardenHearing.FLAG_STEP) != 0 && p.entity() >= 0) {
            // a step: a print, alternating feet, facing the way they walk
            Entity walker = mc.level.getEntity(p.entity());
            boolean left = NEXT_FOOT.getOrDefault(p.entity(), true);
            NEXT_FOOT.put(p.entity(), !left);
            boolean sprint = weight == WardenHearing.KIND_OBVIOUS;
            PRINTS.add(new Print(p.entity(), at, walker != null ? walker.getYRot() : 0.0F, left, now, marked, sprint));
            if (PRINTS.size() > 240) {
                PRINTS.remove(0);
            }
            WardenSonar.step(at, marked, sprint);
            if (sprint) {
                pop(at.add(0.0, 0.05, 0.0), 2, 0.03F, 0.05F, now, colour(marked, weight));
            }
            if ((p.kind() & WardenHearing.FLAG_COUNTED) == 0) {
                return;  // a step that gave nothing away is just its print
            }
        } else {
            WardenSonar.sound(at, weight, marked);
            if (marked || weight == WardenHearing.KIND_OBVIOUS) {
                pop(at.add(0.0, 0.1, 0.0), 6, 0.05F, 0.12F, now, colour(marked, weight));
            } else if (weight == WardenHearing.KIND_SOURCELESS) {
                pop(at.add(0.0, 0.05, 0.0), 1, 0.02F, 0.06F, now, colour(false, weight));
            }
        }
        HEARD.add(new Heard(at, p.entity(), p.kind(), now, travel));
        if (HEARD.size() > 160) {
            HEARD.remove(0);
        }
    }

    static void sniff(Minecraft mc, WitchModNetwork.WardenSniffPayload p) {
        long now = mc.level.getGameTime();
        Vec3 from = new Vec3(p.x(), p.y(), p.z());
        for (int id : p.caught()) {
            Entity e = mc.level.getEntity(id);
            if (e != null) {
                // scent comes back once the sweep reaches them
                float reach = (float) Math.sqrt(e.distanceToSqr(from)) / Math.max(1.0F, p.range());
                SCENTS.add(new Scent(id, e.position(), now + (long) (sweep(reach) * SNIFF_LIFE)));
            }
        }
    }

    static void locked(Minecraft mc, int id, Vec3 at) {
        LOCKS.add(new Lock(id, at, mc.level.getGameTime()));
        WardenSonar.lock(at);
    }

    /** inverse of the sweep's ease out */
    private static float sweep(float d) {
        return 1.0F - (float) Math.sqrt(Math.max(0.0F, 1.0F - Math.min(1.0F, d)));
    }

    // drawing

    /** no shader running, so draw straight onto the world (otherwise the sonar draws it into its target) */
    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER || mc.level == null || mc.player == null) {
            return;
        }
        if (!WardenSenses.active()) {
            HEARD.clear();
            PRINTS.clear();
            NEXT_FOOT.clear();
            SCENTS.clear();
            MOTES.clear();
            LOCKS.clear();
            BITS.clear();
            return;
        }
        if (!WardenSonar.routed()) {
            draw(mc, event.getCamera(), event.getPoseStack().last().pose(), event.getPartialTick().getGameTimeDeltaPartialTick(false));
        }
    }

    /** m is the camera rotation or the level's modelview, depending on who's calling */
    static void draw(Minecraft mc, Camera camera, Matrix4f m, float pt) {
        float time = mc.level.getGameTime() + pt;
        Vec3 cam = camera.getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Draw d = new Draw(buffers.getBuffer(glow()), m, cam, camera.getLeftVector(), camera.getUpVector(),
                0.8F * (float) com.oliver.witchmod.ClientConfig.wardenSenseIntensity());
        Vec3 head = mc.player.getEyePosition(pt).subtract(0.0, 0.35, 0.0);
        drawMotes(mc, d, time, pt);
        drawBits(d, time);
        drawPrints(d, time);
        drawLocks(mc, d, time, pt);
        drawHeard(d, time, head);
        drawScents(mc, d, time, pt, head);
        drawPreview(mc, d, time, pt);
        drawKnown(mc, d, time, pt);
        buffers.endBatch(glow());
    }

    private static float[] colour(boolean marked, int weight) {
        if (marked) {
            return new float[] {1.0F, 0.16F, 0.1F};
        }
        return switch (weight) {
            case WardenHearing.KIND_OBVIOUS -> new float[] {0.84F, 0.96F, 1.0F};
            case WardenHearing.KIND_SUBTLE -> new float[] {0.38F, 0.78F, 1.0F};
            default -> new float[] {0.3F, 0.48F, 0.82F};
        };
    }

    private static final float[] SCULK = {0.2F, 0.85F, 0.9F};

    /** a fade in hard steps like particle frames, not a smooth ramp */
    private static float stepped(float v) {
        return Mth.floor(Mth.clamp(v, 0.0F, 1.0F) * 4.0F + 0.35F) / 4.0F;
    }

    // bits: square specks like vanilla's particles

    private record Bit(Vec3 at, Vec3 vel, float fall, long born, int life, float size, float r, float g, float b) {}

    private static final List<Bit> BITS = new ArrayList<>();

    private static void bit(Vec3 at, Vec3 vel, float fall, long born, int life, float size, float[] c) {
        BITS.add(new Bit(at, vel, fall, born, life, size, c[0], c[1], c[2]));
        if (BITS.size() > 400) {
            BITS.remove(0);
        }
    }

    private static void pop(Vec3 at, int count, float spread, float lift, long born, float[] c) {
        for (int k = 0; k < count; k++) {
            double a = MOTE_RANDOM.nextDouble() * Mth.TWO_PI;
            double s = spread * (0.4 + MOTE_RANDOM.nextDouble() * 0.6);
            Vec3 vel = new Vec3(Math.cos(a) * s, lift * (0.6 + MOTE_RANDOM.nextDouble() * 0.6), Math.sin(a) * s);
            bit(at, vel, 0.006F, born + MOTE_RANDOM.nextInt(3), 14 + MOTE_RANDOM.nextInt(10), 1.0F + MOTE_RANDOM.nextInt(2), c);
        }
    }

    private static void drawBits(Draw d, float time) {
        BITS.removeIf(b -> time - b.born() > b.life());
        for (Bit b : BITS) {
            float age = time - b.born();
            if (age < 0.0F) {
                continue;
            }
            // drift then settle, stepping a bit like particles do
            float t = Math.min(age, 10.0F) + Math.max(0.0F, age - 10.0F) * 0.3F;
            Vec3 p = b.at().add(b.vel().scale(t)).add(0.0, -b.fall() * age * age * 0.5, 0.0);
            float a = stepped(1.0F - age / b.life());
            d.pixel(p, b.size(), b.r(), b.g(), b.b(), 0.85F * a);
        }
    }

    static void heartbeat(Minecraft mc, float anger) {
        Player me = mc.player;
        long now = mc.level.getGameTime();
        float[] c = anger > 0.6F ? new float[] {0.75F, 0.3F, 0.45F} : SCULK;
        int found = 0;
        for (int tries = 0; tries < 24 && found < 5; tries++) {
            int x = Mth.floor(me.getX()) + MOTE_RANDOM.nextInt(9) - 4;
            int z = Mth.floor(me.getZ()) + MOTE_RANDOM.nextInt(9) - 4;
            for (int y = Mth.floor(me.getY()) + 1; y >= Mth.floor(me.getY()) - 2; y--) {
                BlockPos pos = new BlockPos(x, y, z);
                if (mc.level.getBlockState(pos).isAir() && mc.level.getBlockState(pos.below()).isSolidRender(mc.level, pos.below())) {
                    Vec3 at = new Vec3(x + 0.2 + MOTE_RANDOM.nextDouble() * 0.6, y + 0.02, z + 0.2 + MOTE_RANDOM.nextDouble() * 0.6);
                    bit(at, new Vec3(0.0, 0.025 + MOTE_RANDOM.nextDouble() * 0.02, 0.0), 0.0F, now + 2 + found, 18 + MOTE_RANDOM.nextInt(8),
                            1.0F, c);
                    found++;
                    break;
                }
            }
        }
    }

    private static void drawMotes(Minecraft mc, Draw d, float time, float pt) {
        Vec3 me = mc.player.getPosition(pt);
        while (MOTES.size() < MOTE_COUNT) {
            MOTES.add(newMote(me));
        }
        for (int i = 0; i < MOTES.size(); i++) {
            Mote mote = MOTES.get(i);
            Vec3 off = mote.base().subtract(me);
            if (off.x * off.x + off.z * off.z > MOTE_RANGE * MOTE_RANGE * 1.3 || Math.abs(off.y - 1.0) > 4.5) {
                MOTES.set(i, newMote(me));
                continue;
            }
            float ph = mote.phase();
            float fallen = ((time * 0.006F + ph) % 3.5F);
            Vec3 at = mote.base().add(0.3 * Mth.sin(time * 0.017F + ph), 1.5 - fallen, 0.3 * Mth.cos(time * 0.015F + ph * 0.6F));
            float near = 1.0F - Mth.clamp((float) Math.sqrt(off.x * off.x + off.z * off.z) / MOTE_RANGE, 0.0F, 1.0F);
            float glint = Mth.sin(time * 0.05F + ph * 5.0F) > 0.92F ? 1.0F : 0.0F;
            float lit = Math.min(1.0F, WardenSonar.lightAt(at, time));
            float a = stepped((0.12F + 0.25F * glint) * near + lit * 0.8F) * Math.min(1.0F, Math.min(fallen, 3.5F - fallen) * 2.0F);
            d.pixel(at, mote.size(), 0.5F + 0.4F * lit, 0.75F + 0.2F * lit, 1.0F, a);
        }
    }

    private static Mote newMote(Vec3 me) {
        RandomSource r = MOTE_RANDOM;
        double ang = r.nextDouble() * Math.PI * 2.0;
        double dist = 1.0 + Math.sqrt(r.nextDouble()) * (MOTE_RANGE - 1.0);
        return new Mote(me.add(Math.cos(ang) * dist, -0.3 + r.nextDouble() * 3.0, Math.sin(ang) * dist), r.nextFloat() * 100.0F,
                r.nextFloat() < 0.8F ? 1.0F : 2.0F);
    }

    private static void drawPrints(Draw d, float time) {
        PRINTS.removeIf(p -> time - p.born() > PRINT_LIFE);
        for (Print p : PRINTS) {
            float age = time - p.born();
            float fade = stepped(1.0F - age / PRINT_LIFE);
            float[] c = p.marked() ? colour(true, 0) : p.sprint() ? new float[] {0.75F, 0.94F, 1.0F} : new float[] {0.4F, 0.8F, 1.0F};
            float yaw = p.yaw() * Mth.DEG_TO_RAD;
            Vec3 forward = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
            Vec3 side = new Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw));
            Vec3 at = p.at().add(side.scale(p.left() ? 0.13 : -0.13)).add(0.0, 0.03, 0.0);
            float land = age < 4.0F ? 1.0F : 0.0F;
            float a = fade * (0.55F + 0.45F * land);
            d.print(at.subtract(forward.scale(0.06)), forward, side, 0.07F, 0.06F, c[0], c[1], c[2], a);
            d.print(at.add(forward.scale(0.1)), forward, side, 0.04F, 0.06F, c[0], c[1], c[2], a);
        }
    }

    private static void drawLocks(Minecraft mc, Draw d, float time, float pt) {
        LOCKS.removeIf(l -> time - l.born() > LOCK_LIFE);
        for (Lock l : LOCKS) {
            Entity e = mc.level.getEntity(l.entity());
            Vec3 feet = (e != null ? e.getPosition(pt) : l.at()).add(0.0, 0.05, 0.0);
            float t = (time - l.born()) / LOCK_LIFE;
            float h = e != null ? e.getBbHeight() : 1.8F;
            for (int k = 0; k < 2; k++) {
                float tk = Mth.clamp(t * 1.8F - k * 0.25F, 0.0F, 1.0F);
                // closing in half a block at a time
                float half = 0.6F + Mth.floor((1.0F - tk) * 6.0F) * 0.5F;
                d.square(feet, half, 0.0625F, 1.0F, 0.16F, 0.1F, stepped(1.0F - t) * 0.85F);
            }
            if (t < 0.35F) {
                d.square(feet.add(0.0, h * 0.5, 0.0), 0.6F, 0.0625F, 1.0F, 0.3F, 0.2F, 0.6F);
                d.square(feet.add(0.0, h, 0.0), 0.6F, 0.0625F, 1.0F, 0.3F, 0.2F, 0.6F);
            }
        }
    }

    private static void drawHeard(Draw d, float time, Vec3 head) {
        HEARD.removeIf(h -> time - h.born() > 44);
        for (Heard h : HEARD) {
            float age = time - h.born();
            int weight = h.kind() & 3;
            boolean marked = (h.kind() & WardenHearing.FLAG_MARKED) != 0;
            boolean step = (h.kind() & WardenHearing.FLAG_STEP) != 0;
            boolean counted = (h.kind() & WardenHearing.FLAG_COUNTED) != 0;
            float[] c = colour(marked, weight);
            float alpha = marked ? 0.8F : weight == WardenHearing.KIND_OBVIOUS ? 0.75F : 0.5F;
            // block aligned, steps out half a block at a time
            Vec3 ground = new Vec3(Mth.floor(h.at().x) + 0.5, h.at().y + 0.05, Mth.floor(h.at().z) + 0.5);
            if (!step && weight != WardenHearing.KIND_SOURCELESS) {
                boolean loud = weight == WardenHearing.KIND_OBVIOUS || marked;
                for (int k = 0; k < (loud ? 2 : 1); k++) {
                    float t = (age - k * 6.0F) / (loud ? 24.0F : 18.0F);
                    if (t > 0.0F && t < 1.0F) {
                        float half = 0.5F + Mth.floor(t * (loud ? 6.0F : 3.0F)) * 0.5F;
                        d.square(ground, half, 0.0625F, c[0], c[1], c[2], stepped(1.0F - t) * alpha);
                    }
                }
            }
            if (!counted) {
                continue;
            }
            // the vibration, a speck running to you on a low arc
            float travel = 8.0F + h.travel() * 0.35F;
            float u = age / travel;
            if (u > 0.0F && u <= 1.0F) {
                for (int k = 0; k < 3; k++) {
                    float uk = u - k * 0.04F;
                    if (uk < 0.0F) {
                        break;
                    }
                    float e = uk * uk * (3.0F - 2.0F * uk);
                    Vec3 p = h.at().lerp(head, e).add(0.0, Mth.sin(uk * Mth.PI) * Math.min(2.0F, h.travel() * 0.1F), 0.0);
                    d.pixel(p, k == 0 ? 2.0F : 1.0F, c[0], c[1], c[2], alpha * (k == 0 ? 1.0F : 0.5F));
                }
            }
        }
    }

    private static void drawScents(Minecraft mc, Draw d, float time, float pt, Vec3 head) {
        SCENTS.removeIf(s -> time - s.born() > SCENT_LIFE);
        for (Scent s : SCENTS) {
            float age = time - s.born();
            if (age < 0.0F) {
                continue;
            }
            Entity e = mc.level.getEntity(s.entity());
            Vec3 from = e != null ? e.getPosition(pt).add(0.0, e.getBbHeight() * 0.5, 0.0) : s.at().add(0.0, 1.0, 0.0);
            float t = age / SCENT_LIFE;
            Vec3 along = head.subtract(from);
            for (int k = 0; k < 5; k++) {
                float u = Math.min(1.0F, t * 1.3F) - k * 0.07F;
                if (u < 0.0F) {
                    break;
                }
                float sway = Mth.sin(u * 9.0F + k) * 0.25F * Mth.sin(u * Mth.PI);
                Vec3 p = from.add(along.scale(u)).add(sway, Mth.sin(u * Mth.PI) * 0.5F, -sway);
                d.pixel(p, k == 0 ? 2.0F : 1.0F, SCULK[0], SCULK[1], SCULK[2], stepped(1.0F - t) * 0.85F);
            }
        }
    }

    private static void drawPreview(Minecraft mc, Draw d, float time, float pt) {
        Player me = mc.player;
        if (WardenBehaviour.state(me) != WardenBehaviour.SNIFFING) {
            return;
        }
        float share;
        double range;
        double angle;
        try {
            share = Mth.clamp(me.getData(WitchModAttachments.PUPPET_FUSE) / (float) Math.max(1,
                    com.oliver.witchmod.Config.PUPPETEER_WARDEN_SNIFF_CHARGE_TICKS.get()), 0.0F, 1.0F);
            range = Mth.lerp(share, com.oliver.witchmod.Config.PUPPETEER_WARDEN_SNIFF_MIN_RANGE.get(),
                    com.oliver.witchmod.Config.PUPPETEER_WARDEN_SNIFF_MAX_RANGE.get());
            angle = Mth.lerp(share, com.oliver.witchmod.Config.PUPPETEER_WARDEN_SNIFF_MIN_ANGLE.get(),
                    com.oliver.witchmod.Config.PUPPETEER_WARDEN_SNIFF_MAX_ANGLE.get());
        } catch (IllegalStateException e) {
            return;
        }
        Vec3 eye = me.getEyePosition(pt);
        Vec3 look = me.getViewVector(pt);
        double cos = Math.cos(Math.toRadians(angle));
        Vec3 nose = eye.add(look.scale(0.6)).subtract(0.0, 0.25, 0.0);
        for (Entity e : mc.level.getEntities(me, me.getBoundingBox().inflate(range), e -> WardenHearing.noticeable(me, e))) {
            Vec3 at = e.getPosition(pt).add(0.0, e.getBbHeight() * 0.5, 0.0);
            Vec3 to = at.subtract(eye);
            double dist = to.length();
            if (dist > range || dist < 1.0E-3 || to.scale(1.0 / dist).dot(look) < cos) {
                continue;
            }
            Vec3 along = nose.subtract(at);
            for (int k = 0; k < 4; k++) {
                float f = (time * 0.035F + k / 4.0F + (e.getId() % 7) * 0.13F) % 1.0F;
                float sway = Mth.sin(f * 9.0F + e.getId()) * 0.25F * Mth.sin(f * Mth.PI);
                Vec3 p = at.add(along.scale(f)).add(sway, 0.0, -sway);
                d.pixel(p, 1.0F, SCULK[0], SCULK[1], SCULK[2], stepped(Mth.sin(f * Mth.PI)) * 0.8F);
            }
        }
    }

    private static void drawKnown(Minecraft mc, Draw d, float time, float pt) {
        int need;
        int max;
        try {
            need = Math.max(1, com.oliver.witchmod.Config.PUPPETEER_WARDEN_MARK_POINTS.get());
            max = Math.max(1, com.oliver.witchmod.Config.PUPPETEER_WARDEN_MARK_MAX_TICKS.get());
        } catch (IllegalStateException e) {
            return;
        }
        int delay = WardenSenses.heartDelay(mc.player.getData(WitchModAttachments.PUPPET_WARDEN_ANGER));
        float beat = WardenSenses.pulse(mc.player.tickCount % delay + pt, delay);
        Vec3 me = mc.player.getEyePosition(pt);
        for (Map.Entry<Integer, WardenSenses.Known> entry : WardenSenses.KNOWN.entrySet()) {
            WardenSenses.Known k = entry.getValue();
            int left = WardenSenses.markLeft(entry.getKey());
            Entity e = mc.level.getEntity(entry.getKey());
            boolean near = e != null && e.distanceToSqr(me) < 48.0 * 48.0;
            if (left > 0) {
                Vec3 at = near ? e.getPosition(pt) : new Vec3(k.x(), k.y() - 0.9, k.z());
                float dist = (float) Math.sqrt(at.distanceToSqr(me));
                float scale = Math.max(1.0F, dist / 14.0F);
                float height = near ? e.getBbHeight() : 1.8F;
                float half = Math.max(0.5F, (near ? e.getBbWidth() : 0.6F) * 0.5F + 0.25F);
                d.squareShare(at.add(0.0, 0.05, 0.0), half, 0.0625F, left / (float) max, 1.0F, 0.15F, 0.1F, 0.8F);
                d.pixel(at.add(0.0, height + 0.45 * scale, 0.0), (3.0F + (beat > 0.5F ? 1.0F : 0.0F)) * scale, 1.0F, 0.2F, 0.12F, 0.9F);
                if (!near) {
                    d.beam(at, 48.0F, 0.12F * scale, 1.0F, 0.15F, 0.1F, 0.4F);
                }
            } else if (near && k.points() > 0 && WardenSenses.sensed(mc.player, e)) {  // no pips giving away the unseen
                Vec3 top = e.getPosition(pt).add(0.0, e.getBbHeight() + 0.4, 0.0);
                float share = Math.min(1.0F, k.points() / (float) need);
                Vector3f l3 = d.left;
                float gap = 0.16F;
                for (int i = 0; i < need; i++) {
                    float off = (i - (need - 1) * 0.5F) * gap;
                    Vec3 at = top.add(l3.x() * off, l3.y() * off, l3.z() * off);
                    boolean lit = i < k.points();
                    float r = lit ? Mth.lerp(share, 0.35F, 1.0F) : 0.2F;
                    float g = lit ? Mth.lerp(share, 0.82F, 0.62F) : 0.32F;
                    float b = lit ? Mth.lerp(share, 1.0F, 0.18F) : 0.5F;
                    d.pixel(at, lit ? 2.0F : 1.0F, r, g, b, lit ? 0.9F : 0.35F);
                }
            }
        }
    }

    private static final class Draw {
        final VertexConsumer vc;
        final Matrix4f m;
        final Vec3 cam;
        final Vector3f left;
        final Vector3f up;
        final float strength;

        Draw(VertexConsumer vc, Matrix4f m, Vec3 cam, Vector3f left, Vector3f up, float strength) {
            this.vc = vc;
            this.m = m;
            this.cam = cam;
            this.left = left;
            this.up = up;
            this.strength = strength;
        }

        void vertex(double x, double y, double z, float r, float g, float b, float a) {
            float dx = (float) (x - cam.x);
            float dy = (float) (y - cam.y);
            float dz = (float) (z - cam.z);
            // nothing blooms across your view from right in front of your face, light fades out near the camera
            float close = Mth.clamp((Mth.sqrt(dx * dx + dy * dy + dz * dz) - 0.7F) / 1.6F, 0.0F, 1.0F);
            vc.addVertex(m, dx, dy, dz).setColor(r, g, b, Mth.clamp(a * strength * close, 0.0F, 1.0F));
        }

        void print(Vec3 c, Vec3 forward, Vec3 side, float length, float width, float r, float g, float b, float a) {
            if (a <= 0.004F) {
                return;
            }
            Vec3 f = forward.scale(length);
            Vec3 w = side.scale(width);
            quad(c.add(f).add(w), c.add(f).subtract(w), c.subtract(f).subtract(w), c.subtract(f).add(w), r, g, b, a);
        }

        void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 e, float r, float g, float bl, float alpha) {
            vertex(a.x, a.y, a.z, r, g, bl, alpha);
            vertex(b.x, b.y, b.z, r, g, bl, alpha);
            vertex(c.x, c.y, c.z, r, g, bl, alpha);
            vertex(e.x, e.y, e.z, r, g, bl, alpha);
        }

        void billboard(Vec3 p, float size, float r, float g, float b, float a) {
            if (a <= 0.004F || size <= 0.0F) {
                return;
            }
            float lx = left.x() * size, ly = left.y() * size, lz = left.z() * size;
            float ux = up.x() * size, uy = up.y() * size, uz = up.z() * size;
            vertex(p.x + lx + ux, p.y + ly + uy, p.z + lz + uz, r, g, b, a);
            vertex(p.x - lx + ux, p.y - ly + uy, p.z - lz + uz, r, g, b, a);
            vertex(p.x - lx - ux, p.y - ly - uy, p.z - lz - uz, r, g, b, a);
            vertex(p.x + lx - ux, p.y + ly - uy, p.z + lz - uz, r, g, b, a);
        }

        void diamond(Vec3 p, float size, float r, float g, float b, float a) {
            if (a <= 0.004F) {
                return;
            }
            vertex(p.x + up.x() * size, p.y + up.y() * size, p.z + up.z() * size, r, g, b, a);
            vertex(p.x + left.x() * size, p.y + left.y() * size, p.z + left.z() * size, r, g, b, a);
            vertex(p.x - up.x() * size, p.y - up.y() * size, p.z - up.z() * size, r, g, b, a);
            vertex(p.x - left.x() * size, p.y - left.y() * size, p.z - left.z() * size, r, g, b, a);
        }

        void ring(Vec3 c, float radius, float width, float r, float g, float b, float a) {
            arc(c, radius, width, 1.0F, 0.0F, r, g, b, a);
        }

        void arc(Vec3 c, float radius, float width, float share, float start, float r, float g, float b, float a) {
            if (a <= 0.004F || radius <= 0.0F || share <= 0.0F) {
                return;
            }
            int segments = Mth.clamp((int) (Math.max(40.0F, radius * 12.0F) * share), 6, 480);  // smooth however wide
            float inner = Math.max(0.0F, radius - width * 0.5F);
            float outer = radius + width * 0.5F;
            for (int i = 0; i < segments; i++) {
                float a0 = start + Mth.TWO_PI * share * i / segments;
                float a1 = start + Mth.TWO_PI * share * (i + 1) / segments;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
                vertex(c.x + c0 * inner, c.y, c.z + s0 * inner, r, g, b, a);
                vertex(c.x + c0 * outer, c.y, c.z + s0 * outer, r, g, b, a);
                vertex(c.x + c1 * outer, c.y, c.z + s1 * outer, r, g, b, a);
                vertex(c.x + c1 * inner, c.y, c.z + s1 * inner, r, g, b, a);
            }
        }

        void pillar(Vec3 base, float height, float width, float r, float g, float b, float a) {
            if (a <= 0.004F) {
                return;
            }
            Vec3 to = base.subtract(cam);
            Vec3 side = new Vec3(-to.z, 0.0, to.x);
            side = side.lengthSqr() < 1.0E-6 ? new Vec3(width, 0.0, 0.0) : side.normalize().scale(width);
            vertex(base.x - side.x, base.y, base.z - side.z, r, g, b, a);
            vertex(base.x + side.x, base.y, base.z + side.z, r, g, b, a);
            vertex(base.x + side.x, base.y + height, base.z + side.z, r, g, b, 0.0F);
            vertex(base.x - side.x, base.y + height, base.z - side.z, r, g, b, 0.0F);
        }

        void line(Vec3 a, Vec3 b, float width, float r, float g, float bl, float alpha) {
            if (alpha <= 0.004F) {
                return;
            }
            Vec3 along = b.subtract(a);
            Vec3 side = along.cross(a.subtract(cam));
            if (side.lengthSqr() < 1.0E-8) {
                return;
            }
            side = side.normalize().scale(width);
            quad(a.subtract(side), a.add(side), b.add(side), b.subtract(side), r, g, bl, alpha);
        }

        void pixel(Vec3 p, float texels, float r, float g, float b, float a) {
            billboard(p, texels / 32.0F, r, g, b, a);
        }

        void square(Vec3 c, float half, float width, float r, float g, float b, float a) {
            squareShare(c, half, width, 1.0F, r, g, b, a);
        }

        void squareShare(Vec3 c, float half, float width, float share, float r, float g, float b, float a) {
            if (a <= 0.004F || share <= 0.0F) {
                return;
            }
            double o = half;
            double i = half - width;
            // each side cut short where the share runs out
            double[][] sides = {
                    {-o, -o, o, -o, -o, -i, o, -i},
                    {o, -o, o, o, i, -o, i, o},
                    {o, o, -o, o, o, i, -o, i},
                    {-o, o, -o, -o, -i, o, -i, -o},
            };
            float left = share * 4.0F;
            for (double[] s : sides) {
                if (left <= 0.0F) {
                    break;
                }
                float f = Math.min(1.0F, left);
                left -= 1.0F;
                double ax = s[0], az = s[1], bx = Mth.lerp(f, s[0], s[2]), bz = Mth.lerp(f, s[1], s[3]);
                double cx = Mth.lerp(f, s[4], s[6]), cz = Mth.lerp(f, s[5], s[7]), dx = s[4], dz = s[5];
                quad(c.add(ax, 0.0, az), c.add(bx, 0.0, bz), c.add(cx, 0.0, cz), c.add(dx, 0.0, dz), r, g, b, a);
            }
        }

        void beam(Vec3 base, float height, float width, float r, float g, float b, float a) {
            if (a <= 0.004F) {
                return;
            }
            Vec3 to = base.subtract(cam);
            Vec3 side = new Vec3(-to.z, 0.0, to.x);
            side = side.lengthSqr() < 1.0E-6 ? new Vec3(width, 0.0, 0.0) : side.normalize().scale(width);
            double steady = base.y + height * 0.6;
            quad(base.subtract(side), base.add(side), new Vec3(base.x + side.x, steady, base.z + side.z),
                    new Vec3(base.x - side.x, steady, base.z - side.z), r, g, b, a);
            vertex(base.x - side.x, steady, base.z - side.z, r, g, b, a);
            vertex(base.x + side.x, steady, base.z + side.z, r, g, b, a);
            vertex(base.x + side.x, base.y + height, base.z + side.z, r, g, b, 0.0F);
            vertex(base.x - side.x, base.y + height, base.z - side.z, r, g, b, 0.0F);
        }
    }

    // the model

    static void animate(Minecraft mc, Player p, Warden warden) {
        WardenAccessor acc = (WardenAccessor) warden;
        int anger = p.getData(WitchModAttachments.PUPPET_WARDEN_ANGER);
        warden.getEntityData().set(WardenAccessor.witchmodAngerLevel(), anger);
        int tendril = acc.witchmodGetTendril();
        acc.witchmodSetTendrilO(tendril);
        if (tendril > 0) {
            acc.witchmodSetTendril(tendril - 1);
        }
        int heart = acc.witchmodGetHeart();
        acc.witchmodSetHeartO(heart);
        if (heart > 0) {
            acc.witchmodSetHeart(heart - 1);
        }
        boolean under = WardenBehaviour.burrowed(p);
        if (p.tickCount % WardenSenses.heartDelay(anger) == 0) {
            acc.witchmodSetHeart(10);
            if (p != mc.player) {  // your own beat is wardensenses'
                mc.level.playLocalSound(p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE,
                        under ? 1.0F : 5.0F, under ? 0.7F : 1.0F, false);
            }
        }
        int fx = p.getData(WitchModAttachments.PUPPET_WARDEN_FX);
        Integer last = LAST_FX.put(p.getUUID(), fx);
        if (last != null && fx != last) {
            switch (fx & 0xFF) {
                case WardenBehaviour.FX_SWING, WardenBehaviour.FX_TENDRILS, WardenBehaviour.FX_SONIC -> warden.handleEntityEvent((byte) (fx & 0xFF));
                case WardenBehaviour.FX_SONIC_STOP -> warden.sonicBoomAnimationState.stop();
                default -> {
                }
            }
        }
        // the ground breaks up for the first 4.5s of a dig or emergence, vanilla's own timing
        Pose pose = WardenBehaviour.pose(p);
        // each pose's animation ends with the pose, vanilla never needed this since a dug in warden is just gone
        if (pose != Pose.DIGGING) {
            warden.diggingAnimationState.stop();
        }
        if (pose != Pose.EMERGING) {
            warden.emergeAnimationState.stop();
        }
        if (pose != Pose.ROARING) {
            warden.roarAnimationState.stop();
        }
        if (pose != Pose.SNIFFING) {
            warden.sniffAnimationState.stop();
        }
        if (pose == Pose.DIGGING || pose == Pose.EMERGING) {
            AnimationState state = pose == Pose.DIGGING ? warden.diggingAnimationState : warden.emergeAnimationState;
            BlockState ground = mc.level.getBlockState(BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ()));
            if (state.getAccumulatedTime() < 4500L && ground.getRenderShape() != RenderShape.INVISIBLE) {
                for (int i = 0; i < 30; i++) {
                    mc.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground),
                            p.getX() + Mth.randomBetween(p.getRandom(), -0.7F, 0.7F), p.getY(),
                            p.getZ() + Mth.randomBetween(p.getRandom(), -0.7F, 0.7F), 0.0, 0.0, 0.0);
                }
            }
        }
    }

    static void forget(UUID player) {
        LAST_FX.remove(player);
    }

    static void clearAll() {
        LAST_FX.clear();
        MOTES.clear();
        LOCKS.clear();
        BITS.clear();
        HEARD.clear();
        PRINTS.clear();
        NEXT_FOOT.clear();
        SCENTS.clear();
    }
}
