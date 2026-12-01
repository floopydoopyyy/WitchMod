package com.oliver.witchmod.blocks;

import net.minecraft.ChatFormatting;
import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.WitchMod;
import com.oliver.witchmod.data.ActiveEffectInstance;
import com.oliver.witchmod.data.ClientOptOut;
import com.oliver.witchmod.data.CoinGamble;
import com.oliver.witchmod.data.DelayedCasts;
import com.oliver.witchmod.data.DiscoveryManager;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectManager;
import com.oliver.witchmod.data.LedgerLog;
import com.oliver.witchmod.data.Modifier;
import com.oliver.witchmod.data.ModifierCalculator;
import com.oliver.witchmod.data.ModifierItems;
import com.oliver.witchmod.data.PlayerEssenceData;
import com.oliver.witchmod.data.SacrificialItems;
import com.oliver.witchmod.data.TaxBank;
import com.oliver.witchmod.data.WitchModDamageTypes;
import com.oliver.witchmod.data.WitchModDataComponents;
import com.oliver.witchmod.data.WitchModRegistries;
import com.oliver.witchmod.effects.Curses;
import com.oliver.witchmod.effects.curses.CurseAudit;
import com.oliver.witchmod.items.ItemJar;
import com.oliver.witchmod.items.JarContents;
import com.oliver.witchmod.items.WitchModItems;
import com.oliver.witchmod.network.WitchModNetwork;

/**
 * the actual cast. eats the 4 slots, rolls success/fizzle/backfire and applies whatever came out. backfires are one of
 * six flavours of bad, some scale with cost
 */
public final class BewitchingTableRitual {
    /** amethyst: cheaper per same-category effect already on the target, capped */
    private static final float AMETHYST_DISCOUNT = 0.30F;
    private static final float AMETHYST_MAX_DISCOUNT = 0.75F;
    private static final float NETHERITE_BYPASS_CHANCE = 0.80F;
    private static final int ECHO_DELAY_MIN_TICKS = 5 * 60 * 20;
    private static final int ECHO_DELAY_MAX_TICKS = 10 * 60 * 20;
    /** weight = 1 / cost^bias, cheap stuff is favoured */
    private static final double REDSTONE_RANDOM_LOW_BIAS = 1.5;

    private BewitchingTableRitual() {}

