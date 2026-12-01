package com.oliver.witchmod.client;

import java.util.ArrayDeque;
import java.util.Deque;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.WitchModAttachments;

/**
 * client half of the newer bedrock moment bugs, all driven off synced windows on the local player. lag, swimming in
 * air, fake kicks, fake bsods, you know, the bedrock experience
 */
@EventBusSubscriber(modid = WitchMod.MODID, value = Dist.CLIENT)
public final class BedrockClientBugs {
    private BedrockClientBugs() {}

    private record InputSnap(float forward, float left, boolean up, boolean down, boolean lft, boolean right,
                             boolean jump, boolean sneak) {}

    private static final Deque<InputSnap> INPUT_BUF = new ArrayDeque<>();
    private static final Deque<Vec3> BLITZ_BUF = new ArrayDeque<>();

    private static final Item[] GHOST_ITEMS = {
        Items.DIRT, Items.DIAMOND, Items.GOLD_INGOT, Items.TNT, Items.EGG, Items.BONE, Items.COOKED_BEEF,
        Items.ENDER_PEARL, Items.EMERALD, Items.REDSTONE, Items.OAK_SAPLING, Items.WHEAT, Items.STICK,
        Items.APPLE, Items.COAL, Items.SNOWBALL, Items.CAKE, Items.SLIME_BALL, Items.FEATHER, Items.CLOCK,
    };
    private static long ghostSeed = Long.MIN_VALUE;
    private static ItemStack ghostStack = ItemStack.EMPTY;

    private static boolean languageSwapped = false;
    private static long fakeKickSeen = 0L;
    private static boolean bsodActive = false;
    private static boolean bsodGlitchPhase = false;
    private static long bsodStartTick = 0L;
    private static int bsodVariant = 0;
    private static int savedWinX = 0;
    private static int savedWinY = 0;
    private static Boolean savedFullscreen = null;
    private static final int BSOD_GLITCH_TICKS = 7;  // a bit of "the machine is dying" before the blue screen

    @SubscribeEvent
    static void onMovementInput(MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        Input in = event.getInput();

        // bsod pre-glitch: dampen and stutter movement so it feels like the game's choking
        if (bsodGlitchPhase) {
            in.forwardImpulse *= 0.15F;
            in.leftImpulse *= 0.15F;
            if ((System.currentTimeMillis() / 80L) % 2L == 0L) {
                zero(in);
            }
            return;
        }

        // speed blitz: freeze and record, then replay at 3x
        long blitzEnd = player.getData(WitchModAttachments.BEDROCK_SPEEDBLITZ_END);
        if (blitzEnd != Long.MIN_VALUE && mc.level.getGameTime() < blitzEnd) {
            long freezeEnd = player.getData(WitchModAttachments.BEDROCK_SPEEDBLITZ_FREEZE);
            if (mc.level.getGameTime() < freezeEnd) {
                double rad = Math.toRadians(player.getYRot());
                Vec3 fwd = new Vec3(-Math.sin(rad), 0, Math.cos(rad));
                Vec3 strafe = new Vec3(fwd.z, 0, -fwd.x);
                BLITZ_BUF.addLast(fwd.scale(in.forwardImpulse).add(strafe.scale(in.leftImpulse)).scale(0.13));
            }
            zero(in);
            return;
        }

        // input lag: use the input from a few ticks ago
        long lagEnd = player.getData(WitchModAttachments.BEDROCK_INPUT_LAG);
        if (lagEnd != Long.MIN_VALUE && mc.level.getGameTime() < lagEnd) {
            INPUT_BUF.addLast(new InputSnap(in.forwardImpulse, in.leftImpulse, in.up, in.down, in.left, in.right, in.jumping, in.shiftKeyDown));
            if (INPUT_BUF.size() > Config.BEDROCK_INPUT_LAG_DELAY.get()) {
                InputSnap s = INPUT_BUF.pollFirst();
                in.forwardImpulse = s.forward();
                in.leftImpulse = s.left();
                in.up = s.up();
                in.down = s.down();
                in.left = s.lft();
                in.right = s.right();
                in.jumping = s.jump();
                in.shiftKeyDown = s.sneak();
            } else {
                zero(in);  // buffer still filling
            }
        } else if (!INPUT_BUF.isEmpty()) {
            INPUT_BUF.clear();
        }
    }

