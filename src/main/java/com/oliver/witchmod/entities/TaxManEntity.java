package com.oliver.witchmod.entities;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.TaxBank;
import com.oliver.witchmod.data.TaxManLines;
import com.oliver.witchmod.data.TaxValues;
import com.oliver.witchmod.data.WitchModTags;

/**
 * the tax man. unkillable, unpushable, turns up for the taxes curse and actually walks your property opening chests and
 * taking stuff by value. if you've got your stuff in an ender chest he places his own and rifles yours, nice try. also
 * delivers the bank back for payday
 */
public final class TaxManEntity extends Mob {
    private enum Phase { ARRIVING, TRAVELLING, RIFLING, LEAVING }

    private static final double REACH = 2.2;

    private Phase phase = Phase.ARRIVING;
    private int phaseTicks;
    private int takenValue;
    private int emptyHandedSweeps;
    private boolean placedEnderChest;
    @Nullable
    private BlockPos enderChestPos;
    @Nullable
    private BlockPos openContainer;
    @Nullable
    private BlockPos targetContainer;
    @Nullable
    private ItemEntity targetItem;
    private boolean targetingVictim;
    private boolean enderChestTarget;  // his placed ender chest, rifling yours
    @Nullable
    private UUID victimId;
    private final List<BlockPos> searched = new ArrayList<>();

    // delivery mode, the payday blessing
    private boolean delivering;
    private boolean paidOut;
    private int deliveryTicks;
    private int leaveTimer;

    public TaxManEntity(EntityType<? extends TaxManEntity> type, Level level) {
        super(type, level);
        setInvulnerable(true);
        setPersistenceRequired();
        setCustomNameVisible(true);
        setCustomName(Component.translatable("witchmod.name.tax_man"));
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 100.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)       // unhurried but purposeful
                .add(Attributes.FOLLOW_RANGE, 32.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    public void assignVictim(ServerPlayer victim) {
        this.victimId = victim.getUUID();
    }

    public void assignDelivery(ServerPlayer recipient) {
        this.victimId = recipient.getUUID();
        this.delivering = true;
    }

    public boolean hasPaidOut() {
        return paidOut;
    }

    // unkillable and unmovable, but not motionless

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;  // you cannot fight the taxman
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity entity) {
        // he doesnt get shoved
    }

    @Override
    public void push(double x, double y, double z) {
    }

    @Override
    public boolean isPersistenceRequired() {
        return true;
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return false;
    }

    /** a delivery one's a one-off, not saved, so a reload cant give a double payday */
    @Override
    public boolean shouldBeSaved() {
        return !delivering && super.shouldBeSaved();
    }

