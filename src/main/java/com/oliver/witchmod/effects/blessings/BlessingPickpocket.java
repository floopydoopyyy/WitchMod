package com.oliver.witchmod.effects.blessings;

import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.effects.Blessings;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectUtil;

/**
 * light fingers. stand right up against someone and you might lift a random item off them, way more likely from behind.
 * prefers their backpack so you rarely grab what they're holding
 */
public final class BlessingPickpocket extends Effect {
    private static final int HOTBAR_SLOTS = 9;

    public BlessingPickpocket() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 35, () -> Items.STRING);
    }

    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> scryingDetail(ServerPlayer target) {
        double r = Config.PICKPOCKET_RADIUS.get();
        boolean near = !target.serverLevel().getEntitiesOfClass(ServerPlayer.class,
                target.getBoundingBox().inflate(r + 1), p -> p != target).isEmpty();
        return java.util.Optional.of(net.minecraft.network.chat.Component.translatable(
                near ? "witchmod.scry.pickpocket.mark" : "witchmod.scry.pickpocket.none"));
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public String debugForce(ServerPlayer target, String arg) {
        for (ServerPlayer p : target.serverLevel().getEntitiesOfClass(ServerPlayer.class,
                target.getBoundingBox().inflate(8.0), p -> p != target && p.isAlive())) {
            if ("snack".equals(arg)) {
                // forces the snack thief steal for testing
                return PickpocketSnack.steal(target, p)
                        ? "snatched and ate a food from " + p.getName().getString()
                        : p.getName().getString() + " has no food you can eat right now";
            }
            attemptSteal(target, p);
            return "attempted to pickpocket " + p.getName().getString();
        }
        return "no other player nearby to pickpocket";
    }

    @Override
    public java.util.List<String> debugArgs() {
        return java.util.List.of("snack");
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        PickpocketSnack.tick(target);  // snack thief synergy has its own clock
        if (!EffectUtil.every(ticksRemaining, Config.PICKPOCKET_CHECK_INTERVAL.get())) {
            return;
        }
        for (ServerPlayer victim : marksNear(target)) {
            attemptSteal(target, victim);
        }
    }

    @Override
    public void onRemove(ServerPlayer target) {
        PickpocketSnack.clear(target);
    }

    static java.util.List<ServerPlayer> marksNear(ServerPlayer thief) {
        double radius = Config.PICKPOCKET_RADIUS.get();
        return thief.serverLevel().getPlayers(p -> p != thief && p.isAlive()
                && !p.isSpectator() && !p.isCreative() && p.distanceToSqr(thief) <= radius * radius);
    }

    private static void attemptSteal(ServerPlayer thief, ServerPlayer victim) {
        double chance = Config.PICKPOCKET_BASE_CHANCE.get();
        if (isBehind(victim, thief)) {
            chance *= Config.PICKPOCKET_BEHIND_MULT.get();
            // thievery synergies: sneakier from behind, a form beats just being unseen
            if (thief.getData(com.oliver.witchmod.data.WitchModAttachments.PROPHUNT_BLOCK) >= 0
                    || thief.getData(com.oliver.witchmod.data.WitchModAttachments.DISGUISE_TYPE) >= 0) {
                chance *= Config.PICKPOCKET_DISGUISE_MULT.get();
            } else if (com.oliver.witchmod.synergy.Synergies.THIEVING_SHADOW.activeFor(thief)) {
                chance *= Config.PICKPOCKET_UNSEEN_MULT.get();
            }
        }
        if (thief.getRandom().nextDouble() >= chance) {
            return;
        }

        int slot = pickSlot(victim, thief.getRandom());
        if (slot < 0) {
            return;
        }
        ItemStack inSlot = victim.getInventory().getItem(slot);
        ItemStack attempt = inSlot.copy();
        thief.getInventory().add(attempt);             // add() adds what fits, attempt becomes the leftover
        int taken = inSlot.getCount() - attempt.getCount();
        if (taken <= 0) {
            return;  // pockets full, nothing moves
        }
        victim.getInventory().removeItem(slot, taken);
        thief.playNotifySound(SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.3F, 1.4F);  // quiet, thief only
        Blessings.PICKPOCKET.get().markDiscoveredByVictim(thief);
    }

    private static boolean isBehind(ServerPlayer victim, ServerPlayer thief) {
        Vec3 look = victim.getLookAngle();
        Vec3 toThief = thief.position().subtract(victim.position());
        return look.x * toThief.x + look.z * toThief.z < 0.0;  // horizontal dot < 0 = behind
    }

    /** random non-empty slot, hotbar weighted down */
    private static int pickSlot(ServerPlayer victim, RandomSource random) {
        NonNullList<ItemStack> items = victim.getInventory().items;
        double hotbarWeight = Config.PICKPOCKET_HOTBAR_WEIGHT.get();
        double total = 0.0;
        for (int i = 0; i < items.size(); i++) {
            if (!items.get(i).isEmpty()) {
                total += i < HOTBAR_SLOTS ? hotbarWeight : 1.0;
            }
        }
        if (total <= 0.0) {
            return -1;
        }
        double roll = random.nextDouble() * total;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).isEmpty()) {
                continue;
            }
            roll -= i < HOTBAR_SLOTS ? hotbarWeight : 1.0;
            if (roll < 0.0) {
                return i;
            }
        }
        return -1;
    }
}