    private static void zero(Input in) {
        in.forwardImpulse = 0;
        in.leftImpulse = 0;
        in.up = false;
        in.down = false;
        in.left = false;
        in.right = false;
        in.jumping = false;
        in.shiftKeyDown = false;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        long now = mc.level.getGameTime();

        // sprint reset: sprint cuts out for 5 of every 24 ticks
        long sprintEnd = player.getData(WitchModAttachments.BEDROCK_SPRINT_RESET);
        if (sprintEnd != Long.MIN_VALUE && now < sprintEnd && now % 24 < 5) {
            mc.options.keySprint.setDown(false);
            player.setSprinting(false);
        }

        long blitzEnd = player.getData(WitchModAttachments.BEDROCK_SPEEDBLITZ_END);
        long freezeEnd = player.getData(WitchModAttachments.BEDROCK_SPEEDBLITZ_FREEZE);
        if (blitzEnd != Long.MIN_VALUE && now >= freezeEnd && now < blitzEnd && !BLITZ_BUF.isEmpty()) {
            Vec3 sum = Vec3.ZERO;
            for (int i = 0; i < 3 && !BLITZ_BUF.isEmpty(); i++) {
                sum = sum.add(BLITZ_BUF.pollFirst());
            }
            Vec3 v = player.getDeltaMovement();
            player.setDeltaMovement(sum.x, v.y, sum.z);
            player.hurtMarked = true;
        } else if ((blitzEnd == Long.MIN_VALUE || now >= blitzEnd) && !BLITZ_BUF.isEmpty()) {
            BLITZ_BUF.clear();
        }

        long langEnd = player.getData(WitchModAttachments.BEDROCK_LANGUAGE);
        boolean langActive = langEnd != Long.MIN_VALUE && now < langEnd;
        if (langActive && !languageSwapped) {
            languageSwapped = true;
            // any of the joke languages, plus welsh
            String[] fun = {"en_pt", "lol_us", "en_ud", "cy_gb", "enp", "tok"};
            java.util.List<String> valid = new java.util.ArrayList<>();
            for (String c : fun) {
                if (mc.getLanguageManager().getLanguage(c) != null) {
                    valid.add(c);
                }
            }
            String pick = valid.isEmpty() ? "en_pt"
                    : valid.get(net.minecraft.util.RandomSource.create().nextInt(valid.size()));
            setLanguage(mc, pick);
        } else if (!langActive && languageSwapped) {
            languageSwapped = false;
            setLanguage(mc, null);  // no resource reload
        }

        long kickNonce = player.getData(WitchModAttachments.BEDROCK_FAKE_KICK);
        if (kickNonce != 0L && kickNonce != fakeKickSeen) {
            fakeKickSeen = kickNonce;
            if (!(mc.screen instanceof FakeKickScreen)) {
                mc.setScreen(new FakeKickScreen());
            }
        }

        tickBsod(mc, player, now);
        tickVibrant(mc, player);
        tickAirSwim(mc, player);
        tickHungry(mc, player);
    }

    /** air swimming: swim through the air like it's water, outside of water */
    private static void tickAirSwim(Minecraft mc, LocalPlayer player) {
        long end = player.getData(WitchModAttachments.BEDROCK_AIR_SWIM);
        if (mc.level == null || end == Long.MIN_VALUE || mc.level.getGameTime() >= end
                || player.isInWater() || player.getAbilities().flying) {
            return;
        }
        // both flags, one does the pose and one the animation
        player.setSwimming(true);
        player.setPose(net.minecraft.world.entity.Pose.SWIMMING);
        player.setSprinting(true);  // vanilla ties the swim animation to sprinting

        Vec3 v = player.getDeltaMovement();
        Vec3 nv;
        if (mc.options.keyUp.isDown()) {
            nv = v.scale(0.55).add(player.getLookAngle().scale(0.11));
        } else {
            nv = new Vec3(v.x * 0.85, v.y * 0.35, v.z * 0.85);
        }
        double cap = 0.4;
        if (nv.length() > cap) {
            nv = nv.normalize().scale(cap);
        }
        player.setDeltaMovement(nv);
        player.fallDistance = 0;
        player.hurtMarked = true;
    }

