package com.oliver.witchmod.data;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import com.oliver.witchmod.Config;

/**
 * the chokepoint. every curse and blessing gets applied, removed and ticked through here, so caps, stacking, opt-outs,
 * protection and discovery all live in one place. dont go around it
 */
public final class EffectManager {
    public interface WardBlock {
        void block(ServerPlayer target, ServerPlayer caster, boolean curse);
    }

    private static Predicate<ServerPlayer> wardCheck = player -> false;
    private static WardBlock onWardBlock = (target, caster, curse) -> {};

    private EffectManager() {}

    /** lets the ward item hook in without this depending on it */
    public static void setWardHook(Predicate<ServerPlayer> check, WardBlock onBlock) {
        wardCheck = check;
        onWardBlock = onBlock;
    }

    /** the one global magic shield, anyone with protected */
    public static boolean isMagicProtected(net.minecraft.world.entity.LivingEntity entity) {
        return entity.hasEffect(WitchModMobEffects.PROTECTED);
    }

    /** for the ledger and the eye of ender's report */
    public static boolean wouldBlock(ServerPlayer target, @Nullable ServerPlayer caster) {
        return caster != target && isMagicProtected(target);
    }

    private static void protectedFizzle(ServerPlayer target, boolean curse) {
        if (!(target.level() instanceof net.minecraft.server.level.ServerLevel level)) {
            return;
        }
        double x = target.getX(), y = target.getY() + 1.0, z = target.getZ();
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, x, y, z, 10, 0.35, 0.5, 0.35, 0.02);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.WITCH, x, y, z, 6, 0.3, 0.4, 0.3, 0.0);
        level.playSound(null, target.blockPosition(), net.minecraft.sounds.SoundEvents.SHIELD_BLOCK,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.5F, 1.5F);
        level.playSound(null, target.blockPosition(), net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.4F, 1.4F);
        level.playSound(null, target.blockPosition(), WitchModSounds.SPELL_FAIL.get(),
                net.minecraft.sounds.SoundSource.PLAYERS, 0.8F, 1.0F);
    }

    public record ApplyOptions(boolean bypassWard, int display, boolean directHit, boolean bypassDisabled) {
        public static final ApplyOptions DEFAULT = new ApplyOptions(false, ActiveEffectInstance.DISPLAY_NORMAL, false, false);

        /** 2-arg callers, not a direct hit so protection still blocks */
        public ApplyOptions(boolean bypassWard, int display) {
            this(bypassWard, display, false, false);
        }

        /** 3-arg callers, no disabled bypass (only op commands get that) */
        public ApplyOptions(boolean bypassWard, int display, boolean directHit) {
            this(bypassWard, display, directHit, false);
        }

        /** a direct jar splash gets past protected, good aim deserves it */
        public static final ApplyOptions DIRECT_HIT = new ApplyOptions(false, ActiveEffectInstance.DISPLAY_NORMAL, true, false);

        /** lets op commands apply a disabled one */
        public ApplyOptions withBypassDisabled() {
            return new ApplyOptions(bypassWard, display, directHit, true);
        }
    }

    public static boolean apply(ServerPlayer target, Holder<Effect> effect, int durationTicks, @Nullable ServerPlayer caster) {
        return apply(target, effect, durationTicks, caster, ApplyOptions.DEFAULT);
    }

    /** the single apply. table, commands, coins, jars, effigy, bell, backfire, all of it */
    public static boolean apply(ServerPlayer target, Holder<Effect> effect, int durationTicks, @Nullable ServerPlayer caster, ApplyOptions opts) {
        boolean categoryEnabled = effect.value().category() == EffectCategory.CURSE
                ? Config.CURSES_ENABLED.get()
                : Config.BLESSINGS_ENABLED.get();
        if (!categoryEnabled) {
            if (caster != null) {
                caster.displayClientMessage(Component.literal(
                        (effect.value().category() == EffectCategory.CURSE ? "Curses" : "Blessings") + " are disabled on this server."), true);
            }
            return false;
        }
        // disabled ones never land, unless an op says so
        if (!opts.bypassDisabled() && Config.isAttachmentDisabled(idOf(effect))) {
            if (caster != null) {
                caster.displayClientMessage(Component.translatable("witchmod.disabled.attachment",
                        DiscoveryManager.titleCase(idOf(effect).getPath())), true);
            }
            return false;
        }
        // opted out, unless the server ignores that
        if (ClientOptOut.blocks(target, idOf(effect))) {
            if (caster != null && caster != target) {
                caster.displayClientMessage(Component.translatable("witchmod.optout.refused",
                        target.getName().getString()), true);
            }
            return false;
        }
        if (caster != null && caster != target && GracePeriod.isInGracePeriod(target)) {
            caster.displayClientMessage(Component.literal(target.getName().getString() + " is still under a new-player grace period."), true);
            return false;
        }
        // protected blocks other people's magic, not your own
        if (caster != target && !opts.directHit() && isMagicProtected(target)) {
            boolean curse = effect.value().category() == EffectCategory.CURSE;
            boolean holdsWard = caster != null && wardCheck.test(target);
            if (holdsWard) {
                if (!opts.bypassWard()) {
                    onWardBlock.block(target, caster, curse);
                    return false;
                }
                // netherite gets through the ward
            } else {
                protectedFizzle(target, curse);
                return false;
            }
        }

        // per-effect duration tweak, here so every path gets it
        durationTicks = Math.max(1, Math.round(durationTicks * effect.value().durationMultiplier()));

        ResourceLocation id = idOf(effect);
        ActiveEffects active = target.getData(WitchModAttachments.ACTIVE_EFFECTS);

        // hard cap per category
        int cap = Config.MAX_ACTIVE_EFFECTS_PER_PLAYER.get();
        EffectCategory category = effect.value().category();
        // something only held by a pandora/cornucopia rotation counts as a fresh slot for a real cast
        boolean rouletteHeld = com.oliver.witchmod.effects.EffectRoulette.owns(target, id);
        if (!isCapExempt(target, id) && (active.get(id).isEmpty() || rouletteHeld)
                && countActiveOfCategory(target, category) >= cap) {
            if (caster != null) {
                caster.displayClientMessage(Component.literal(target.getName().getString()
                        + " already has the maximum " + cap + " "
                        + (category == EffectCategory.CURSE ? "curses" : "blessings") + "."), true);
            }
            return false;
        }

        int existingRemaining = active.get(id).map(ActiveEffectInstance::remainingTicks).orElse(0);
        int effectiveDuration = Math.max(existingRemaining, durationTicks);
        // whoever cast the longer duration owns it
        Optional<UUID> casterId = durationTicks >= existingRemaining
                ? Optional.ofNullable(caster).map(ServerPlayer::getUUID)
                : active.get(id).flatMap(ActiveEffectInstance::caster);
        active.put(id, new ActiveEffectInstance(effectiveDuration, casterId, opts.display()));
        target.setData(WitchModAttachments.ACTIVE_EFFECTS, active);
        if (rouletteHeld) {
            // a real cast took it over, the rotation wont remove it now
            com.oliver.witchmod.effects.EffectRoulette.release(target, id);
        }
        // size the vanilla sub-effects to the kept duration
        effect.value().onApply(target, caster, effectiveDuration);
        StatusEffectSync.sync(target);

        // caster discovers on a successful cast, the victim at cast or on trigger depending on the effect
        boolean discoversOnTrigger = effect.value().discoversOnTrigger();
        // ink sac / wither rose stop the victim discovering it straight away, or it'd give the game away
        if (!discoversOnTrigger && opts.display() == ActiveEffectInstance.DISPLAY_NORMAL) {
            DiscoveryManager.markEffectDiscovered(target, id);
        }
        // self cast makes you both. trigger-discovered effects still wait for the trigger
        if (caster != null && !(caster == target && discoversOnTrigger)) {
            DiscoveryManager.markEffectDiscovered(caster, id);
        }

        // the narrator comments on it, but not on itself
        if (!(effect.value() instanceof com.oliver.witchmod.effects.curses.CurseNarrator)) {
            boolean curse = effect.value().category() == EffectCategory.CURSE;
            com.oliver.witchmod.effects.curses.CurseNarrator.event(target, curse ? "cursed" : "blessed");
            if (caster != null && caster != target) {
                com.oliver.witchmod.effects.curses.CurseNarrator.event(caster, curse ? "inflict_curse" : "inflict_blessing");
            }
        }
        return true;
    }

    public static boolean remove(ServerPlayer target, Holder<Effect> effect) {
        ResourceLocation id = idOf(effect);
        ActiveEffects active = target.getData(WitchModAttachments.ACTIVE_EFFECTS);
        if (active.remove(id) == null) {
            return false;
        }
        target.setData(WitchModAttachments.ACTIVE_EFFECTS, active);
        effect.value().onRemove(target);
        StatusEffectSync.sync(target);
        return true;
    }

    public static int removeAll(ServerPlayer target, @Nullable EffectCategory category) {
        ActiveEffects active = target.getExistingDataOrNull(WitchModAttachments.ACTIVE_EFFECTS);
        if (active == null || active.isEmpty()) {
            return 0;
        }
        int removed = 0;
        for (ResourceLocation id : active.activeIds()) {
            Optional<Effect> effect = WitchModRegistries.EFFECT_REGISTRY.getOptional(id);
            if (category != null && !effect.map(e -> e.category() == category).orElse(false)) {
                continue;
            }
            if (active.remove(id) != null) {
                effect.ifPresent(e -> e.onRemove(target));
                removed++;
            }
        }
        if (removed > 0) {
            target.setData(WitchModAttachments.ACTIVE_EFFECTS, active);
            StatusEffectSync.sync(target);
        }
        return removed;
    }

    public static void reduceAllDurations(ServerPlayer player, int ticksToRemove) {
        ActiveEffects active = player.getExistingDataOrNull(WitchModAttachments.ACTIVE_EFFECTS);
        if (active == null || active.isEmpty()) {
            return;
        }
        List<ResourceLocation> expired = active.reduceAll(ticksToRemove);
        player.setData(WitchModAttachments.ACTIVE_EFFECTS, active);
        for (ResourceLocation id : expired) {
            WitchModRegistries.EFFECT_REGISTRY.getOptional(id).ifPresent(effect -> effect.onRemove(player));
        }
        // sync every call so the visible timer drops too
        StatusEffectSync.sync(player);
    }

    public static boolean isActive(ServerPlayer target, Holder<Effect> effect) {
        return target.getExistingData(WitchModAttachments.ACTIVE_EFFECTS)
                .map(active -> active.isActive(idOf(effect)))
                .orElse(false);
    }

    /** not counting a rotation's held effects */
    public static int activeCount(ServerPlayer target) {
        ActiveEffects active = target.getExistingDataOrNull(WitchModAttachments.ACTIVE_EFFECTS);
        if (active == null) {
            return 0;
        }
        int n = 0;
        for (ResourceLocation id : active.activeIds()) {
            if (!com.oliver.witchmod.effects.EffectRoulette.owns(target, id)) {
                n++;
            }
        }
        return n;
    }

    /** exempt from the cap: infectious and rotation-held stuff */
    private static boolean isCapExempt(ServerPlayer target, ResourceLocation id) {
        String p = id.getPath();
        return p.equals("infectious") || p.equals("very_infectious")
                || com.oliver.witchmod.effects.EffectRoulette.owns(target, id);
    }

    public static int countActiveOfCategory(ServerPlayer target, EffectCategory category) {
        ActiveEffects active = target.getExistingDataOrNull(WitchModAttachments.ACTIVE_EFFECTS);
        if (active == null) {
            return 0;
        }
        int n = 0;
        for (ResourceLocation id : active.activeIds()) {
            if (!isCapExempt(target, id) && WitchModRegistries.EFFECT_REGISTRY.getOptional(id)
                    .map(e -> e.category() == category).orElse(false)) {
                n++;
            }
        }
        return n;
    }

    public static boolean hasActiveOfCategory(ServerPlayer target, EffectCategory category) {
        ActiveEffects active = target.getExistingDataOrNull(WitchModAttachments.ACTIVE_EFFECTS);
        if (active == null) {
            return false;
        }
        for (ResourceLocation id : active.activeIds()) {
            if (WitchModRegistries.EFFECT_REGISTRY.getOptional(id).map(e -> e.category() == category).orElse(false)) {
                return true;
            }
        }
        return false;
    }

    public static java.util.Map<ResourceLocation, Integer> activeSnapshot(ServerPlayer target) {
        ActiveEffects active = target.getData(WitchModAttachments.ACTIVE_EFFECTS);
        java.util.Map<ResourceLocation, Integer> out = new java.util.LinkedHashMap<>();
        for (ResourceLocation id : active.activeIds()) {
            active.get(id).ifPresent(inst -> out.put(id, inst.remainingTicks()));
        }
        return out;
    }

    public static void revealDisplay(ServerPlayer player, ResourceLocation effectId) {
        ActiveEffects active = player.getData(WitchModAttachments.ACTIVE_EFFECTS);
        active.get(effectId).ifPresent(inst -> {
            if (inst.display() != ActiveEffectInstance.DISPLAY_NORMAL) {
                active.put(effectId, inst.withDisplay(ActiveEffectInstance.DISPLAY_NORMAL));
                player.setData(WitchModAttachments.ACTIVE_EFFECTS, active);
                StatusEffectSync.sync(player);
            }
        });
    }

    public static Optional<Holder.Reference<Effect>> holderOf(ResourceLocation id) {
        return WitchModRegistries.EFFECT_REGISTRY.holders().filter(h -> h.key().location().equals(id)).findFirst();
    }

    /** exact duration, no multiplier, no rolling */
    public static void applyExact(ServerPlayer target, Holder<Effect> effect, int remainingTicks, @Nullable ServerPlayer caster) {
        ResourceLocation id = idOf(effect);
        if (Config.isAttachmentDisabled(id)) {
            return;  // disabled ones never spread or land via the bell either
        }
        ActiveEffects active = target.getData(WitchModAttachments.ACTIVE_EFFECTS);
        int existing = active.get(id).map(ActiveEffectInstance::remainingTicks).orElse(0);
        int dur = Math.max(existing, Math.max(1, remainingTicks));
        active.put(id, new ActiveEffectInstance(dur, Optional.ofNullable(caster).map(ServerPlayer::getUUID)));
        target.setData(WitchModAttachments.ACTIVE_EFFECTS, active);
        effect.value().onApply(target, caster, dur);
        StatusEffectSync.sync(target);
        if (!effect.value().discoversOnTrigger()) {
            DiscoveryManager.markEffectDiscovered(target, id);
        }
    }

    /** recovery compass: tagged effects dont survive death */
    public static void stripNonPersistent(ServerPlayer player) {
        java.util.Set<ResourceLocation> nonPersist = player.getData(WitchModAttachments.NON_PERSISTENT_EFFECTS);
        if (nonPersist.isEmpty()) {
            return;
        }
        for (ResourceLocation id : new java.util.ArrayList<>(nonPersist)) {
            holderOf(id).ifPresent(h -> remove(player, h));
        }
        nonPersist.clear();
        player.setData(WitchModAttachments.NON_PERSISTENT_EFFECTS, nonPersist);
    }

    public static void tick(ServerPlayer player) {
        ActiveEffects active = player.getExistingDataOrNull(WitchModAttachments.ACTIVE_EFFECTS);
        if (active == null || active.isEmpty()) {
            return;
        }

        for (ResourceLocation id : active.activeIds()) {
            active.get(id).ifPresent(instance -> WitchModRegistries.EFFECT_REGISTRY.getOptional(id)
                    .ifPresent(effect -> effect.onTick(player, instance.remainingTicks())));
        }

        List<ResourceLocation> expired = active.tickDown();
        if (!expired.isEmpty()) {
            player.setData(WitchModAttachments.ACTIVE_EFFECTS, active);
            for (ResourceLocation id : expired) {
                WitchModRegistries.EFFECT_REGISTRY.getOptional(id).ifPresent(effect -> effect.onRemove(player));
            }
            StatusEffectSync.sync(player);
        }
    }

    private static ResourceLocation idOf(Holder<Effect> effect) {
        return effect.unwrapKey().orElseThrow().location();
    }
}