    // the visit

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel serverLevel)) {
            return;
        }
        phaseTicks++;
        ServerPlayer victim = victimId == null ? null
                : serverLevel.getServer().getPlayerList().getPlayer(victimId);

        if (delivering) {
            tickDelivery(serverLevel, victim);
            return;
        }

        // watches you whenever he's not reading a chest, being watched by a bureaucrat is most of it
        if (victim != null && phase != Phase.RIFLING) {
            getLookControl().setLookAt(victim, 30.0F, 30.0F);
        }

        switch (phase) {
            case ARRIVING -> tickArriving(serverLevel, victim);
            case TRAVELLING -> tickTravelling(serverLevel, victim);
            case RIFLING -> tickRifling(serverLevel, victim);
            case LEAVING -> {
                if (phaseTicks >= Config.TAXES_LEAVE_TICKS.get()) {
                    depart(serverLevel);
                }
            }
        }
    }

    // delivery

    private void tickDelivery(ServerLevel level, @Nullable ServerPlayer recipient) {
        if (recipient == null) {
            depart(level);
            return;
        }
        getLookControl().setLookAt(recipient, 30.0F, 30.0F);

        if (!paidOut) {
            deliveryTicks++;
            // walk in, but pay out where he stands if something's in the way
            if (distanceToSqr(recipient) > REACH * REACH && deliveryTicks < 300) {
                getNavigation().moveTo(recipient, 1.0);
                return;
            }
            payOut(level, recipient);
            leaveTimer = 40;  // stand a moment so it reads as a hand-off
            return;
        }

        getNavigation().stop();
        if (--leaveTimer <= 0) {
            depart(level);
        }
    }

    /** empty the bank in front of them, or a random gift if it's empty */
    private void payOut(ServerLevel level, ServerPlayer recipient) {
        paidOut = true;
        say(recipient, "refund");

        List<ItemStack> payout = TaxBank.get(level.getServer()).withdrawAll();
        if (payout.isEmpty()) {
            payout = rollGift(getRandom());
        }
        for (ItemStack stack : payout) {
            if (stack.isEmpty()) {
                continue;
            }
            ItemEntity drop = new ItemEntity(level, getX(), getY() + 0.5, getZ(), stack.copy());
            drop.setDeltaMovement(0.0, 0.12, 0.0);
            drop.setNoPickUpDelay();
            level.addFreshEntity(drop);
        }
        swing(InteractionHand.MAIN_HAND);
        level.playSound(null, blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.NEUTRAL, 0.6F, 1.4F);
    }

    private static List<ItemStack> rollGift(net.minecraft.util.RandomSource random) {
        List<ItemStack> gift = new ArrayList<>();
        gift.add(new ItemStack(Items.EMERALD, 1 + random.nextInt(Config.TAXMAN_GIFT_EMERALDS_MAX.get())));
        gift.add(new ItemStack(Items.GOLD_INGOT, 1 + random.nextInt(Config.TAXMAN_GIFT_GOLD_MAX.get())));
        int diamondMax = Config.TAXMAN_GIFT_DIAMONDS_MAX.get();
        int diamonds = Math.min(random.nextInt(diamondMax + 1), random.nextInt(diamondMax + 1));  // biased to 0
        if (diamonds > 0) {
            gift.add(new ItemStack(Items.DIAMOND, diamonds));
        }
        return gift;
    }

    private void tickArriving(ServerLevel level, @Nullable ServerPlayer victim) {
        if (phaseTicks == 1) {
            say(victim, "arrive");
            level.playSound(null, blockPosition(), SoundEvents.ILLUSIONER_PREPARE_MIRROR,
                    SoundSource.NEUTRAL, 0.8F, 1.2F);
        }
        // walks up to you first so it starts with him approaching
        if (victim != null && distanceToSqr(victim) > 9.0) {
            getNavigation().moveTo(victim, 1.0);
        }
        if (phaseTicks >= Config.TAXES_ARRIVE_TICKS.get()) {
            say(victim, "searching");
            chooseNextTarget(level, victim);
        }
    }

    private void tickTravelling(ServerLevel level, @Nullable ServerPlayer victim) {
        if (takenValue >= Config.TAXES_HAUL_CAP.get()) {
            say(victim, "satisfied");
            enter(Phase.LEAVING);
            return;
        }

        if (targetContainer != null) {
            if (within(targetContainer)) {
                openLid(level, targetContainer);
                enter(Phase.RIFLING);
                return;
            }
            getNavigation().moveTo(targetContainer.getX() + 0.5, targetContainer.getY(),
                    targetContainer.getZ() + 0.5, 1.0);
            getLookControl().setLookAt(targetContainer.getX() + 0.5, targetContainer.getY() + 0.5,
                    targetContainer.getZ() + 0.5);
        } else if (targetItem != null && targetItem.isAlive()) {
            if (distanceToSqr(targetItem) <= REACH * REACH) {
                collectFloorItem(level, victim);
                return;
            }
            getNavigation().moveTo(targetItem, 1.0);
            getLookControl().setLookAt(targetItem, 30.0F, 30.0F);
        } else if (targetingVictim && victim != null) {
            if (distanceToSqr(victim) <= REACH * REACH) {
                frisk(level, victim);
                return;
            }
            getNavigation().moveTo(victim, 1.0);
        } else {
            chooseNextTarget(level, victim);
            return;
        }

        // couldnt get there, give up rather than walk into a wall forever
        if (phaseTicks > 60) {
            markSearched(targetContainer);
            chooseNextTarget(level, victim);
        }
    }

    private void tickRifling(ServerLevel level, @Nullable ServerPlayer victim) {
        if (targetContainer == null) {
            enter(Phase.TRAVELLING);
            return;
        }
        getLookControl().setLookAt(targetContainer.getX() + 0.5, targetContainer.getY() + 0.5,
                targetContainer.getZ() + 0.5);
        getNavigation().stop();

        if (phaseTicks % Config.TAXES_COLLECT_INTERVAL.get() != 0) {
            return;
        }
        // his ender chest shows your ender inventory, so rifle that
        boolean took;
        if (enderChestTarget) {
            took = victim != null && takeOneFrom(victim.getEnderChestInventory(), victim);
        } else {
            BlockEntity blockEntity = level.getBlockEntity(targetContainer);
            took = blockEntity instanceof Container container && takeOneFrom(container, victim);
        }
        if (took) {
            swing(InteractionHand.MAIN_HAND);
            level.playSound(null, blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.6F, 0.8F);
            return;
        }
        // nothing left, shut it and move on
        closeLid(level);
        markSearched(targetContainer);
        chooseNextTarget(level, victim);
    }

    /** fixed order: containers, floor items, then you */
    private void chooseNextTarget(ServerLevel level, @Nullable ServerPlayer victim) {
        closeLid(level);
        targetContainer = null;
        targetItem = null;
        targetingVictim = false;
        enderChestTarget = false;

        targetContainer = nearestUnsearchedContainer(level);
        if (targetContainer != null) {
            enter(Phase.TRAVELLING);
            return;
        }
        targetItem = nearestValuableItem(level);
        if (targetItem != null) {
            enter(Phase.TRAVELLING);
            return;
        }
        if (victim != null && hasValuables(victim.getInventory())) {
            targetingVictim = true;
            enter(Phase.TRAVELLING);
            return;
        }

        emptyHandedSweeps++;
        if (emptyHandedSweeps == 1 && takenValue == 0) {
            say(victim, "empty_handed");
        }
        if (!placedEnderChest && emptyHandedSweeps >= Config.TAXES_ENDER_CHEST_AFTER.get()) {
            placeEnderChest(level, victim);
            enter(Phase.TRAVELLING);
            return;
        }
        if (emptyHandedSweeps >= Config.TAXES_GIVE_UP_SWEEPS.get() || takenValue > 0) {
            say(victim, takenValue > 0 ? "satisfied" : "gave_up");
            enter(Phase.LEAVING);
        } else {
            searched.clear();  // another lap in case something changed
            enter(Phase.TRAVELLING);
        }
    }

    private void collectFloorItem(ServerLevel level, @Nullable ServerPlayer victim) {
        if (targetItem != null && targetItem.isAlive() && deposit(targetItem.getItem().copy(), victim)) {
            swing(InteractionHand.MAIN_HAND);
            targetItem.discard();
            level.playSound(null, blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.6F, 0.8F);
        }
        targetItem = null;
        chooseNextTarget(level, victim);
    }

    private void frisk(ServerLevel level, @Nullable ServerPlayer victim) {
        if (victim != null) {
            takeOneFrom(victim.getInventory(), victim);
            swing(InteractionHand.MAIN_HAND);
        }
        targetingVictim = false;
        chooseNextTarget(level, victim);
    }

    // taking

    private boolean takeOneFrom(Container container, @Nullable ServerPlayer victim) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (!stack.is(WitchModTags.VALUABLES)) {
                continue;
            }
            if (!deposit(stack.copy(), victim)) {
                return false;  // bank full, leave it where it is
            }
            container.setItem(slot, ItemStack.EMPTY);
            container.setChanged();
            return true;
        }
        return false;
    }

    /** false = refused, dont remove the items */
    private boolean deposit(ItemStack stack, @Nullable ServerPlayer victim) {
        TaxBank bank = TaxBank.get(level().getServer());
        if (!bank.deposit(stack)) {
            say(victim, "bank_full");
            enter(Phase.LEAVING);
            return false;
        }
        takenValue += TaxValues.valueOf(stack);
        emptyHandedSweeps = 0;
        if (takenValue >= Config.TAXES_HAUL_CAP.get() / 2) {
            say(victim, "taking");
        }
        return true;
    }

    private static boolean hasValuables(Container container) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (container.getItem(slot).is(WitchModTags.VALUABLES)) {
                return true;
            }
        }
        return false;
    }

    // finding things

    @Nullable
    private BlockPos nearestUnsearchedContainer(ServerLevel level) {
        int radius = Config.TAXES_SCAN_RADIUS.get();
        BlockPos origin = blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;

        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-radius, -radius / 2, -radius),
                origin.offset(radius, radius / 2, radius))) {
            if (searched.contains(pos)) {
                continue;
            }
            BlockEntity blockEntity = level.getBlockEntity(pos);
            if (!(blockEntity instanceof Container container) || !hasValuables(container)) {
                continue;
            }
            double distance = pos.distSqr(origin);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = pos.immutable();
            }
        }
        return best;
    }

    @Nullable
    private ItemEntity nearestValuableItem(ServerLevel level) {
        AABB area = getBoundingBox().inflate(Config.TAXES_SCAN_RADIUS.get());
        ItemEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, area)) {
            if (!item.getItem().is(WitchModTags.VALUABLES)) {
                continue;
            }
            double distance = distanceToSqr(item);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = item;
            }
        }
        return best;
    }

    private boolean within(BlockPos pos) {
        return pos.distToCenterSqr(position()) <= REACH * REACH;
    }

    private void markSearched(@Nullable BlockPos pos) {
        if (pos != null && !searched.contains(pos)) {
            searched.add(pos.immutable());
        }
    }

    // lids

    /** the real lid animation, vanilla does it with a block event */
    private void openLid(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        level.blockEvent(pos, state.getBlock(), 1, 1);
        level.playSound(null, pos, chestSound(state, true), SoundSource.BLOCKS, 0.6F, 0.95F);
        openContainer = pos.immutable();
    }

    private void closeLid(ServerLevel level) {
        if (openContainer == null) {
            return;
        }
        BlockState state = level.getBlockState(openContainer);
        level.blockEvent(openContainer, state.getBlock(), 1, 0);
        level.playSound(null, openContainer, chestSound(state, false), SoundSource.BLOCKS, 0.6F, 0.95F);
        openContainer = null;
    }

    private static net.minecraft.sounds.SoundEvent chestSound(BlockState state, boolean opening) {
        if (state.is(Blocks.ENDER_CHEST)) {
            return opening ? SoundEvents.ENDER_CHEST_OPEN : SoundEvents.ENDER_CHEST_CLOSE;
        }
        if (state.is(Blocks.BARREL)) {
            return opening ? SoundEvents.BARREL_OPEN : SoundEvents.BARREL_CLOSE;
        }
        return opening ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE;
    }

    // ender chest gambit

    private void placeEnderChest(ServerLevel level, @Nullable ServerPlayer victim) {
        placedEnderChest = true;
        say(victim, "ender_chest");

        BlockPos spot = findEnderChestSpot(level);
        if (spot != null) {
            level.setBlockAndUpdate(spot, Blocks.ENDER_CHEST.defaultBlockState());
            enderChestPos = spot;
            // same walk, open, rifle, close as any other chest
            targetContainer = spot;
            enderChestTarget = true;
        } else if (victim != null) {
            // nowhere to put it down, reach in directly
            Container ender = victim.getEnderChestInventory();
            while (takeOneFrom(ender, victim)) {
                swing(InteractionHand.MAIN_HAND);
            }
        }
    }

    @Nullable
    private BlockPos findEnderChestSpot(ServerLevel level) {
        BlockPos self = blockPosition();
        for (BlockPos pos : new BlockPos[]{self.relative(getDirection()),
                self.north(), self.south(), self.east(), self.west()}) {
            if (level.getBlockState(pos).canBeReplaced()
                    && !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty()) {
                return pos.immutable();
            }
        }
        return null;
    }

    private void depart(ServerLevel level) {
        closeLid(level);
        if (enderChestPos != null && level.getBlockState(enderChestPos).is(Blocks.ENDER_CHEST)) {
            level.removeBlock(enderChestPos, false);  // he takes it with him
        }
        level.playSound(null, blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE,
                SoundSource.NEUTRAL, 0.8F, 1.0F);
        discard();
    }

    public void dismiss() {
        if (level() instanceof ServerLevel serverLevel) {
            depart(serverLevel);
        }
    }

    private void enter(Phase next) {
        phase = next;
        phaseTicks = 0;
    }

    private void say(@Nullable ServerPlayer victim, String key) {
        String line = TaxManLines.pick(key, getRandom());
        if (line == null) {
            return;
        }
        Component message = Component.literal("<Tax Man> " + line);
        List<ServerPlayer> audience = new ArrayList<>();
        if (victim != null) {
            audience.add(victim);
        }
        if (level() instanceof ServerLevel serverLevel) {
            double radius = Config.TAXES_CHAT_RADIUS.get();
            audience.addAll(serverLevel.getPlayers(p -> p != victim && p.distanceToSqr(this) <= radius * radius));
        }
        audience.forEach(p -> p.sendSystemMessage(message));
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Phase", phase.name());
        tag.putInt("TakenValue", takenValue);
        if (victimId != null) {
            tag.putUUID("Victim", victimId);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        String saved = tag.getString("Phase");
        phase = saved.isEmpty() ? Phase.ARRIVING : Phase.valueOf(saved);
        takenValue = tag.getInt("TakenValue");
        if (tag.hasUUID("Victim")) {
            victimId = tag.getUUID("Victim");
        }
    }
}