    private static int hungryHold = 0;
    private static int hungrySlot = -1;

    /** hungry: holding right click eats whatever you're holding, whether or not it's food */
    private static void tickHungry(Minecraft mc, LocalPlayer player) {
        long end = player.getData(WitchModAttachments.BEDROCK_HUNGRY);
        boolean active = mc.level != null && end != Long.MIN_VALUE && mc.level.getGameTime() < end;
        int slot = player.getInventory().selected;
        boolean holding = active && mc.options.keyUse.isDown() && !player.getMainHandItem().isEmpty();
        if (!holding || slot != hungrySlot) {
            hungryHold = 0;
            hungrySlot = slot;
            if (!holding) {
                return;
            }
        }
        hungryHold++;
        player.swinging = true;
        if (hungryHold % 4 == 0) {
            player.level().playLocalSound(player.getX(), player.getY(), player.getZ(),
                    net.minecraft.sounds.SoundEvents.GENERIC_EAT, net.minecraft.sounds.SoundSource.PLAYERS, 0.5F, 1.0F, false);
            for (int i = 0; i < 3; i++) {
                player.level().addParticle(new net.minecraft.core.particles.ItemParticleOption(
                        net.minecraft.core.particles.ParticleTypes.ITEM, player.getMainHandItem()),
                        player.getX(), player.getEyeY() - 0.2, player.getZ(), 0, 0, 0);
            }
        }
        if (hungryHold >= 32) {
            hungryHold = 0;
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new com.oliver.witchmod.network.WitchModNetwork.BedrockHungryEatPayload());
        }
    }

    /** fake bsod. a short glitchy phase first so it's believable */
    private static void tickBsod(Minecraft mc, LocalPlayer player, long now) {
        long bsodEnd = player.getData(WitchModAttachments.BEDROCK_BSOD);
        boolean bsod = bsodEnd != Long.MIN_VALUE && now < bsodEnd;
        if (bsod) {
            if (!bsodActive) {
                bsodActive = true;
                bsodStartTick = now;
                bsodVariant = player.getRandom().nextInt(100) < 50 ? 0 : 1 + player.getRandom().nextInt(3);
                savedFullscreen = mc.getWindow().isFullscreen();
                int[] wx = new int[1];
                int[] wy = new int[1];
                org.lwjgl.glfw.GLFW.glfwGetWindowPos(mc.getWindow().getWindow(), wx, wy);
                savedWinX = wx[0];
                savedWinY = wy[0];
            }
            mc.getSoundManager().pause();  // only mutes minecraft, never other apps
            long elapsed = now - bsodStartTick;
            if (elapsed < BSOD_GLITCH_TICKS) {
                bsodGlitchPhase = true;
                if (!mc.getWindow().isFullscreen()) {
                    org.lwjgl.glfw.GLFW.glfwSetWindowPos(mc.getWindow().getWindow(),
                            savedWinX + player.getRandom().nextInt(19) - 9, savedWinY + player.getRandom().nextInt(19) - 9);
                }
            } else {
                bsodGlitchPhase = false;
                if (savedFullscreen != null && !savedFullscreen && !mc.getWindow().isFullscreen()) {
                    org.lwjgl.glfw.GLFW.glfwSetWindowPos(mc.getWindow().getWindow(), savedWinX, savedWinY);
                    mc.options.fullscreen().set(true);
                }
                if (!(mc.screen instanceof FakeBsodScreen)) {
                    mc.setScreen(new FakeBsodScreen(bsodVariant));
                }
            }
        } else if (bsodActive) {
            bsodActive = false;
            bsodGlitchPhase = false;
            mc.getSoundManager().resume();
            if (!mc.getWindow().isFullscreen()) {
                org.lwjgl.glfw.GLFW.glfwSetWindowPos(mc.getWindow().getWindow(), savedWinX, savedWinY);
            }
            if (savedFullscreen != null && !savedFullscreen && mc.getWindow().isFullscreen()) {
                mc.options.fullscreen().set(false);
            }
            savedFullscreen = null;
            if (mc.screen instanceof FakeBsodScreen) {
                mc.setScreen(null);
            }
        }
    }

    private static net.minecraft.locale.Language savedLangObj = null;

    /** swaps translations without a resource reload */
    private static void setLanguage(Minecraft mc, String code) {
        try {
            if (code == null) {
                if (savedLangObj != null) {
                    net.minecraft.locale.Language.inject(savedLangObj);
                    savedLangObj = null;
                }
                return;
            }
            savedLangObj = net.minecraft.locale.Language.getInstance();
            var lang = net.minecraft.client.resources.language.ClientLanguage.loadFrom(
                    mc.getResourceManager(), java.util.List.of("en_us", code), false);
            net.minecraft.locale.Language.inject(lang);
        } catch (Throwable t) {
            savedLangObj = null;  // swap not available on this build, give up quietly
        }
    }

    @SubscribeEvent
    static void onGhostItem(RenderGuiLayerEvent.Post event) {
        if (!VanillaGuiLayers.HOTBAR.equals(event.getName())) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        long end = player.getData(WitchModAttachments.BEDROCK_GHOST_ITEM);
        if (end == Long.MIN_VALUE || mc.level.getGameTime() >= end) {
            return;
        }
        if (end != ghostSeed) {
            ghostSeed = end;
            ghostStack = new ItemStack(GHOST_ITEMS[(int) Math.floorMod(end, GHOST_ITEMS.length)]);
        }
        GuiGraphics g = event.getGuiGraphics();
        int x = g.guiWidth() / 2 - 90 + player.getInventory().selected * 20 + 3;
        int y = g.guiHeight() - 16 - 3;
        g.renderItem(ghostStack, x, y);
    }

    @SubscribeEvent
    static void onBsodGlitch(RenderGuiEvent.Post event) {
        if (!bsodGlitchPhase) {
            return;
        }
        // photosensitivity: steady dim instead of the stutter
        if (com.oliver.witchmod.ClientConfig.reduceFlashing()) {
            GuiGraphics gg = event.getGuiGraphics();
            gg.fill(0, 0, gg.guiWidth(), gg.guiHeight(), 0x60000000);
            return;
        }
        // 90ms buckets, black a third of the time, reads as stutter not flashing
        if ((System.currentTimeMillis() / 90L) % 3L == 0L) {
            GuiGraphics g = event.getGuiGraphics();
            g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0xF0000000);
        }
    }

    private static final net.minecraft.resources.ResourceLocation VIBRANT_SHADER =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(WitchMod.MODID, "shaders/post/bedrock_vibrant.json");
    private static boolean vibrantActive = false;
    private static boolean vibrantFailed = false;

    private static void tickVibrant(Minecraft mc, LocalPlayer player) {
        long end = player.getData(WitchModAttachments.BEDROCK_TEXTURE_FLICKER);
        boolean want = mc.level != null && end != Long.MIN_VALUE && mc.level.getGameTime() < end
                && com.oliver.witchmod.ClientConfig.postShadersEnabled();
        if (want && !vibrantActive && !vibrantFailed) {
            try {
                mc.gameRenderer.loadEffect(VIBRANT_SHADER);
                vibrantActive = true;
            } catch (Throwable t) {
                vibrantFailed = true;
            }
        } else if (!want && vibrantActive) {
            mc.gameRenderer.shutdownEffect();
            vibrantActive = false;
        }
    }
}