    public static void cast(ServerLevel level, BlockPos pos, BewitchingTableBlockEntity table, ServerPlayer caster) {
        ItemStack sacrificialStack = table.getItem(BewitchingTableBlockEntity.SLOT_SACRIFICIAL_ITEM);
        if (sacrificialStack.isEmpty()) {
            caster.displayClientMessage(Component.translatable("witchmod.ritual.no_sacrificial").withStyle(ChatFormatting.RED), true);
            return;
        }
        ItemStack fxItem = sacrificialStack.copy();  // survives clearall, its the item floating in the fx

        CoinGamble.Type coinType = CoinGamble.typeOf(sacrificialStack.getItem());
        if (coinType != null) {
            castCoin(level, pos, table, caster, coinType);
            return;
        }

        Holder.Reference<Effect> effect;
        if (sacrificialStack.is(net.minecraft.world.item.Items.REDSTONE)) {
            effect = pickRandomLowBiased(caster);
        } else {
            Optional<Holder.Reference<Effect>> maybeEffect = SacrificialItems.findEffect(sacrificialStack.getItem());
            if (maybeEffect.isEmpty()) {
                caster.displayClientMessage(Component.translatable("witchmod.ritual.invalid_sacrificial").withStyle(ChatFormatting.RED), true);
                return;
            }
            effect = maybeEffect.get();
        }

        // slots take anything now so wrong items show red, it gets refused here
        ItemStack essenceStack = table.getItem(BewitchingTableBlockEntity.SLOT_CURSED_ESSENCE);
        if (!essenceStack.isEmpty() && !isEssenceItem(essenceStack)) {
            caster.displayClientMessage(Component.translatable("witchmod.ritual.bad_essence").withStyle(ChatFormatting.RED), true);
            return;
        }
        // a block counts as 9
        int essenceAvailable = essenceValue(essenceStack);
        boolean essenceWasBlock = essenceStack.getItem() == WitchModBlocks.CURSED_ESSENCE_BLOCK_ITEM.get();

        ItemStack modifierStack = table.getItem(BewitchingTableBlockEntity.SLOT_MODIFIER);
        if (!modifierStack.isEmpty() && ModifierItems.findModifier(modifierStack.getItem()).isEmpty()) {
            caster.displayClientMessage(Component.translatable("witchmod.ritual.bad_modifier").withStyle(ChatFormatting.RED), true);
            return;
        }
        Modifier modifier = modifierStack.isEmpty() ? null
                : ModifierItems.findModifier(modifierStack.getItem()).orElse(null);
        if (refuseIfModifierDisabled(caster, modifier)) {
            return;
        }

        if (modifier != null && modifier.discoveredEffectsOnly()
                && !DiscoveryManager.hasDiscoveredEffect(caster, effect.key().location())) {
            caster.displayClientMessage(Component.translatable("witchmod.ritual.quartz_undiscovered")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }

        // secrets: if you dont know them yet, the first one works differently
        boolean unknowing = !com.oliver.witchmod.data.SpecialAttachments.unlockedFor(caster, effect.value());
        if (unknowing && com.oliver.witchmod.data.SpecialAttachments.firstAttempt(caster, effect.key().location())) {
            caster.displayClientMessage(Component.translatable("witchmod.ritual.special_unknown")
                    .withStyle(ChatFormatting.DARK_PURPLE), true);
            return;
        }

        // target slot is either an essence or a jar
        ItemStack playerEssenceStack = table.getItem(BewitchingTableBlockEntity.SLOT_PLAYER_ESSENCE);
        boolean fillingJar = !playerEssenceStack.isEmpty() && playerEssenceStack.getItem() instanceof ItemJar;
        ItemStack jarToFill = ItemStack.EMPTY;
        ItemStack dollInSlot = ItemStack.EMPTY;
        ServerPlayer target = caster;
        if (fillingJar) {
            if (JarContents.isFull(playerEssenceStack)) {
                caster.displayClientMessage(Component.translatable(
                        "witchmod.ritual.jar_full").withStyle(ChatFormatting.RED), true);
                return;
            }
            jarToFill = playerEssenceStack.copy();
            jarToFill.setCount(1);
        } else if (!playerEssenceStack.isEmpty()) {
            boolean isDoll = playerEssenceStack.getItem() instanceof com.oliver.witchmod.items.ItemVoodooDoll
                    && playerEssenceStack.has(WitchModDataComponents.BOUND_PLAYER);
            if (!isDoll && playerEssenceStack.getItem() != WitchModItems.PLAYER_ESSENCE.get()) {
                caster.displayClientMessage(Component.translatable(
                        "witchmod.ritual.bad_target_jar").withStyle(ChatFormatting.RED), true);
                return;
            }
            PlayerEssenceData bound = playerEssenceStack.get(WitchModDataComponents.BOUND_PLAYER);
            ServerPlayer online = bound == null ? null : caster.getServer().getPlayerList().getPlayer(bound.playerId());
            if (online == null) {
                caster.displayClientMessage(Component.translatable("witchmod.ritual.target_offline").withStyle(ChatFormatting.RED), true);
                return;
            }
            target = online;
            if (isDoll) {
                // a bound doll works like an essence but you get it back (bit more worn)
                dollInSlot = playerEssenceStack.copy();
                dollInSlot.setCount(1);
            }
        }

        // bail early if they opted out so nothing gets spent
        if (!fillingJar && ClientOptOut.blocks(target, effect.key().location())) {
            caster.displayClientMessage(Component.translatable("witchmod.optout.refused",
                    target.getName().getString()).withStyle(ChatFormatting.RED), true);
            return;
        }

        int rawBaseCost = effectCost(effect);  // placeholder tier proxy
        int baseCost = rawBaseCost;
        if (!fillingJar && EffectManager.isActive(target, effect)) {
            baseCost = Math.round(baseCost * (1 + Config.ESCALATING_COST_PERCENT.get() / 100F));
        }
        // amethyst: same category follow-ups are cheaper
        if (!fillingJar && modifier != null && modifier.discountsSameCategory()) {
            int sameCategory = EffectManager.countActiveOfCategory(target, effect.value().category());
            if (sameCategory > 0) {
                float discount = Math.min(AMETHYST_MAX_DISCOUNT, AMETHYST_DISCOUNT * sameCategory);
                baseCost = Math.round(baseCost * (1 - discount));
            }
        }
        int adjustedCost = ModifierCalculator.applyCost(baseCost, modifier);
        // only spend what you need for the best odds, the rest comes back
        int essenceSpent = Math.min(essenceAvailable, adjustedCost);
        if (essenceWasBlock) {
            essenceSpent = Math.min(essenceAvailable, (essenceSpent + 8) / 9 * 9);
        }
        float successChance = ModifierCalculator.applySuccessChance(
                ModifierCalculator.baseSuccessChance(essenceSpent, adjustedCost), modifier);
        if (modifier == Modifier.HONEYCOMB && effect.value().powerLevel() <= 80) {
            successChance = 1.0F;
        }
        if (Config.RITUAL_NEVER_FAILS.get()) {
            successChance = 1.0F;
        }
        float backfireChance = ModifierCalculator.applyBackfireChance(
                ModifierCalculator.baseBackfireChance(essenceSpent, adjustedCost), modifier);
        if (!fillingJar && EffectManager.activeCount(target) >= Config.MAX_ACTIVE_EFFECTS_PER_PLAYER.get()) {
            backfireChance = Math.min(1F, backfireChance + Config.LIMIT_BACKFIRE_BOOST_PERCENT.get() / 100F);
        }
        // low tier never backfires, high tier always has a tiny chance (placeholder)
        backfireChance = ModifierCalculator.applyTierBackfire(backfireChance, rawBaseCost);
        if (!Config.BACKFIRES_ENABLED.get()) {
            // that chance falls through to fizzle instead
            backfireChance = 0F;
        }
        if (unknowing) {
            successChance = 0F;
            backfireChance = Config.BACKFIRES_ENABLED.get() ? 1F : 0F;
        }
        int durationTicks = ModifierCalculator.applyDuration(rollBaseDuration(caster.getRandom()), modifier, caster.getRandom());

        // ingredients are gone either way, thats the risk
        table.clearAll();
        refundEssence(caster, essenceWasBlock, essenceAvailable - essenceSpent);

        // using a modifier at all reveals it in the compendium
        if (modifier != null) {
            DiscoveryManager.markModifierDiscovered(caster, modifier);
        }
        boolean scribbled = modifier != null && modifier.scribblesLedger();
        net.minecraft.core.GlobalPos eventPos = net.minecraft.core.GlobalPos.of(level.dimension(), pos);
        String modifierName = modifier == null ? null : DiscoveryManager.titleCase(modifier.id());

        if (!dollInSlot.isEmpty()) {
            dollInSlot.hurtAndBreak(Config.VOODOO_TABLE_DOLL_COST.get(), level, caster, it -> {});
            if (!dollInSlot.isEmpty()) {
                giveOrDrop(caster, dollInSlot);
            }
        }

        ResourceLocation effectId = effect.key().location();
        float roll = caster.getRandom().nextFloat();

        if (roll < successChance) {
            if (fillingJar) {
                ItemStack filled = JarContents.withAdded(jarToFill, effectId, durationTicks);
                giveOrDrop(caster, filled);
                caster.displayClientMessage(Component.translatable("witchmod.ritual.jar_bottled").withStyle(ChatFormatting.AQUA), true);
                outcomeFx(level, pos, Outcome.JAR_FILLED);
                LedgerLog.log(Optional.of(caster.getName().getString()), "jar", effectId, "jar_filled", level.getGameTime(), scribbled, eventPos, modifierName);
                return;
            }
            // taxes gets refused when the tax bank is full, never cast it past that
            if (effect.value() instanceof CurseAudit && TaxBank.get(caster.server).isFull()) {
                caster.displayClientMessage(Component.translatable(
                        "witchmod.ritual.tax_full").withStyle(ChatFormatting.RED), false);
                LedgerLog.log(Optional.of(caster.getName().getString()), target.getName().getString(),
                        effectId, "refused_bank_full", level.getGameTime(), scribbled, eventPos, modifierName);
                return;
            }
            boolean bypassWard = modifier != null && modifier.bypassesWardAndJar()
                    && caster.getRandom().nextFloat() < NETHERITE_BYPASS_CHANCE;
            int display = modifier == null ? ActiveEffectInstance.DISPLAY_NORMAL
                    : modifier.hidesStartTell() ? ActiveEffectInstance.DISPLAY_HIDDEN
                    : modifier.disguisesCategory() ? ActiveEffectInstance.DISPLAY_DISGUISED
                    : ActiveEffectInstance.DISPLAY_NORMAL;
            EffectManager.ApplyOptions opts = new EffectManager.ApplyOptions(bypassWard, display);

            // echo shard: lands now, starts later
            if (modifier != null && modifier.delaysTell()) {
                int delay = ECHO_DELAY_MIN_TICKS + caster.getRandom().nextInt(ECHO_DELAY_MAX_TICKS - ECHO_DELAY_MIN_TICKS + 1);
                DelayedCasts.schedule(target, effect, durationTicks, caster, opts, delay);
                boolean blessingDelayed = effect.value().category() == EffectCategory.BLESSING;
                caster.displayClientMessage(Component.translatable("witchmod.ritual.delayed", effectDisplayName(effect))
                        .withStyle(blessingDelayed ? ChatFormatting.GREEN : ChatFormatting.LIGHT_PURPLE), true);
                outcomeFx(level, pos, blessingDelayed ? Outcome.SUCCESS_BLESSING : Outcome.SUCCESS_CURSE);
                WitchModNetwork.sendRitualFx(level, pos, 0, blessingDelayed, false, fxItem, null);
                LedgerLog.log(Optional.of(caster.getName().getString()), target.getName().getString(),
                        effectId, "success_delayed", level.getGameTime(), scribbled, eventPos, modifierName);
                LedgerFeedback.pulse(level, net.minecraft.world.phys.Vec3.atCenterOf(pos), blessingDelayed);
                return;
            }

            boolean landed = EffectManager.apply(target, effect, durationTicks, caster, opts);
            if (!landed) {
                // apply() refused and already told the caster why
                boolean shielded = EffectManager.wouldBlock(target, caster);
                WitchMod.LOGGER.info("[ritual] {} on {} {} — cast by {}", effectId, target.getName().getString(),
                        shielded ? "BLOCKED (totem)" : "REFUSED (grace/disabled)", caster.getName().getString());
                caster.displayClientMessage(Component.translatable(
                        shielded ? "witchmod.ritual.blocked" : "witchmod.ritual.refused",
                        target.getName().getString()).withStyle(ChatFormatting.RED), true);
                if (shielded && modifier != null && modifier.reportsBlocks()) {
                    reportProtections(caster, target);
                }
                outcomeFx(level, pos, Outcome.FIZZLE);
                LedgerLog.log(Optional.of(caster.getName().getString()), target.getName().getString(), effectId,
                        shielded ? "blocked" : "refused", level.getGameTime(), scribbled, eventPos, modifierName);
                LedgerFeedback.pulse(level, net.minecraft.world.phys.Vec3.atCenterOf(pos), false);
                return;
            }
            boolean blessing = effect.value().category() == EffectCategory.BLESSING;
            WitchMod.LOGGER.info("[ritual] {} APPLIED to {} for {} ticks (cast by {})",
                    effectId, target.getName().getString(), durationTicks, caster.getName().getString());
            LedgerLog.log(Optional.of(caster.getName().getString()), target.getName().getString(), effectId, "success", level.getGameTime(), scribbled, eventPos, modifierName);
            caster.displayClientMessage(Component.translatable("witchmod.ritual.success",
                            effectDisplayName(effect), target.getName().getString(), durationPhrase(durationTicks))
                    .withStyle(blessing ? ChatFormatting.GREEN : ChatFormatting.LIGHT_PURPLE), true);
            outcomeFx(level, pos, blessing ? Outcome.SUCCESS_BLESSING : Outcome.SUCCESS_CURSE);
            WitchModNetwork.sendRitualFx(level, pos, 0, blessing, false, fxItem,
                    target != caster && target.level() == level ? target : null);
            applyInfectious(level, target, modifier, caster, durationTicks);
            applyModifierAftereffects(level, target, modifier, caster, effect, durationTicks, blessing);
            LedgerFeedback.pulse(level, net.minecraft.world.phys.Vec3.atCenterOf(pos), blessing);
            if (modifier != null && modifier.announcesCast()) {
                announceCast(level, caster, target, effectDisplayName(effect), blessing);
            }
            return;
        }

        // failure. theres no "nothing happened" outcome
        if (fillingJar) {
            giveOrDrop(caster, jarToFill);
        }

        // most failures are harmless, real backfires are rare
        if (caster.getRandom().nextFloat() < backfireChance) {
            if (unknowing) {
                caster.sendSystemMessage(Component.translatable("witchmod.ritual.special_backfire")
                        .withStyle(ChatFormatting.DARK_PURPLE));
            }
            // unknowing casters never get the secret mirrored onto them
            String kind = doBackfire(level, pos, caster, effect, rawBaseCost, durationTicks, !unknowing);
            outcomeFx(level, pos, Outcome.BACKFIRE);
            WitchModNetwork.sendRitualFx(level, pos, 2, false, kind.equals("backfire_mirror"), ItemStack.EMPTY, null);
            LedgerLog.log(Optional.of(caster.getName().getString()), caster.getName().getString(), effectId, kind, level.getGameTime(), scribbled, eventPos, modifierName);
            return;
        }

        outcomeFx(level, pos, Outcome.FIZZLE);
        WitchModNetwork.sendRitualFx(level, pos, 1, false, false, ItemStack.EMPTY, null);
        caster.displayClientMessage(Component.translatable("witchmod.ritual.fail_nothing").withStyle(ChatFormatting.RED), true);
        LedgerLog.log(Optional.of(caster.getName().getString()), caster.getName().getString(), effectId, "fail_nothing", level.getGameTime(), scribbled, eventPos, modifierName);
    }

    private enum Outcome { SUCCESS_CURSE, SUCCESS_BLESSING, JAR_FILLED, FIZZLE, BACKFIRE }

    private static void outcomeFx(ServerLevel level, BlockPos pos, Outcome outcome) {
        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 1.0;
        double cz = pos.getZ() + 0.5;
        // sounds only, the particles are client side now
        switch (outcome) {
            case SUCCESS_CURSE -> {
                level.playSound(null, pos, com.oliver.witchmod.data.WitchModSounds.RITUAL_SUCCESS.get(), net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 0.92F);
                level.playSound(null, pos, net.minecraft.sounds.SoundEvents.EVOKER_CAST_SPELL, net.minecraft.sounds.SoundSource.BLOCKS, 0.4F, 1.1F);
            }
            case SUCCESS_BLESSING -> {
                level.playSound(null, pos, com.oliver.witchmod.data.WitchModSounds.RITUAL_SUCCESS.get(), net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.12F);
                level.playSound(null, pos, net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, net.minecraft.sounds.SoundSource.BLOCKS, 0.4F, 1.6F);
            }
            case JAR_FILLED -> {
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL, cx, cy, cz, 30, 0.3, 0.5, 0.3, 0.02);
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT, cx, cy, cz, 40, 0.3, 0.5, 0.3, 0.6);
                level.playSound(null, pos, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_RESONATE, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
                level.playSound(null, pos, net.minecraft.sounds.SoundEvents.BOTTLE_FILL_DRAGONBREATH, net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 1.0F);
            }
            case FIZZLE ->
                level.playSound(null, pos, com.oliver.witchmod.data.WitchModSounds.RITUAL_FIZZLE.get(), net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
            case BACKFIRE ->
                level.playSound(null, pos, com.oliver.witchmod.data.WitchModSounds.RITUAL_BACKFIRE.get(), net.minecraft.sounds.SoundSource.BLOCKS, 1.4F, 1.0F);
        }
    }

    /** coin cast: gambles 1-3 effects onto the target, or you if the slot's empty */
    private static void castCoin(ServerLevel level, BlockPos pos, BewitchingTableBlockEntity table,
                                 ServerPlayer caster, CoinGamble.Type coinType) {
        ItemStack essenceStack = table.getItem(BewitchingTableBlockEntity.SLOT_CURSED_ESSENCE);
        if (!essenceStack.isEmpty() && !isEssenceItem(essenceStack)) {
            caster.displayClientMessage(Component.translatable("witchmod.ritual.bad_essence").withStyle(ChatFormatting.RED), true);
            return;
        }
        // a block counts as 9
        int essenceAvailable = essenceValue(essenceStack);
        boolean essenceWasBlock = essenceStack.getItem() == WitchModBlocks.CURSED_ESSENCE_BLOCK_ITEM.get();

        ItemStack modifierStack = table.getItem(BewitchingTableBlockEntity.SLOT_MODIFIER);
        if (!modifierStack.isEmpty() && ModifierItems.findModifier(modifierStack.getItem()).isEmpty()) {
            caster.displayClientMessage(Component.translatable("witchmod.ritual.bad_modifier").withStyle(ChatFormatting.RED), true);
            return;
        }
        Modifier modifier = modifierStack.isEmpty() ? null
                : ModifierItems.findModifier(modifierStack.getItem()).orElse(null);
        if (refuseIfModifierDisabled(caster, modifier)) {
            return;
        }

        ItemStack targetStack = table.getItem(BewitchingTableBlockEntity.SLOT_PLAYER_ESSENCE);
        ServerPlayer target = caster;
        ItemStack dollInSlot = ItemStack.EMPTY;
        boolean fillingJar = false;
        ItemStack jarToFill = ItemStack.EMPTY;
        if (!targetStack.isEmpty()) {
            if (targetStack.getItem() instanceof ItemJar) {
                if (JarContents.isFull(targetStack)) {
                    caster.displayClientMessage(Component.translatable("witchmod.ritual.jar_full").withStyle(ChatFormatting.RED), true);
                    return;
                }
                fillingJar = true;
                jarToFill = targetStack.copy();
                jarToFill.setCount(1);
            } else {
            boolean isDoll = targetStack.getItem() instanceof com.oliver.witchmod.items.ItemVoodooDoll
                    && targetStack.has(WitchModDataComponents.BOUND_PLAYER);
            if (!isDoll && targetStack.getItem() != WitchModItems.PLAYER_ESSENCE.get()) {
                caster.displayClientMessage(Component.translatable("witchmod.ritual.coin_bad_target").withStyle(ChatFormatting.RED), true);
                return;
            }
            PlayerEssenceData bound = targetStack.get(WitchModDataComponents.BOUND_PLAYER);
            ServerPlayer online = bound == null ? null : caster.getServer().getPlayerList().getPlayer(bound.playerId());
            if (online == null) {
                caster.displayClientMessage(Component.translatable("witchmod.ritual.target_offline").withStyle(ChatFormatting.RED), true);
                return;
            }
            target = online;
            if (isDoll) {
                dollInSlot = targetStack.copy();
                dollInSlot.setCount(1);
            }
            }
        }

        ItemStack fxItem = table.getItem(BewitchingTableBlockEntity.SLOT_SACRIFICIAL_ITEM).copy();
        table.clearAll();
        if (modifier != null) {
            DiscoveryManager.markModifierDiscovered(caster, modifier);
        }
        boolean scribbled = modifier != null && modifier.scribblesLedger();
        net.minecraft.core.GlobalPos eventPos = net.minecraft.core.GlobalPos.of(level.dimension(), pos);
        String modifierName = modifier == null ? null : DiscoveryManager.titleCase(modifier.id());
        if (!dollInSlot.isEmpty()) {
            dollInSlot.hurtAndBreak(Config.VOODOO_TABLE_DOLL_COST.get(), level, caster, it -> {});
            if (!dollInSlot.isEmpty()) {
                giveOrDrop(caster, dollInSlot);
            }
        }

        int adjustedCost = ModifierCalculator.applyCost(CoinGamble.BASE_COST, modifier);
        int essenceSpent = Math.min(essenceAvailable, adjustedCost);
        if (essenceWasBlock) {
            essenceSpent = Math.min(essenceAvailable, (essenceSpent + 8) / 9 * 9);
        }
        refundEssence(caster, essenceWasBlock, essenceAvailable - essenceSpent);
        float successChance = ModifierCalculator.applySuccessChance(
                ModifierCalculator.baseSuccessChance(essenceSpent, adjustedCost), modifier);
        if (Config.RITUAL_NEVER_FAILS.get()) {
            successChance = 1.0F;
        }
        int durationTicks = ModifierCalculator.applyDuration(rollBaseDuration(caster.getRandom()), modifier, caster.getRandom());
        ResourceLocation coinId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(coinItemFor(coinType));

        if (caster.getRandom().nextFloat() < successChance) {
            if (fillingJar) {
                List<Holder.Reference<Effect>> rolled = CoinGamble.roll(coinType, caster.getRandom());
                if (rolled.isEmpty()) {
                    giveOrDrop(caster, jarToFill);
                    outcomeFx(level, pos, Outcome.FIZZLE);
                    caster.displayClientMessage(Component.translatable("witchmod.ritual.coin_nothing").withStyle(ChatFormatting.RED), true);
                    return;
                }
                ItemStack filled = jarToFill;
                for (Holder.Reference<Effect> h : rolled) {
                    if (JarContents.isFull(filled)) {
                        break;
                    }
                    filled = JarContents.withAdded(filled, h.key().location(), durationTicks);
                    DiscoveryManager.markEffectDiscovered(caster, h.key().location());
                }
                giveOrDrop(caster, filled);
                caster.displayClientMessage(Component.translatable("witchmod.ritual.jar_bottled").withStyle(ChatFormatting.AQUA), true);
                outcomeFx(level, pos, Outcome.JAR_FILLED);
                LedgerLog.log(Optional.of(caster.getName().getString()), "jar", coinId, "jar_filled", level.getGameTime(), scribbled, eventPos, modifierName);
                return;
            }
            List<Holder.Reference<Effect>> got = CoinGamble.gamble(target, coinType, durationTicks, caster, caster.getRandom());
            if (got.isEmpty()) {
                outcomeFx(level, pos, Outcome.FIZZLE);
                caster.displayClientMessage(Component.translatable("witchmod.ritual.coin_nothing").withStyle(ChatFormatting.RED), true);
                return;
            }
            boolean allBlessing = got.stream().allMatch(h -> h.value().category() == EffectCategory.BLESSING);
            boolean badDay = CoinGamble.isBadDay(got);
            String names = got.stream().map(BewitchingTableRitual::effectDisplayName).reduce((a, b) -> a + ", " + b).orElse("");
            Component msg = badDay
                    ? Component.translatable("witchmod.ritual.coin_bad_day", names).withStyle(ChatFormatting.DARK_RED)
                    : Component.translatable("witchmod.ritual.coin_landed", got.size(), names)
                            .withStyle(allBlessing ? ChatFormatting.GREEN : ChatFormatting.LIGHT_PURPLE);
            caster.displayClientMessage(msg, true);
            outcomeFx(level, pos, allBlessing ? Outcome.SUCCESS_BLESSING : Outcome.SUCCESS_CURSE);
            WitchModNetwork.sendRitualFx(level, pos, 0, allBlessing, false, fxItem,
                    target != caster && target.level() == level ? target : null);
            applyInfectious(level, target, modifier, caster, durationTicks);
            LedgerFeedback.pulse(level, net.minecraft.world.phys.Vec3.atCenterOf(pos), allBlessing);
            for (Holder.Reference<Effect> h : got) {
                LedgerLog.log(Optional.of(caster.getName().getString()), target.getName().getString(),
                        h.key().location(), "coin", level.getGameTime(), scribbled, eventPos, modifierName);
                if (modifier != null && modifier.announcesCast()) {
                    announceCast(level, caster, target, effectDisplayName(h), h.value().category() == EffectCategory.BLESSING);
                }
            }
            return;
        }

        // a failed coin just clatters, no backfire
        if (fillingJar) {
            giveOrDrop(caster, jarToFill);
        }
        outcomeFx(level, pos, Outcome.FIZZLE);
        WitchModNetwork.sendRitualFx(level, pos, 1, false, false, ItemStack.EMPTY, null);
        caster.displayClientMessage(Component.translatable("witchmod.ritual.coin_flat").withStyle(ChatFormatting.RED), true);
        LedgerLog.log(Optional.of(caster.getName().getString()), target.getName().getString(), coinId, "coin_fail", level.getGameTime(), scribbled, eventPos, modifierName);
    }

    private static net.minecraft.world.item.Item coinItemFor(CoinGamble.Type type) {
        return switch (type) {
            case CURSED -> WitchModItems.CURSED_COIN.get();
            case BLESSED -> WitchModItems.BLESSED_COIN.get();
            case EXECUTIONER -> WitchModItems.EXECUTIONERS_COIN.get();
        };
    }

    public static boolean applyWithModifier(ServerLevel level, ServerPlayer target, Holder.Reference<Effect> effect,
                                            int durationTicks, ServerPlayer caster, Modifier modifier, boolean bypassDisabled) {
        EffectManager.ApplyOptions base = bypassDisabled
                ? EffectManager.ApplyOptions.DEFAULT.withBypassDisabled() : EffectManager.ApplyOptions.DEFAULT;
        if (modifier == null) {
            return EffectManager.apply(target, effect, durationTicks, caster, base);
        }
        net.minecraft.util.RandomSource rng = (caster != null ? caster : target).getRandom();
        if (caster != null) {
            DiscoveryManager.markModifierDiscovered(caster, modifier);
        }
        int duration = ModifierCalculator.applyDuration(durationTicks, modifier, rng);
        boolean blessing = effect.value().category() == EffectCategory.BLESSING;
        boolean bypassWard = modifier.bypassesWardAndJar() && rng.nextFloat() < NETHERITE_BYPASS_CHANCE;
        int display = modifier.hidesStartTell() ? ActiveEffectInstance.DISPLAY_HIDDEN
                : modifier.disguisesCategory() ? ActiveEffectInstance.DISPLAY_DISGUISED
                : ActiveEffectInstance.DISPLAY_NORMAL;
        EffectManager.ApplyOptions opts = new EffectManager.ApplyOptions(bypassWard, display, false, bypassDisabled);
        if (modifier.delaysTell()) {
            int delay = ECHO_DELAY_MIN_TICKS + rng.nextInt(ECHO_DELAY_MAX_TICKS - ECHO_DELAY_MIN_TICKS + 1);
            DelayedCasts.schedule(target, effect, duration, caster, opts, delay);
            return true;
        }
        boolean landed = EffectManager.apply(target, effect, duration, caster, opts);
        if (landed) {
            applyInfectious(level, target, modifier, caster, duration);
            applyModifierAftereffects(level, target, modifier, caster, effect, duration, blessing);
        }
        return landed;
    }

    private static boolean refuseIfModifierDisabled(ServerPlayer caster, Modifier modifier) {
        if (modifier != null && Config.isModifierDisabled(modifier.id())) {
            caster.displayClientMessage(Component.translatable("witchmod.disabled.modifier",
                    DiscoveryManager.titleCase(modifier.id())).withStyle(ChatFormatting.RED), true);
            return true;
        }
        return false;
    }

    private static void applyInfectious(ServerLevel level, ServerPlayer target, Modifier modifier, ServerPlayer caster, int durationTicks) {
        if (modifier == null || modifier.infectiousLevel() == 0) {
            return;
        }
        if (modifier.infectiousLevel() == 1) {
            EffectManager.applyExact(target, Curses.INFECTIOUS, Config.RITUAL_INFECTIOUS_DURATION_TICKS.get(), caster);
        } else {
            EffectManager.applyExact(target, Curses.VERY_INFECTIOUS, durationTicks, caster);
        }
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.ITEM_SLIME,
                target.getX(), target.getY() + 1.0, target.getZ(), 14, 0.3, 0.5, 0.3, 0.0);
    }

