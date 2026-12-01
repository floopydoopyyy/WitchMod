package com.oliver.witchmod.effects.blessings;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.effects.Blessings;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectCostTier;
import com.oliver.witchmod.data.EffectState;
import com.mojang.serialization.Codec;

/**
 * the wind blows good stuff your way. as you walk, every so often an item drifts across your view on a breeze. the
 * point is the "ooo whats that" moment, so it has to actually cross in front of you
 */
public final class BlessingWindfall extends Effect {
    private static final Map<UUID, Integer> NEXT = EffectState.saved("windfall/next", Codec.INT);

    private static final Map<UUID, List<Drifting>> ACTIVE = EffectState.session("windfall/active");

    /** a live item plus when it spawned */
    private record Drifting(ItemEntity entity, int spawnedAt) {}

    /** below this you count as standing still */
    private static final double MOVING_SPEED_SQR = 0.0025 * 0.0025;

    private static final Item[] BENEFICIAL = {
            Items.BREAD, Items.COOKED_BEEF, Items.APPLE, Items.GOLDEN_CARROT, Items.CARROT, Items.WHEAT,
            Items.IRON_INGOT, Items.GOLD_INGOT, Items.EMERALD, Items.COAL, Items.REDSTONE, Items.LAPIS_LAZULI,
            Items.ARROW, Items.ENDER_PEARL, Items.EXPERIENCE_BOTTLE, Items.IRON_NUGGET, Items.STRING,
            Items.LEATHER, Items.BONE, Items.SLIME_BALL, Items.GLOWSTONE_DUST, Items.BOOK, Items.FEATHER,
            Items.FLINT, Items.GUNPOWDER, Items.HONEYCOMB, Items.AMETHYST_SHARD, Items.COPPER_INGOT
    };

    /** the odd dud so it's not a free item tap */
    private static final Item[] JUNK = {
            Items.STICK, Items.ROTTEN_FLESH, Items.DIRT, Items.GRAVEL, Items.POISONOUS_POTATO,
            Items.WHEAT_SEEDS, Items.DEAD_BUSH, Items.CACTUS, Items.COBBLESTONE, Items.WOODEN_HOE
    };

    /** high tier pool, the luck synergy unlocks it */
    private static final Item[] HIGH_TIER = {
            Items.DIAMOND, Items.EMERALD, Items.GOLD_BLOCK, Items.IRON_BLOCK, Items.NETHERITE_SCRAP,
            Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.EXPERIENCE_BOTTLE, Items.ENDER_PEARL,
            Items.ENDER_EYE, Items.NAME_TAG, Items.SADDLE, Items.TOTEM_OF_UNDYING, Items.DIAMOND
    };

    public BlessingWindfall() {
        super(EffectCategory.BLESSING, EffectCostTier.MINOR, 24, () -> Items.WIND_CHARGE);
    }

    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> scryingDetail(ServerPlayer target) {
        int next = NEXT.getOrDefault(target.getUUID(), 0);
        return java.util.Optional.of(net.minecraft.network.chat.Component.translatable(
                next <= 20 ? "witchmod.scry.windfall.imminent" : "witchmod.scry.windfall.cooldown"));
    }

    @Override
    public boolean discoversOnTrigger() {
        return true;
    }

    @Override
    public String debugForce(ServerPlayer target, String arg) {
        Item[] forced = arg != null && arg.equalsIgnoreCase("high") ? HIGH_TIER : null;
        return drift(target, forced) ? "a windfall drifted in" : "no clear air to float a windfall through right now";
    }

    @Override
    public java.util.List<String> debugArgs() {
        return java.util.List.of("high");
    }

    @Override
    public void onApply(ServerPlayer target, @Nullable ServerPlayer caster, int durationTicks) {
        NEXT.put(target.getUUID(), 40 + target.getRandom().nextInt(100));
        ACTIVE.put(target.getUUID(), new ArrayList<>());
    }

    @Override
    public void onRemove(ServerPlayer target) {
        NEXT.remove(target.getUUID());
        cullAll(target.getUUID());  // anything still in the air vanishes with it
    }

    @Override
    public void onTick(ServerPlayer target, int ticksRemaining) {
        cull(target);  // every tick so removal feels instant

        // half as often while standing still
        boolean moving = target.getDeltaMovement().horizontalDistanceSqr() >= MOVING_SPEED_SQR;
        if (!moving && (ticksRemaining & 1) == 0) {
            return;
        }

        int countdown = NEXT.computeIfAbsent(target.getUUID(), k -> rollInterval(target.getRandom()));
        if (countdown > 0) {
            NEXT.put(target.getUUID(), countdown - 1);
            return;
        }
        // only reset if a drift actually happened
        if (drift(target, null)) {
            NEXT.put(target.getUUID(), rollInterval(target.getRandom()));
            Blessings.WINDFALL.get().markDiscoveredByVictim(target);
        }
    }

