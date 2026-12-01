package com.oliver.witchmod.effects.blessings.puppeteer;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

import com.oliver.witchmod.data.WitchModAttachments;

/**
 * a puppet's controls as the hud shows them. common code describes them (key, how it's pressed, what it does, when it's
 * ready), the client draws them with your real key names
 */
public final class PuppetControls {
    public enum Key { USE, ATTACK, SNEAK, JUMP, DROP, FORWARD, SCROLL }

    public enum Press { TAP, HOLD, DOUBLE_TAP }

    public record Input(Key key, Press press) {}

    /** ready = game time, 0 or past = now */
    public record Line(List<Input> keys, Component label, long readyAt) {}

    private final List<Line> lines = new ArrayList<>();

    public static Input tap(Key key) {
        return new Input(key, Press.TAP);
    }

    public static Input hold(Key key) {
        return new Input(key, Press.HOLD);
    }

    public static Input doubleTap(Key key) {
        return new Input(key, Press.DOUBLE_TAP);
    }

    public PuppetControls add(Input input, String labelKey, long readyAt) {
        return add(List.of(input), Component.translatable(labelKey), readyAt);
    }

    public PuppetControls add(List<Input> keys, Component label, long readyAt) {
        lines.add(new Line(keys, label, readyAt));
        return this;
    }

    /** a status line with no key */
    public PuppetControls note(Component text) {
        return add(List.of(), text, 0L);
    }

    public List<Line> lines() {
        return lines;
    }

    // the usual move line

    public static Input moveInput(PuppetMove move) {
        return switch (move) {
            case POUNCE -> tap(Key.ATTACK);
            case FLY -> doubleTap(Key.JUMP);
            default -> move.held() ? hold(Key.USE) : tap(Key.USE);
        };
    }

    /** never on a cooldown for fuse, bow and crossbow */
    public static long moveReady(Player player, PuppetMove move) {
        return switch (move) {
            case FUSE, BOW, CROSSBOW, FLY -> 0L;
            case EGG, VOLLEY -> player.getData(WitchModAttachments.PUPPET_ACTION2_READY);
            default -> player.getData(WitchModAttachments.PUPPET_ACTION_READY);
        };
    }

    public PuppetControls addMove(Player player, PuppetType type) {
        PuppetMove move = type.move();
        if (move != PuppetMove.NONE) {
            add(moveInput(move), move.labelKey(), moveReady(player, move));
        }
        return this;
    }

    public static long ready(Player player) {
        return player.getData(WitchModAttachments.PUPPET_ACTION_READY);
    }

    public static long ready2(Player player) {
        return player.getData(WitchModAttachments.PUPPET_ACTION2_READY);
    }
}
