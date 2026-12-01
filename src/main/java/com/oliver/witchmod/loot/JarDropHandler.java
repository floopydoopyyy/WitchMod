package com.oliver.witchmod.loot;

import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.items.WitchModItems;

/**
 * mob drops that keep the mod about. witches always drop a bit of essence, and undead rarely drop jars, coins or a
 * grenade
 */
@EventBusSubscriber(modid = WitchMod.MODID)
public final class JarDropHandler {
    private JarDropHandler() {}

    @SubscribeEvent
    static void onLivingDrops(LivingDropsEvent event) {
        LivingEntity dead = event.getEntity();
        RandomSource rng = dead.getRandom();
        Level level = dead.level();

        if (dead instanceof Witch) {
            int essence = 0;
            for (int i = 0; i < Config.WITCH_ESSENCE_ROLLS.get(); i++) {
                if (rng.nextInt(100) < Config.WITCH_ESSENCE_ROLL_CHANCE.get()) {
                    essence++;
                }
            }
            if (essence > 0) {
                addDrop(event, level, dead, new ItemStack(WitchModItems.CURSED_ESSENCE.get(), essence));
            }
        }

        // gated so mob farms cant clog with them, needs a player kill by default
        if (!Config.JAR_DROPS_ENABLED.get() || !Config.JAR_MOB_DROPS_ENABLED.get() || !killedByPlayer(event)) {
            return;
        }
        int oneIn = oneInFor(dead);
        if (oneIn <= 0 || rng.nextInt(oneIn) != 0) {
            return;
        }
        ItemStack special = rollSpecial(rng);
        if (!special.isEmpty()) {
            addDrop(event, level, dead, special);
        }
    }

    private static boolean killedByPlayer(LivingDropsEvent event) {
        if (Config.SPECIAL_DROP_REQUIRE_PLAYER_KILL.get()) {
            return event.getSource().getEntity() instanceof net.minecraft.world.entity.player.Player;
        }
        return event.isRecentlyHit();
    }

    private static ItemStack rollSpecial(RandomSource rng) {
        int grenadeOneIn = Config.GRENADE_SPECIAL_ONE_IN.get();
        if (grenadeOneIn > 0 && rng.nextInt(grenadeOneIn) == 0) {
            return new ItemStack(WitchModItems.HOLY_HAND_GRENADE.get());
        }
        if (rng.nextInt(100) < Config.SPECIAL_DROP_COIN_CHANCE.get()) {
            Item coin = switch (rng.nextInt(3)) {
                case 0 -> WitchModItems.CURSED_COIN.get();
                case 1 -> WitchModItems.BLESSED_COIN.get();
                default -> WitchModItems.EXECUTIONERS_COIN.get();
            };
            return new ItemStack(coin);
        }
        return NamedJars.rollStack(rng);
    }

    private static void addDrop(LivingDropsEvent event, Level level, LivingEntity dead, ItemStack stack) {
        event.getDrops().add(new ItemEntity(level, dead.getX(), dead.getY(0.5), dead.getZ(), stack));
    }

    private static int oneInFor(LivingEntity dead) {
        if (dead instanceof Witch) {
            return Config.JAR_WITCH_ONE_IN.get();
        }
        if (dead.isInvertedHealAndHarm()) {  // vanilla's undead test, modded undead included
            return Config.JAR_UNDEAD_ONE_IN.get();
        }
        return 0;
    }
}
