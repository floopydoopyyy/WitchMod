package com.oliver.witchmod.effects.blessings.puppeteer.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.blessings.puppeteer.PuppetGroup;
import com.oliver.witchmod.effects.blessings.puppeteer.PuppetType;
import com.oliver.witchmod.effects.blessings.puppeteer.mob.SlimeBehaviour;
import com.oliver.witchmod.network.WitchModNetwork;

import static com.oliver.witchmod.effects.blessings.puppeteer.client.PuppetDummies.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.client.PuppetMovement.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.client.PuppetSenses.*;

/**
 * client side of puppeteer. possessed players are drawn as their puppet, and your own inputs get reported to the server
 * since half of them never reach it otherwise
 */
@EventBusSubscriber(modid = WitchMod.MODID, value = Dist.CLIENT)
public final class PuppeteerClient {
    static final Map<UUID, String> LAST_TYPE = new HashMap<>();

    static boolean held;

    static boolean attackHeld;

    static boolean witchLeavePrev;

    private PuppeteerClient() {}

    static String typeOf(Player player) {
        return player.getData(WitchModAttachments.PUPPET_TYPE);
    }

    /** a swing at thin air never reaches the server, report it */
    @SubscribeEvent
    static void onSwingKey(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        Player player = Minecraft.getInstance().player;
        PuppetType own = player == null ? null : PuppetType.byId(typeOf(player));
        if (event.isAttack() && own != null && own.behaviour().usesLeftClick(own)) {
            WitchModNetwork.sendPuppetSwing();
        }
    }

    /** a puppet with a belt scrolls it instead of the hotbar */
    @SubscribeEvent
    static void onScroll(net.neoforged.neoforge.client.event.InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        PuppetType own = mc.player == null ? null : PuppetType.byId(typeOf(mc.player));
        if (own == null || mc.screen != null || mc.player.isShiftKeyDown() || !own.behaviour().scrolls(own)) {
            return;
        }
        double dy = event.getScrollDeltaY();
        if (dy != 0.0) {
            event.setCanceled(true);
            WitchModNetwork.sendPuppetSpell(dy > 0 ? -1 : 1);
        }
    }

    static boolean binding(Player player) {
        return player.getData(WitchModAttachments.PUPPET_BINDING_END) > player.level().getGameTime();
    }

    /** no inventory while you're a puppet, it's all stashed anyway */
    @SubscribeEvent
    static void onScreenOpen(ScreenEvent.Opening event) {
        Player player = Minecraft.getInstance().player;
        if (player != null && (!typeOf(player).isEmpty() || binding(player))
                && (event.getNewScreen() instanceof InventoryScreen || event.getNewScreen() instanceof CreativeModeInventoryScreen)) {
            event.setCanceled(true);
        }
    }

    /** the drop key lets a fox let go, vanilla's drop does nothing with a stashed inventory */
    @SubscribeEvent
    static void onFoxDropKey(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null
                || PuppetType.byId(typeOf(mc.player)) != PuppetType.FOX) {
            return;
        }
        boolean pressed = false;
        while (mc.options.keyDrop.consumeClick()) {
            pressed = true;
        }
        if (pressed) {
            WitchModNetwork.sendPuppetDrop();
        }
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            PuppetDummies.clearAll();
            LAST_TYPE.clear();
            held = false;
            PuppetMovement.reset();
            return;
        }
        PuppetType own = mc.player == null ? null : PuppetType.byId(typeOf(mc.player));
        // left click is always a puppet action, never mining, but vanilla's 10 tick miss delay still applies so zero it
        if (own != null) {
            ((com.oliver.witchmod.mixin.MinecraftMissTimeAccessor) mc).witchmodSetMissTime(0);
        }
        // held moves: report right click held / let go on change
        boolean want = own != null && own.move().held() && !own.move().vanillaUse() && mc.screen == null
                && mc.options.keyUse.isDown() && !mc.player.isShiftKeyDown();
        boolean wantAttack = own != null && own.behaviour().holdsAttack(own)
                && mc.screen == null && mc.options.keyAttack.isDown();
        if (wantAttack != attackHeld) {
            attackHeld = wantAttack;
            WitchModNetwork.sendPuppetAttackHold(wantAttack);
        }
        if (want != held) {
            held = want;
            WitchModNetwork.sendPuppetFuse(want);
        }
        // the witch's potions sit on a vanilla cooldown that suppresses the right click, so crouch+use is detected here
        // instead
        boolean witchLeave = own == PuppetType.WITCH && mc.screen == null
                && mc.options.keyUse.isDown() && mc.player != null && mc.player.isShiftKeyDown();
        if (witchLeave && !witchLeavePrev) {
            WitchModNetwork.sendPuppetAction();
        }
        witchLeavePrev = witchLeave;
        // the camera follows the puppet's eye height, re-measure on change
        for (Player p : mc.level.players()) {
            String type = typeOf(p);
            PuppetType puppet = PuppetType.byId(type);
            if (puppet != null && puppet.group() == PuppetGroup.SLIME) {
                type += "#" + SlimeBehaviour.slimeSize(p);  // a split slime is smaller, re-measure
            }
            if (puppet == PuppetType.WARDEN) {
                // its eyes sink as it digs
                type += "#" + com.oliver.witchmod.effects.blessings.puppeteer.mob.WardenBehaviour.state(p) + "#"
                        + Math.round(com.oliver.witchmod.effects.blessings.puppeteer.mob.WardenBehaviour.digProgress(p, 0.0F) * 30.0F);
            }
            if (!type.equals(LAST_TYPE.put(p.getUUID(), type))) {
                p.refreshDimensions();
            }
        }
        if (mc.player != null) {
            PuppetMovement.tickLocal(mc, own);
            PuppetSenses.tickStarers(mc);
            PuppetSenses.tickShulker(mc);
            PuppetSenses.tickEnderMarker(mc);
        }
        PuppetDummies.tickAnimations(mc);
    }

    @SubscribeEvent
    static void onRightClickEmpty(PlayerInteractEvent.RightClickEmpty event) {
        if (event.getHand() == InteractionHand.MAIN_HAND && !typeOf(event.getEntity()).isEmpty()) {
            WitchModNetwork.sendPuppetAction();
        }
    }
}
