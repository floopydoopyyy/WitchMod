package com.oliver.witchmod.entities;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.BodyguardLines;

/**
 * the bodyguard. an armoured skeleton in sunglasses bound to whoever hired him. warns people crowding you, gets
 * aggressive, then draws steel. narrates the whole time. never turns on you. a pathfindermob not an enemy so golems
 * leave him alone
 */
public final class BodyguardEntity extends PathfinderMob {
    public enum State { FOLLOWING, WARNING, AGGRESSION, ATTACKING }

    private static final double REACH = 2.5;

    /** anchor -> the one bodyguard that's theirs, a newer one claims it and older ones vanish */
    private static final Map<UUID, UUID> CANONICAL = new HashMap<>();

    public static void claim(UUID anchorId, UUID bodyguardId) {
        CANONICAL.put(anchorId, bodyguardId);
    }

    public static void release(UUID anchorId) {
        CANONICAL.remove(anchorId);
    }

    @Nullable
    public static UUID canonicalFor(UUID anchorId) {
        return CANONICAL.get(anchorId);
    }

    @Nullable
    private UUID anchorId;
    @Nullable
    private UUID focusId;
    private State state = State.FOLLOWING;

    private final List<String> pendingLines = new ArrayList<>();
    private int lineGap;
    /** only set when a tree starts, so state flicker cant spam lines */
    private int speakCooldown;
    private int warningHitCooldown;
    private int attackCooldown;
    private int frenzyCooldown;
    private int struggleCooldown;
    private int recentTeleports;
    private long teleportWindowStart;
    private int aggressionTicks;
    /** patience wont draw steel below a minimum number of warnings */
    private int warningsSpoken;
    @Nullable
    private UUID warnedFocus;
    /** a real attacker (longer leash) vs someone just crowding */
    private boolean focusIsThreat;
    private boolean configured;

    public BodyguardEntity(EntityType<? extends BodyguardEntity> type, Level level) {
        super(type, level);
        setCanPickUpLoot(false);
        setCustomName(Component.translatable("entity.witchmod.bodyguard"));
        setCustomNameVisible(true);
        equipArmour();
    }

