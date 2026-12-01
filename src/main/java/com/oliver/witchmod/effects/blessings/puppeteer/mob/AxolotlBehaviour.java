package com.oliver.witchmod.effects.blessings.puppeteer.mob;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.effects.blessings.puppeteer.*;

import static com.oliver.witchmod.effects.blessings.puppeteer.Holds.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.Puppets.*;
import static com.oliver.witchmod.effects.blessings.puppeteer.mob.DolphinBehaviour.*;

/**
 * the axolotl. breathes anywhere (until it dries out), hold right click to play dead and everything leaves you alone
 */
public final class AxolotlBehaviour implements PuppetBehaviour {
    public static final AxolotlBehaviour INSTANCE = new AxolotlBehaviour();

    private AxolotlBehaviour() {}

    private static void tickAxolotl(ServerPlayer player, int ticksRemaining) {
        // amphibious, never drowns, it only dries out
        player.setAirSupply(player.getMaxAirSupply());
        tickHold(player, PuppetType.AXOLOTL);
        if (!playingDead(player)) {
            tickMoisture(player, Config.PUPPETEER_AXOLOTL_MOISTURE_TICKS.get());
            return;
        }
        // playing dead pauses the dry-out
        if (ticksRemaining % 10 == 0) {
            scaleHeal(player, Config.PUPPETEER_AXOLOTL_PLAY_DEAD_REGEN.get().floatValue() / 2.0F);
        }
        if (ticksRemaining % 5 == 0) {
            double r = Config.PUPPETEER_AXOLOTL_PLAY_DEAD_RADIUS.get();
            for (Mob mob : player.serverLevel().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(r),
                    // hasmemoryvalue first, getmemory throws on a brain without it
                    m -> m.getTarget() == player || m.getBrain().hasMemoryValue(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET)
                            && m.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET).orElse(null) == player)) {
                mob.setTarget(null);
                mob.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET);
                if (mob instanceof net.minecraft.world.entity.NeutralMob neutral) {
                    neutral.stopBeingAngry();
                }
                mob.setLastHurtByMob(null);
            }
        }
    }

    private static boolean playingDead(Player player) {
        return PuppetType.byId(player.getData(WitchModAttachments.PUPPET_TYPE)) == PuppetType.AXOLOTL
                && player.getData(WitchModAttachments.PUPPET_FUSE) > 0;
    }

    @Override
    public void tick(ServerPlayer player, PuppetType type, int ticksRemaining) {
        tickAxolotl(player, ticksRemaining);
    }

    @Override
    public void releaseHeld(ServerPlayer player, PuppetType type, int charge) {
        if (charge > 0) {
            Puppets.cooldown(player, Config.PUPPETEER_AXOLOTL_PLAY_DEAD_COOLDOWN_TICKS.get());
        }
    }

    @Override
    public boolean blocksMelee(Player player, PuppetType type, Entity target) {
        return playingDead(player);
    }

    /** nothing picks a fight with it while it's playing dead, not even what it bit */
    @Override
    public boolean untargetable(ServerPlayer player, PuppetType type) {
        return playingDead(player);
    }
}