    private static void applyModifierAftereffects(ServerLevel level, ServerPlayer target, Modifier modifier,
                                                  ServerPlayer caster, Holder.Reference<Effect> effect, int durationTicks, boolean blessing) {
        if (modifier == null) {
            return;
        }
        if (modifier.loudTriggerTell()) {
            level.playSound(null, target.blockPosition(), net.minecraft.sounds.SoundEvents.NOTE_BLOCK_DIDGERIDOO.value(),
                    net.minecraft.sounds.SoundSource.PLAYERS, 3.0F, 0.6F);
        }
        if (modifier.revealsEffectToTarget()) {
            target.displayClientMessage(Component.translatable(blessing ? "witchmod.message.revealed.blessed" : "witchmod.message.revealed.cursed")
                    .withStyle(blessing ? ChatFormatting.GREEN : ChatFormatting.LIGHT_PURPLE)
                    .append(Component.literal(effectDisplayName(effect) + "!").withStyle(ChatFormatting.BOLD)), false);
            DiscoveryManager.markEffectDiscovered(target, effect.key().location());
        }
        if (modifier.splashToNearby() && caster != null) {
            double radius = Config.DRAGONS_BREATH_RADIUS.get();
            int splashDur = Math.max(1, durationTicks / 3);
            for (ServerPlayer nearby : level.getEntitiesOfClass(ServerPlayer.class,
                    caster.getBoundingBox().inflate(radius))) {
                if (nearby != caster && nearby != target) {
                    EffectManager.apply(nearby, effect, splashDur, caster);
                }
            }
            WitchModNetwork.sendRitualShockwave(level, caster.blockPosition(), (int) Math.round(radius), blessing);
        }
        if (modifier == Modifier.RECOVERY_COMPASS) {
            java.util.Set<ResourceLocation> np = target.getData(com.oliver.witchmod.data.WitchModAttachments.NON_PERSISTENT_EFFECTS);
            np.add(effect.key().location());
            target.setData(com.oliver.witchmod.data.WitchModAttachments.NON_PERSISTENT_EFFECTS, np);
        }
    }