    /** never saved to disk, that's what stops him duplicating. the blessing resummons him */
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    /** built at mod load before configs exist, so literals here, the real values get pushed in later */
    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 60.0)
                .add(Attributes.ATTACK_DAMAGE, 6.0)
                .add(Attributes.ARMOR, 12.0)
                .add(Attributes.MOVEMENT_SPEED, 0.34)
                .add(Attributes.FOLLOW_RANGE, 40.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.6)
                .add(Attributes.STEP_HEIGHT, 1.0);
    }

    private void applyConfig() {
        setBase(Attributes.MAX_HEALTH, Config.BODYGUARD_HEALTH.get());
        setBase(Attributes.ATTACK_DAMAGE, Config.BODYGUARD_DAMAGE.get());
        setBase(Attributes.ARMOR, Config.BODYGUARD_ARMOR.get());
        setBase(Attributes.MOVEMENT_SPEED, Config.BODYGUARD_SPEED.get());
        setHealth(getMaxHealth());
    }

    private void setBase(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr,
                         double value) {
        var instance = getAttribute(attr);
        if (instance != null) {
            instance.setBaseValue(value);
        }
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));  // dont drown, everything else is manual
    }

    private void equipArmour() {
        // black dyed leather, a bouncer's blacks. toughness comes from the armour attribute
        setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        setItemSlot(EquipmentSlot.CHEST, dyedBlack(Items.LEATHER_CHESTPLATE));
        setItemSlot(EquipmentSlot.LEGS, dyedBlack(Items.LEATHER_LEGGINGS));
        setItemSlot(EquipmentSlot.FEET, dyedBlack(Items.LEATHER_BOOTS));
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            setDropChance(slot, 0.0F);  // cosmetic, never drops
        }
    }

    /** vanilla's black dye colour */
    private static final int BLACK_DYE = 0x1D1D21;

    private static ItemStack dyedBlack(net.minecraft.world.item.Item leather) {
        ItemStack stack = new ItemStack(leather);
        stack.set(DataComponents.DYED_COLOR, new DyedItemColor(BLACK_DYE, false));
        return stack;
    }

    private void drawWeapon() {
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
    }

    private void sheatheWeapon() {
        setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }

    public void setAnchor(ServerPlayer anchor) {
        this.anchorId = anchor.getUUID();
    }

    @Nullable
    public UUID getAnchorId() {
        return anchorId;
    }

    public State getState() {
        return state;
    }

    // never turn on the anchor

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean took = super.hurt(source, amount);
        if (took && level() instanceof ServerLevel && source.getEntity() instanceof LivingEntity attacker) {
            // hitting the bodyguard is a straight ticket to attacking
            escalateToAttacking(attacker, true);
        }
        return took;
    }

    public void escalateToAttacking(LivingEntity attacker) {
        escalateToAttacking(attacker, false);
    }

    public void escalateToAttacking(LivingEntity attacker, boolean isThreat) {
        if (attacker == this || attacker.getUUID().equals(anchorId)) {
            return;  // never the anchor, never himself
        }
        focusId = attacker.getUUID();
        focusIsThreat = isThreat;
        setState(State.ATTACKING);
    }

    // the brain

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            return;
        }
        // self heal: a newer one claimed my anchor, i'm a leftover
        if (anchorId != null) {
            UUID canonical = CANONICAL.get(anchorId);
            if (canonical != null && !canonical.equals(getUUID())) {
                discard();
                return;
            }
        }
        if (!configured) {
            configured = true;
            applyConfig();
        }
        if (warningHitCooldown > 0) {
            warningHitCooldown--;
        }
        if (attackCooldown > 0) {
            attackCooldown--;
        }
        if (frenzyCooldown > 0) {
            frenzyCooldown--;
        }
        if (struggleCooldown > 0) {
            struggleCooldown--;
        }

        ServerPlayer anchor = anchorId == null ? null : level.getServer().getPlayerList().getPlayer(anchorId);

        // bound like a tamed wolf, blink back if he strays
        if (anchor != null) {
            double tp = Config.BODYGUARD_TELEPORT_DISTANCE.get();
            if (distanceToSqr(anchor) > tp * tp) {
                teleportToAnchor(anchor);
            }
        }

        tickDialogue(anchor);

        if (state == State.ATTACKING) {
            tickAttacking(anchor);
            return;
        }

        LivingEntity intruder = nearestIntruder(level, anchor);
        if (intruder == null) {
            setState(State.FOLLOWING);
            followAnchor(anchor);
            return;
        }

        if (!intruder.getUUID().equals(focusId)) {
            aggressionTicks = 0;  // a different intruder, fresh patience
        }
        focusId = intruder.getUUID();
        getLookControl().setLookAt(intruder, 30.0F, 30.0F);
        double aggro = Config.BODYGUARD_AGGRESSION_RADIUS.get();
        boolean tooClose = anchor != null && intruder.distanceToSqr(anchor) <= aggro * aggro;
        setState(tooClose ? State.AGGRESSION : State.WARNING);

        if (distanceToSqr(intruder) > REACH * REACH) {
            getNavigation().moveTo(intruder, 1.0);
        } else {
            getNavigation().stop();
            if (state == State.AGGRESSION) {
                maybeWarningHit(intruder);
            }
        }

        // patience runs out, the sword comes out
        if (++aggressionTicks >= Config.BODYGUARD_PATIENCE.get()
                && warningsSpoken >= Config.BODYGUARD_WARNINGS_BEFORE_ATTACK.get()) {
            escalateToAttacking(intruder);
        }
    }

    private void tickAttacking(@Nullable ServerPlayer anchor) {
        LivingEntity target = resolveFocus();
        double leash = focusIsThreat ? Config.BODYGUARD_THREAT_LEASH_RANGE.get() : Config.BODYGUARD_LEASH_RANGE.get();
        boolean lost = target == null || !target.isAlive()
                || (anchor != null && target.distanceToSqr(anchor) > leash * leash);
        if (lost) {
            setState(State.FOLLOWING);  // he guards a place, doesnt chase forever
            followAnchor(anchor);
            return;
        }
        getLookControl().setLookAt(target, 30.0F, 30.0F);
        if (distanceToSqr(target) > REACH * REACH) {
            getNavigation().moveTo(target, 1.15);
        } else if (attackCooldown <= 0) {
            doHurtTarget(target);
            swing(InteractionHand.MAIN_HAND);
            attackCooldown = 20;
        }
    }

    private void followAnchor(@Nullable ServerPlayer anchor) {
        if (anchor == null) {
            return;
        }
        double follow = Config.BODYGUARD_FOLLOW_DISTANCE.get();
        if (distanceToSqr(anchor) > follow * follow) {
            getNavigation().moveTo(anchor, 1.0);
        } else {
            getNavigation().stop();
            getLookControl().setLookAt(anchor, 20.0F, 20.0F);
        }
    }

    private void maybeWarningHit(LivingEntity intruder) {
        if (warningHitCooldown > 0) {
            return;
        }
        swing(InteractionHand.MAIN_HAND);
        warningHitCooldown = Config.BODYGUARD_WARNING_HIT_INTERVAL.get();
        if (intruder instanceof Villager) {
            // villagers get shoved not hurt, hurting them sets the golem on us
            intruder.knockback(0.5, getX() - intruder.getX(), getZ() - intruder.getZ());
            intruder.hurtMarked = true;
        } else {
            intruder.hurt(damageSources().mobAttack(this), (float) (double) Config.BODYGUARD_WARNING_HIT_DAMAGE.get());
        }
    }

    @Nullable
    private LivingEntity nearestIntruder(ServerLevel level, @Nullable ServerPlayer anchor) {
        if (anchor == null) {
            return null;
        }
        double radius = Config.BODYGUARD_WARNING_RADIUS.get();
        AABB area = anchor.getBoundingBox().inflate(radius);
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, area, e -> isIntruder(e, anchor))) {
            double dist = entity.distanceToSqr(anchor);
            if (dist <= radius * radius && dist < bestDist) {
                bestDist = dist;
                best = entity;
            }
        }
        return best;
    }

    private boolean isIntruder(LivingEntity entity, ServerPlayer anchor) {
        if (entity == this || entity == anchor || !entity.isAlive()) {
            return false;
        }
        if (entity instanceof ServerPlayer player) {
            return !player.isSpectator() && !player.isCreative();
        }
        return entity instanceof Villager;
    }

    @Nullable
    private LivingEntity resolveFocus() {
        if (focusId == null || !(level() instanceof ServerLevel level)) {
            return null;
        }
        return level.getEntity(focusId) instanceof LivingEntity living && living.isAlive() ? living : null;
    }

    /** wolf style blink to your side */
    private void teleportToAnchor(ServerPlayer anchor) {
        BlockPos base = anchor.blockPosition();
        for (int i = 0; i < 10; i++) {
            int x = base.getX() + Mth.nextInt(getRandom(), -2, 2);
            int y = base.getY() + Mth.nextInt(getRandom(), -1, 1);
            int z = base.getZ() + Mth.nextInt(getRandom(), -2, 2);
            if (canStandAt(x, y, z)) {
                teleportTo(x + 0.5, y, z + 0.5);
                getNavigation().stop();
                return;
            }
        }
        teleportTo(anchor.getX(), anchor.getY(), anchor.getZ());  // fallback: right on top of them
        getNavigation().stop();
        noteStruggle();
    }

    /** repeated blink backs (you're usually flying) earn a grumbled line */
    private void noteStruggle() {
        if (!(level() instanceof ServerLevel level) || state == State.ATTACKING) {
            return;
        }
        long now = level.getGameTime();
        if (now - teleportWindowStart > Config.BODYGUARD_STRUGGLE_WINDOW_TICKS.get()) {
            teleportWindowStart = now;
            recentTeleports = 0;
        }
        recentTeleports++;
        if (struggleCooldown > 0 || recentTeleports < Config.BODYGUARD_STRUGGLE_TELEPORTS.get()) {
            return;
        }
        struggleCooldown = Config.BODYGUARD_STRUGGLE_COOLDOWN_TICKS.get();
        List<String> tree = BodyguardLines.pickTree("struggle", getRandom());
        if (!tree.isEmpty()) {
            pendingLines.clear();
            pendingLines.addAll(tree);
            lineGap = 0;
            speakCooldown = Config.BODYGUARD_DIALOGUE_COOLDOWN.get();
        }
    }

    private boolean canStandAt(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockState below = level().getBlockState(pos.below());
        if (below.isAir() || !below.getFluidState().isEmpty()) {
            return false;  // needs real ground
        }
        AABB box = getDimensions(getPose()).makeBoundingBox(x + 0.5, y, z + 0.5);
        return level().noCollision(this, box);
    }

    // speaking

    private void setState(State next) {
        if (state == next) {
            return;
        }
        State prev = state;
        state = next;
        if (next == State.FOLLOWING) {
            aggressionTicks = 0;  // only actually losing the intruder resets patience, not a state flip
        }
        // deliberately doesnt touch speakcooldown for the flickery states, or it'd spam
        if (next == State.ATTACKING) {
            drawWeapon();
            pendingLines.clear();
            speakCooldown = 0;  // one reaction to the escalation
            lineGap = 0;
            level().playSound(null, blockPosition(), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.HOSTILE, 0.8F, 0.9F);
        } else if (prev == State.ATTACKING) {
            sheatheWeapon();
        }
    }

    private void tickDialogue(@Nullable ServerPlayer anchor) {
        if (lineGap > 0) {
            lineGap--;
        }
        if (!pendingLines.isEmpty()) {
            if (lineGap <= 0) {
                say(anchor, pendingLines.remove(0));
                lineGap = Config.BODYGUARD_DIALOGUE_LINE_GAP.get();
            }
            return;
        }
        // one global cooldown between trees, immune to flicker
        if (speakCooldown > 0) {
            speakCooldown--;
            return;
        }
        String key = switch (state) {
            case WARNING -> "warning";
            case AGGRESSION -> "aggression";
            case ATTACKING -> "attacking";
            case FOLLOWING -> "ambient";
        };
        int base = Config.BODYGUARD_DIALOGUE_COOLDOWN.get();
        speakCooldown = state == State.FOLLOWING ? base * 3 : base;
        List<String> tree = BodyguardLines.pickTree(key, getRandom());
        if (!tree.isEmpty()) {
            pendingLines.addAll(tree);
        }
    }

    /** guarded ally synergy: the angel whips him into a frenzy */
    public void frenzy(boolean strong) {
        if (!(level() instanceof ServerLevel level) || frenzyCooldown > 0) {
            return;
        }
        frenzyCooldown = Config.GUARDED_ALLY_COOLDOWN_TICKS.get();
        int dur = (strong ? Config.GUARDED_ALLY_STRONG_SECONDS.get() : Config.GUARDED_ALLY_SOFT_SECONDS.get()) * 20;
        int amp = strong ? Config.GUARDED_ALLY_STRONG_AMPLIFIER.get() : Config.GUARDED_ALLY_SOFT_AMPLIFIER.get();
        addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, dur, amp, false, true, true));
        addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, dur, amp, false, true, true));
        addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, dur, amp, false, true, true));
        if (strong) {
            addEffect(new MobEffectInstance(MobEffects.REGENERATION, dur, 0, false, true, true));
            drawWeapon();
        }
        level.sendParticles(strong ? ParticleTypes.ANGRY_VILLAGER : ParticleTypes.CRIT,
                getX(), getY() + getBbHeight() * 0.85, getZ(), strong ? 18 : 10, 0.3, 0.4, 0.3, strong ? 0.12 : 0.02);
        level.playSound(null, blockPosition(), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.HOSTILE, 1.0F, strong ? 0.75F : 1.1F);
        // only the strong frenzy gets a war cry
        if (strong) {
            List<String> tree = BodyguardLines.pickTree("frenzy", getRandom());
            if (!tree.isEmpty()) {
                pendingLines.clear();
                pendingLines.addAll(tree);
                lineGap = 0;
                speakCooldown = Config.BODYGUARD_DIALOGUE_COOLDOWN.get();
            }
        }
    }

    public void speakBanter(String line) {
        if (!(level() instanceof ServerLevel level)) {
            return;
        }
        Component message = Component.literal("<Bodyguard> " + line);
        double radius = Config.BODYGUARD_CHAT_RADIUS.get();
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(this) <= radius * radius) {
                player.sendSystemMessage(message);
            }
        }
    }

    private void say(@Nullable ServerPlayer anchor, String rawLine) {
        if (!(level() instanceof ServerLevel level)) {
            return;
        }
        LivingEntity focus = resolveFocus();
        String name = focus != null ? focus.getName().getString()
                : (anchor != null ? anchor.getName().getString() : "you");

        // count warnings actually delivered to this person
        if (state == State.WARNING || state == State.AGGRESSION) {
            if (!Objects.equals(focusId, warnedFocus)) {
                warnedFocus = focusId;
                warningsSpoken = 0;
            }
            warningsSpoken++;
        }

        Component message = Component.literal("<Bodyguard> " + rawLine.replace("{player}", name));

        double radius = Config.BODYGUARD_CHAT_RADIUS.get();
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(this) <= radius * radius) {
                player.sendSystemMessage(message);
            }
        }
    }

    // housekeeping

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("BodyguardState", state.name());
        if (anchorId != null) {
            tag.putUUID("Anchor", anchorId);
        }
        if (focusId != null) {
            tag.putUUID("Focus", focusId);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        String saved = tag.getString("BodyguardState");
        state = saved.isEmpty() ? State.FOLLOWING : State.valueOf(saved);
        anchorId = tag.hasUUID("Anchor") ? tag.getUUID("Anchor") : null;
        focusId = tag.hasUUID("Focus") ? tag.getUUID("Focus") : null;
    }
}