    private static int rollInterval(RandomSource random) {
        int min = Config.WINDFALL_INTERVAL_MIN.get();
        int max = Math.max(min, Config.WINDFALL_INTERVAL_MAX.get());
        return min + random.nextInt(max - min + 1);
    }

    private static void cull(ServerPlayer target) {
        List<Drifting> items = ACTIVE.get(target.getUUID());
        if (items == null || items.isEmpty()) {
            return;
        }
        double walkAway = Config.WINDFALL_WALK_AWAY_DISTANCE.get();
        double walkAwaySqr = walkAway * walkAway;
        int lifespan = Config.WINDFALL_ITEM_LIFESPAN.get();

        Iterator<Drifting> it = items.iterator();
        while (it.hasNext()) {
            Drifting d = it.next();
            ItemEntity e = d.entity();
            if (e.isRemoved() || e.getItem().isEmpty()) {
                it.remove();
                continue;
            }
            boolean tooOld = e.tickCount - d.spawnedAt() >= lifespan;
            boolean tooFar = e.distanceToSqr(target) > walkAwaySqr;
            if (tooOld || tooFar) {
                e.discard();
                it.remove();
            }
        }
    }

    private static void cullAll(UUID id) {
        List<Drifting> items = ACTIVE.remove(id);
        if (items == null) {
            return;
        }
        for (Drifting d : items) {
            if (!d.entity().isRemoved()) {
                d.entity().discard();
            }
        }
    }

    private static boolean drift(ServerPlayer target, @Nullable Item[] forcedPool) {
        ServerLevel level = target.serverLevel();
        RandomSource random = target.getRandom();

        Vec3 look = target.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0.0, look.z);
        if (forward.lengthSqr() < 1.0e-4) {
            forward = new Vec3(0.0, 0.0, 1.0);
        }
        forward = forward.normalize();
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

        // blows left/right across your path so it actually crosses
        int side = random.nextBoolean() ? 1 : -1;
        Vec3 wind = right.scale(side).add(forward.scale((random.nextDouble() - 0.5) * 0.5)).normalize();

        Vec3 eye = target.getEyePosition();
        double ahead = 3.0 + random.nextDouble() * 3.0;
        double upwind = 4.0 + random.nextDouble() * 2.0;
        Vec3 crossPoint = eye.add(forward.scale(ahead)).add(0.0, -0.5 + random.nextDouble(), 0.0);
        Vec3 spawn = crossPoint.subtract(wind.scale(upwind));

        // needs clear air along the path or it looks like it phases through walls
        if (!isOpenAir(level, spawn) || !isOpenAir(level, spawn.add(wind.scale(1.5)))
                || !isOpenAir(level, spawn.add(wind.scale(3.0)))) {
            return false;
        }

        Item[] pool = choosePool(target, random, forcedPool);
        int maxCount = pool == HIGH_TIER ? 2 : 4;
        ItemStack stack = new ItemStack(pool[random.nextInt(pool.length)], 1 + random.nextInt(maxCount));

        ItemEntity item = new ItemEntity(level, spawn.x, spawn.y, spawn.z, stack);
        item.setDeltaMovement(wind.x * 0.14, 0.0, wind.z * 0.14);
        item.setNoGravity(true);
        item.setPickUpDelay(20);   // brief grace so it cant be hoovered instantly
        item.lifespan = Integer.MAX_VALUE;  // we remove it ourselves so it never despawns early
        level.addFreshEntity(item);

        ACTIVE.computeIfAbsent(target.getUUID(), k -> new ArrayList<>()).add(new Drifting(item, item.tickCount));

        // no sound, oliver's call
        level.sendParticles(ParticleTypes.CLOUD, spawn.x, spawn.y, spawn.z, 6, 0.3, 0.2, 0.3, 0.04);
        return true;
    }

    private static Item[] choosePool(ServerPlayer target, RandomSource random, @Nullable Item[] forced) {
        if (forced != null) {
            return forced;
        }
        boolean luck = com.oliver.witchmod.synergy.Synergies.FORTUNATE_WINDS.activeFor(target);
        if (luck && random.nextDouble() < Config.WINDFALL_HIGH_TIER_CHANCE.get()) {
            return HIGH_TIER;
        }
        // luck drops the junk entirely
        return luck || random.nextDouble() < Config.WINDFALL_BENEFICIAL_CHANCE.get() ? BENEFICIAL : JUNK;
    }

    private static boolean isOpenAir(ServerLevel level, Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getFluidState(pos).isEmpty();
    }
}