    static void announceCast(ServerLevel level, ServerPlayer caster, ServerPlayer target, String effectName, boolean blessing) {
        Component msg = Component.literal("🔔 ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(caster.getName().getString()).withStyle(ChatFormatting.YELLOW))
                .append(Component.literal(blessing ? " blessed " : " cursed ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(target.getName().getString()).withStyle(ChatFormatting.YELLOW))
                .append(Component.literal(" with ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(effectName).withStyle(blessing ? ChatFormatting.GREEN : ChatFormatting.LIGHT_PURPLE))
                .append(Component.literal("!").withStyle(ChatFormatting.GRAY));
        level.getServer().getPlayerList().broadcastSystemMessage(msg, false);
    }

    private static String effectDisplayName(Holder.Reference<Effect> effect) {
        return DiscoveryManager.titleCase(effect.key().location().getPath());
    }

    private static int effectCost(Holder.Reference<Effect> effect) {
        Integer override = Config.parsedEffectCostOverrides().get(effect.key().location().toString());
        return override != null ? override : effect.value().baseCost();
    }

    /** weighted by inverse cost so cheap ones show up more */
    private static Holder.Reference<Effect> pickRandomLowBiased(ServerPlayer caster) {
        List<Holder.Reference<Effect>> all = WitchModRegistries.EFFECT_REGISTRY.holders()
                .filter(holder -> com.oliver.witchmod.data.SpecialAttachments.inRandomPools(holder.value())).toList();
        double totalWeight = 0.0;
        for (Holder.Reference<Effect> holder : all) {
            totalWeight += weightFor(holder);
        }
        double roll = caster.getRandom().nextDouble() * totalWeight;
        for (Holder.Reference<Effect> holder : all) {
            roll -= weightFor(holder);
            if (roll <= 0.0) {
                return holder;
            }
        }
        return all.get(all.size() - 1);  // floating point drift
    }

    private static double weightFor(Holder.Reference<Effect> holder) {
        int cost = Math.max(1, effectCost(holder));
        return 1.0 / Math.pow(cost, REDSTONE_RANDOM_LOW_BIAS);
    }

    private static void reportProtections(ServerPlayer caster, ServerPlayer target) {
        caster.displayClientMessage(Component.translatable("witchmod.ritual.probe.header",
                target.getName().getString()).withStyle(ChatFormatting.AQUA), false);
        boolean any = false;
        if (com.oliver.witchmod.items.ItemWard.hasActiveWard(target)) {
            caster.displayClientMessage(Component.translatable("witchmod.ritual.probe.ward").withStyle(ChatFormatting.GRAY), false);
            any = true;
        }
        if (WardingTotemBlock.isInRange(target)) {
            caster.displayClientMessage(Component.translatable("witchmod.ritual.probe.totem").withStyle(ChatFormatting.GRAY), false);
            any = true;
        }
        if (HolyWater.isProtecting(target)) {
            caster.displayClientMessage(Component.translatable("witchmod.ritual.probe.holy_water").withStyle(ChatFormatting.GRAY), false);
            any = true;
        }
        if (!any) {
            // protected but by nothing we know about, say so
            caster.displayClientMessage(Component.translatable("witchmod.ritual.probe.unknown").withStyle(ChatFormatting.GRAY), false);
        }
    }

    private static int rollBaseDuration(net.minecraft.util.RandomSource rng) {
        int min = Config.RITUAL_MIN_DURATION_TICKS.get();
        int max = Math.max(min, Config.RITUAL_MAX_DURATION_TICKS.get());
        if (Config.ritualDurationNoVariation()) {
            return max;
        }
        return min + rng.nextInt(max - min + 1);
    }

    private static Component durationPhrase(int durationTicks) {
        int minutes = Math.max(1, Math.round(durationTicks / (60F * 20F)));
        return Component.translatable("witchmod.ritual.duration", minutes);
    }

    private static void giveOrDrop(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    public static boolean isEssenceItem(ItemStack s) {
        return s.getItem() == WitchModItems.CURSED_ESSENCE.get()
                || s.getItem() == WitchModBlocks.CURSED_ESSENCE_BLOCK_ITEM.get();
    }

    public static int essenceValue(ItemStack s) {
        if (s.getItem() == WitchModItems.CURSED_ESSENCE.get()) {
            return s.getCount();
        }
        if (s.getItem() == WitchModBlocks.CURSED_ESSENCE_BLOCK_ITEM.get()) {
            return s.getCount() * 9;
        }
        return 0;
    }

    /** whole blocks back if you put blocks in */
    private static void refundEssence(ServerPlayer caster, boolean wasBlock, int change) {
        if (change <= 0) {
            return;
        }
        if (wasBlock) {
            int blocks = change / 9;  // change is always whole blocks here
            if (blocks > 0) {
                giveOrDrop(caster, new ItemStack(WitchModBlocks.CURSED_ESSENCE_BLOCK_ITEM.get(), blocks));
            }
        } else {
            giveOrDrop(caster, new ItemStack(WitchModItems.CURSED_ESSENCE.get(), change));
        }
    }

    private static String doBackfire(ServerLevel level, BlockPos pos, ServerPlayer caster,
                                     Holder.Reference<Effect> effect, int rawBaseCost, int durationTicks, boolean allowMirror) {
        int lo = Config.BACKFIRE_STRENGTH_COST_MIN.get();
        int hi = Math.max(lo + 1, Config.BACKFIRE_STRENGTH_COST_MAX.get());
        float strength = net.minecraft.util.Mth.clamp((float) (rawBaseCost - lo) / (hi - lo), 0F, 1F);

        // explosion's rarer since it's the worst one
        int[] weights = {1, allowMirror ? 3 : 0, 2, 3, 2, 3};
        int total = 0;
        for (int w : weights) {
            total += w;
        }
        int r = caster.getRandom().nextInt(total);
        int choice = 0;
        for (int i = 0; i < weights.length; i++) {
            if ((r -= weights[i]) < 0) {
                choice = i;
                break;
            }
        }

        switch (choice) {
            case 0 -> {
                caster.displayClientMessage(Component.translatable("witchmod.ritual.backfire_table").withStyle(ChatFormatting.RED), true);
                float power = net.minecraft.util.Mth.lerp(strength,
                        Config.BACKFIRE_EXPLOSION_POWER_MIN.get().floatValue(), Config.BACKFIRE_EXPLOSION_POWER_MAX.get().floatValue());
                // null source on purpose so the caster gets caught in it too
                level.explode(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, power, Level.ExplosionInteraction.MOB);
                return "backfire_explode";
            }
            case 1 -> {
                EffectManager.apply(caster, effect, durationTicks, null);
                caster.displayClientMessage(Component.translatable("witchmod.ritual.backfire_mirror").withStyle(ChatFormatting.RED), true);
                return "backfire_mirror";
            }
            case 2 -> {  // woolliam
                spawnWoolliam(level, pos);
                caster.displayClientMessage(Component.translatable("witchmod.ritual.backfire_woolliam").withStyle(ChatFormatting.RED), true);
                return "backfire_woolliam";
            }
            case 3 -> {
                Holder.Reference<Effect> curse = pickRandomCurseLowBiased(caster);
                if (curse != null) {
                    EffectManager.apply(caster, curse, durationTicks, null);
                }
                caster.displayClientMessage(Component.translatable("witchmod.ritual.backfire_random").withStyle(ChatFormatting.RED), true);
                return "backfire_random_curse";
            }
            case 4 -> {
                shuffleInventory(caster);
                caster.displayClientMessage(Component.translatable("witchmod.ritual.backfire_shuffle").withStyle(ChatFormatting.RED), true);
                return "backfire_shuffle";
            }
            default -> {
                float dmg = net.minecraft.util.Mth.lerp(strength,
                        Config.BACKFIRE_DAMAGE_MIN.get().floatValue(), Config.BACKFIRE_DAMAGE_MAX.get().floatValue());
                caster.hurt(WitchModDamageTypes.ritualBackfire(level), dmg);
                caster.displayClientMessage(Component.translatable("witchmod.ritual.backfire_damage").withStyle(ChatFormatting.RED), true);
                return "backfire_damage";
            }
        }
    }

    private static void spawnWoolliam(ServerLevel level, BlockPos pos) {
        net.minecraft.world.entity.animal.Sheep sheep = net.minecraft.world.entity.EntityType.SHEEP.create(level);
        if (sheep == null) {
            return;
        }
        sheep.moveTo(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5,
                level.random.nextFloat() * 360F, 0F);
        sheep.setCustomName(Component.literal("Woolliam"));
        sheep.addTag("witchmod_character");  // he's a character, the puppeteer leaves him alone
        sheep.setCustomNameVisible(true);
        sheep.setPersistenceRequired();
        level.addFreshEntity(sheep);
    }

    private static void shuffleInventory(ServerPlayer caster) {
        var inv = caster.getInventory();
        for (int i = 35; i > 0; i--) {
            int j = caster.getRandom().nextInt(i + 1);
            ItemStack tmp = inv.getItem(i);
            inv.setItem(i, inv.getItem(j));
            inv.setItem(j, tmp);
        }
        inv.setChanged();
        caster.containerMenu.broadcastChanges();
    }

    private static Holder.Reference<Effect> pickRandomCurseLowBiased(ServerPlayer caster) {
        List<Holder.Reference<Effect>> curses = WitchModRegistries.EFFECT_REGISTRY.holders()
                .filter(holder -> com.oliver.witchmod.data.SpecialAttachments.inRandomPools(holder.value()))
                .filter(holder -> holder.value().category() == EffectCategory.CURSE)
                .toList();
        if (curses.isEmpty()) {
            return null;
        }
        double totalWeight = 0.0;
        for (Holder.Reference<Effect> holder : curses) {
            totalWeight += weightFor(holder);
        }
        double roll = caster.getRandom().nextDouble() * totalWeight;
        for (Holder.Reference<Effect> holder : curses) {
            roll -= weightFor(holder);
            if (roll <= 0.0) {
                return holder;
            }
        }
        return curses.get(curses.size() - 1);
    }
}
