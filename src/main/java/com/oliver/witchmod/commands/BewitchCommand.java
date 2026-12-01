package com.oliver.witchmod.commands;

import java.util.Collection;
import java.util.Collections;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.commands.arguments.TimeArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import com.oliver.witchmod.Config;
import com.oliver.witchmod.data.ActiveEffectInstance;
import com.oliver.witchmod.data.ActiveEffects;
import com.oliver.witchmod.data.CapturedEffect;
import com.oliver.witchmod.data.DiscoveryManager;
import com.oliver.witchmod.data.Effect;
import com.oliver.witchmod.data.EffectCategory;
import com.oliver.witchmod.data.EffectManager;
import com.oliver.witchmod.data.LedgerLog;
import com.oliver.witchmod.data.Modifier;
import com.oliver.witchmod.data.OrganisedStash;
import com.oliver.witchmod.data.TaxBank;
import com.oliver.witchmod.data.WitchModAttachments;
import com.oliver.witchmod.data.WitchModRegistries;
import com.oliver.witchmod.effects.curses.CurseAudit;
import com.oliver.witchmod.items.JarContents;

/**
 * the /bewitch command tree. apply, remove, clear, discovery, give, debug, the works. grouped by what they touch, full
 * list's in design §15
 */
public final class BewitchCommand {
    private static final int DEFAULT_EFFECT_DURATION_TICKS = 45 * 60 * 20;

    private BewitchCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
        dispatcher.register(Commands.literal("bewitch")
                .requires(source -> source.hasPermission(2))
                // effect management, top level and short
                .then(applyNode(context))
                .then(dummyNode(context))
                .then(removeNode(context))
                .then(clearNode(context))
                // grouped
                .then(discoveryNode(context))
                .then(giveNode(context))
                .then(debugNode(context))
                // standalone
                .then(Commands.literal("organised").executes(BewitchCommand::openOrganised)));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> applyNode(CommandBuildContext context) {
        return Commands.literal("apply")
                .then(Commands.argument("effect", effectArg(context))
                        .executes(ctx -> applyEffect(ctx, self(ctx), DEFAULT_EFFECT_DURATION_TICKS, false, null))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> applyEffect(ctx, targets(ctx), DEFAULT_EFFECT_DURATION_TICKS, false, null))
                                .then(Commands.argument("duration", TimeArgument.time(1))
                                        .executes(ctx -> applyEffect(ctx, targets(ctx), duration(ctx), false, null))
                                        .then(modifierArg(ctx -> applyWithModifierArg(ctx, targets(ctx), duration(ctx)))))
                                .then(modifierArg(ctx -> applyWithModifierArg(ctx, targets(ctx), DEFAULT_EFFECT_DURATION_TICKS)))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> modifierArg(Command<CommandSourceStack> exec) {
        return Commands.argument("modifier", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                        java.util.Arrays.stream(Modifier.values()).map(Modifier::id), b))
                .executes(exec);
    }

    private static int applyWithModifierArg(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> targets, int durationTicks)
            throws CommandSyntaxException {
        String id = StringArgumentType.getString(ctx, "modifier");
        Modifier modifier = null;
        for (Modifier m : Modifier.values()) {
            if (m.id().equals(id)) {
                modifier = m;
                break;
            }
        }
        if (modifier == null) {
            ctx.getSource().sendFailure(Component.literal("Unknown modifier: " + id));
            return 0;
        }
        if (Config.isModifierDisabled(modifier.id())) {
            ctx.getSource().sendFailure(Component.literal("The " + DiscoveryManager.titleCase(modifier.id())
                    + " modifier is disabled on this server."));
            return 0;
        }
        return applyEffect(ctx, targets, durationTicks, false, modifier);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> dummyNode(CommandBuildContext context) {
        return Commands.literal("dummy")
                .then(Commands.argument("effect", effectArg(context))
                        .executes(ctx -> applyEffect(ctx, self(ctx), DEFAULT_EFFECT_DURATION_TICKS, true, null))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> applyEffect(ctx, targets(ctx), DEFAULT_EFFECT_DURATION_TICKS, true, null))
                                .then(Commands.argument("duration", TimeArgument.time(1))
                                        .executes(ctx -> applyEffect(ctx, targets(ctx), duration(ctx), true, null)))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> removeNode(CommandBuildContext context) {
        return Commands.literal("remove")
                .then(Commands.argument("effect", effectArg(context))
                        .executes(ctx -> removeEffect(ctx, self(ctx)))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> removeEffect(ctx, targets(ctx)))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> clearNode(CommandBuildContext context) {
        return Commands.literal("clear")
                .executes(ctx -> clearEffects(ctx, self(ctx), null))
                .then(Commands.argument("targets", EntityArgument.players())
                        .executes(ctx -> clearEffects(ctx, targets(ctx), null))
                        .then(Commands.literal("all")
                                .executes(ctx -> clearEffects(ctx, targets(ctx), null)))
                        .then(Commands.literal("curses")
                                .executes(ctx -> clearEffects(ctx, targets(ctx), EffectCategory.CURSE)))
                        .then(Commands.literal("blessings")
                                .executes(ctx -> clearEffects(ctx, targets(ctx), EffectCategory.BLESSING))));
    }

    private static int applyEffect(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> targets,
                                   int durationTicks, boolean dummy, @Nullable Modifier modifier) throws CommandSyntaxException {
        Holder.Reference<Effect> effect = effect(ctx);
        ServerPlayer caster = dummy ? null : ctx.getSource().getPlayer();
        String casterName = dummy ? "dummy" : (caster != null ? caster.getName().getString() : "command");
        String modifierName = modifier == null ? null : DiscoveryManager.titleCase(modifier.id());
        long gameTime = ctx.getSource().getLevel().getGameTime();

        // audit's refused while the tax bank is full
        if (effect.value() instanceof CurseAudit) {
            TaxBank bank = TaxBank.get(ctx.getSource().getServer());
            if (bank.isFull()) {
                ctx.getSource().sendFailure(Component.literal("The tax bank is full ("
                        + bank.contents().size() + " stacks) — pay it out with the Tax Man blessing first."));
                return 0;
            }
            if (bank.shouldWarn()) {
                ctx.getSource().sendSuccess(() -> Component.literal("Heads up: the tax bank is "
                        + Math.round(bank.fullness() * 100) + "% full."), false);
            }
        }

        int landed = 0;
        for (ServerPlayer target : targets) {
            // goes through the table's modifier aware apply so modifiers actually do their thing
            boolean ok = com.oliver.witchmod.blocks.BewitchingTableRitual.applyWithModifier(
                    target.serverLevel(), target, effect, durationTicks, caster, modifier,
                    Config.disabledAttachmentsCommandBypass());
            String result = ok ? (dummy ? "success" : "command")
                    : (EffectManager.wouldBlock(target, caster) ? "blocked" : "refused");
            LedgerLog.log(Optional.of(casterName), target.getName().getString(), effect.key().location(),
                    result, gameTime, false,
                    net.minecraft.core.GlobalPos.of(target.level().dimension(), target.blockPosition()), modifierName);
            if (ok) {
                landed++;
            }
        }

        int applied = landed;
        String verb = dummy ? "'dummy' cast" : "Cast";
        String suffix = modifierName == null ? "" : " with " + modifierName;
        ctx.getSource().sendSuccess(() -> Component.literal(verb + " " + effect.key().location().getPath()
                + suffix + " on " + targets.size() + " player(s) — " + applied + " landed."), true);
        return applied;
    }

    private static int removeEffect(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> targets)
            throws CommandSyntaxException {
        Holder.Reference<Effect> effect = effect(ctx);
        int removed = 0;
        for (ServerPlayer target : targets) {
            if (EffectManager.remove(target, effect)) {
                removed++;
            }
        }
        int finalRemoved = removed;
        ctx.getSource().sendSuccess(() -> Component.literal("Removed " + effect.key().location().getPath()
                + " from " + finalRemoved + " player(s)."), true);
        return removed;
    }

    private static int clearEffects(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> targets,
                                    @Nullable EffectCategory category) {
        int total = 0;
        for (ServerPlayer target : targets) {
            total += EffectManager.removeAll(target, category);
        }
        int finalTotal = total;
        String what = category == null ? "attachment(s)"
                : (category == EffectCategory.CURSE ? "curse(s)" : "blessing(s)");
        ctx.getSource().sendSuccess(() -> Component.literal("Cleared " + finalTotal + " " + what + "."), true);
        return total;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> discoveryNode(CommandBuildContext context) {
        return Commands.literal("discovery")
                .then(discoverySide(context, "add", true))
                .then(discoverySide(context, "remove", false));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> discoverySide(CommandBuildContext context, String name, boolean add) {
        return Commands.literal(name)
                .then(Commands.literal("effect")
                        .then(Commands.argument("effect", effectArg(context))
                                .executes(ctx -> discoveryEffect(ctx, self(ctx), add))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> discoveryEffect(ctx, targets(ctx), add)))))
                .then(Commands.literal("modifier")
                        .then(Commands.argument("modifier", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                        java.util.Arrays.stream(Modifier.values()).map(Modifier::id), b))
                                .executes(ctx -> discoveryModifier(ctx, self(ctx), add))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> discoveryModifier(ctx, targets(ctx), add)))))
                .then(Commands.literal("all")
                        .executes(ctx -> discoveryAll(ctx, self(ctx), add))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> discoveryAll(ctx, targets(ctx), add))));
    }

    private static int discoveryEffect(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> targets, boolean add) throws CommandSyntaxException {
        Holder.Reference<Effect> effect = effect(ctx);
        for (ServerPlayer target : targets) {
            DiscoveryManager.setEffectDiscovered(target, effect.key().location(), add);
        }
        ctx.getSource().sendSuccess(() -> Component.literal((add ? "Discovered " : "Un-discovered ")
                + effect.key().location().getPath() + " for " + targets.size() + " player(s)."), true);
        return targets.size();
    }

    private static int discoveryModifier(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> targets, boolean add) {
        String id = StringArgumentType.getString(ctx, "modifier");
        Modifier found = null;
        for (Modifier m : Modifier.values()) {
            if (m.id().equals(id)) {
                found = m;
                break;
            }
        }
        if (found == null) {
            ctx.getSource().sendFailure(Component.literal("Unknown modifier: " + id));
            return 0;
        }
        Modifier modifier = found;
        for (ServerPlayer target : targets) {
            DiscoveryManager.setModifierDiscovered(target, modifier, add);
        }
        ctx.getSource().sendSuccess(() -> Component.literal((add ? "Discovered " : "Un-discovered ")
                + "modifier " + id + " for " + targets.size() + " player(s)."), true);
        return targets.size();
    }

    private static int discoveryAll(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> targets, boolean add) {
        var effects = WitchModRegistries.EFFECT_REGISTRY.holders().toList();
        for (ServerPlayer target : targets) {
            for (var holder : effects) {
                DiscoveryManager.setEffectDiscovered(target, holder.key().location(), add);
            }
            for (Modifier m : Modifier.values()) {
                DiscoveryManager.setModifierDiscovered(target, m, add);
            }
        }
        ctx.getSource().sendSuccess(() -> Component.literal((add ? "Discovered ALL " : "Cleared ALL ")
                + "attachments + modifiers for " + targets.size() + " player(s)."), true);
        return targets.size();
    }

    private static LiteralArgumentBuilder<CommandSourceStack> giveNode(CommandBuildContext context) {
        return Commands.literal("give")
                .then(giveJarNode(context))
                .then(giveNamedJarNode())
                .then(Commands.literal("essence")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer p = EntityArgument.getPlayer(ctx, "player");
                                    return giveEssence(ctx, p.getUUID(), p.getName().getString());
                                }))
                        .then(Commands.literal("uuid")
                                .then(Commands.argument("uuid", UuidArgument.uuid())
                                        .executes(ctx -> {
                                            java.util.UUID uuid = UuidArgument.getUuid(ctx, "uuid");
                                            return giveEssence(ctx, uuid, resolveName(ctx.getSource().getServer(), uuid));
                                        }))))
                .then(Commands.literal("voodoo")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer p = EntityArgument.getPlayer(ctx, "player");
                                    return giveDoll(ctx, p.getUUID(), p.getName().getString());
                                }))
                        .then(Commands.literal("uuid")
                                .then(Commands.argument("uuid", UuidArgument.uuid())
                                        .executes(ctx -> {
                                            java.util.UUID uuid = UuidArgument.getUuid(ctx, "uuid");
                                            return giveDoll(ctx, uuid, resolveName(ctx.getSource().getServer(), uuid));
                                        }))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> giveNamedJarNode() {
        return Commands.literal("namedjar")
                .then(Commands.argument("id", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                com.oliver.witchmod.loot.NamedJars.all().stream().map(j -> j.id().getPath()), builder))
                        .executes(ctx -> giveNamedJar(ctx, StringArgumentType.getString(ctx, "id"))));
    }

    private static int giveNamedJar(CommandContext<CommandSourceStack> ctx, String id) throws CommandSyntaxException {
        com.oliver.witchmod.loot.NamedJar jar = com.oliver.witchmod.loot.NamedJars.byId(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.oliver.witchmod.WitchMod.MODID, id));
        if (jar == null) {
            ctx.getSource().sendFailure(Component.literal("No named jar '" + id + "'."));
            return 0;
        }
        giveOrDrop(ctx, com.oliver.witchmod.loot.NamedJars.createStack(jar, ctx.getSource().getLevel().getRandom()));
        ctx.getSource().sendSuccess(() -> Component.literal("Gave a ").append(jar.displayName()).append("."), false);
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> giveJarNode(CommandBuildContext context) {
        var effectArg = effectArg(context);
        return Commands.literal("jar")
                .then(Commands.literal("make")
                        .then(Commands.argument("effect1", effectArg)
                                .executes(ctx -> makeJar(ctx, "effect1", null, null))
                                .then(Commands.argument("effect2", effectArg)
                                        .executes(ctx -> makeJar(ctx, "effect1", "effect2", null))
                                        .then(Commands.argument("effect3", effectArg)
                                                .executes(ctx -> makeJar(ctx, "effect1", "effect2", "effect3"))))))
                .then(Commands.literal("copy")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> copyJar(ctx, EntityArgument.getPlayer(ctx, "player")))));
    }

    private static int giveEssence(CommandContext<CommandSourceStack> ctx, java.util.UUID id, String name) throws CommandSyntaxException {
        net.minecraft.world.item.ItemStack essence =
                new net.minecraft.world.item.ItemStack(com.oliver.witchmod.items.WitchModItems.PLAYER_ESSENCE.get());
        essence.set(com.oliver.witchmod.data.WitchModDataComponents.BOUND_PLAYER,
                new com.oliver.witchmod.data.PlayerEssenceData(id, name));
        giveOrDrop(ctx, essence);
        ctx.getSource().sendSuccess(() -> Component.literal("Made a Player Essence bound to " + name + "."), false);
        return 1;
    }

    private static int giveDoll(CommandContext<CommandSourceStack> ctx, java.util.UUID id, String name) throws CommandSyntaxException {
        net.minecraft.world.item.ItemStack doll =
                new net.minecraft.world.item.ItemStack(com.oliver.witchmod.items.WitchModItems.VOODOO_DOLL.get());
        com.oliver.witchmod.items.ItemVoodooDoll.bind(doll, new com.oliver.witchmod.data.PlayerEssenceData(id, name));
        giveOrDrop(ctx, doll);
        ctx.getSource().sendSuccess(() -> Component.literal("Made a Voodoo Doll bound to " + name + "."), false);
        return 1;
    }

    private static int makeJar(CommandContext<CommandSourceStack> ctx, String key1, @Nullable String key2, @Nullable String key3)
            throws CommandSyntaxException {
        java.util.List<CapturedEffect> effects = new java.util.ArrayList<>();
        effects.add(capturedFromArg(ctx, key1));
        if (key2 != null) {
            effects.add(capturedFromArg(ctx, key2));
        }
        if (key3 != null) {
            effects.add(capturedFromArg(ctx, key3));
        }
        return giveJar(ctx, effects);
    }

    private static CapturedEffect capturedFromArg(CommandContext<CommandSourceStack> ctx, String key) throws CommandSyntaxException {
        Holder.Reference<Effect> effect = ResourceArgument.getResource(ctx, key, WitchModRegistries.EFFECT_REGISTRY_KEY);
        return new CapturedEffect(effect.key().location(), DEFAULT_EFFECT_DURATION_TICKS);
    }

    private static int copyJar(CommandContext<CommandSourceStack> ctx, ServerPlayer source) throws CommandSyntaxException {
        java.util.List<CapturedEffect> effects = snapshot(source);
        if (effects.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal(source.getName().getString() + " has no curses or blessings to bottle."));
            return 0;
        }
        return giveJar(ctx, effects);
    }

    private static java.util.List<CapturedEffect> snapshot(ServerPlayer player) {
        ActiveEffects active = player.getExistingDataOrNull(WitchModAttachments.ACTIVE_EFFECTS);
        java.util.List<CapturedEffect> effects = new java.util.ArrayList<>();
        if (active != null) {
            for (net.minecraft.resources.ResourceLocation id : active.activeIds()) {
                if (effects.size() >= JarContents.MAX) {
                    break;
                }
                Optional<ActiveEffectInstance> instance = active.get(id);
                instance.ifPresent(inst -> effects.add(new CapturedEffect(id, Math.max(1, inst.remainingTicks()))));
            }
        }
        return effects;
    }

    private static int giveJar(CommandContext<CommandSourceStack> ctx, java.util.List<CapturedEffect> effects) throws CommandSyntaxException {
        giveOrDrop(ctx, JarContents.stackFor(effects, 1));
        ctx.getSource().sendSuccess(() -> Component.literal("Made a jar holding " + effects.size() + " attachment(s)."), false);
        return effects.size();
    }

    private static String resolveName(MinecraftServer server, java.util.UUID uuid) {
        ServerPlayer online = server.getPlayerList().getPlayer(uuid);
        if (online != null) {
            return online.getName().getString();
        }
        var cache = server.getProfileCache();
        if (cache != null) {
            var profile = cache.get(uuid);
            if (profile.isPresent() && profile.get().getName() != null && !profile.get().getName().isBlank()) {
                return profile.get().getName();
            }
        }
        return uuid.toString();
    }

    private static final String[] VOODOO_INTERACTIONS =
            {"stab", "throw", "squeeze", "feed", "ignite", "freeze", "wet", "lightning",
             "shake", "potion", "arrow", "fishing"};

    private static LiteralArgumentBuilder<CommandSourceStack> debugNode(CommandBuildContext context) {
        return Commands.literal("debug")
                .then(Commands.literal("force")
                        .then(Commands.argument("effect", effectArg(context))
                                .executes(ctx -> debugForce(ctx, self(ctx), null))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> debugForce(ctx, targets(ctx), null))
                                        .then(Commands.argument("arg", StringArgumentType.greedyString())
                                                .suggests(BewitchCommand::suggestDebugArgs)
                                                .executes(ctx -> debugForce(ctx, targets(ctx),
                                                        StringArgumentType.getString(ctx, "arg")))))))
                .then(Commands.literal("voodoo")
                        .then(Commands.argument("interaction", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(VOODOO_INTERACTIONS, b))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(ctx -> forceVoodoo(ctx,
                                                StringArgumentType.getString(ctx, "interaction"),
                                                EntityArgument.getPlayer(ctx, "player"))))))
                .then(Commands.literal("ritualfx")
                        .then(Commands.argument("kind", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(RITUALFX_KINDS, b))
                                .executes(ctx -> debugRitualFx(ctx, null))
                                .then(Commands.argument("target", EntityArgument.player())
                                        .executes(ctx -> debugRitualFx(ctx, EntityArgument.getPlayer(ctx, "target"))))))
                .then(Commands.literal("voodootrack")
                        .executes(BewitchCommand::debugVoodooTrack))
                .then(Commands.literal("puppeteer")
                        .then(Commands.literal("cooldowns")
                                .executes(ctx -> debugPuppetCooldowns(ctx, self(ctx)))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> debugPuppetCooldowns(ctx, targets(ctx)))))
                        .then(Commands.literal("nocooldowns")
                                .then(Commands.argument("on", com.mojang.brigadier.arguments.BoolArgumentType.bool())
                                        .executes(ctx -> debugPuppetNoCooldowns(ctx, self(ctx),
                                                com.mojang.brigadier.arguments.BoolArgumentType.getBool(ctx, "on")))
                                        .then(Commands.argument("targets", EntityArgument.players())
                                                .executes(ctx -> debugPuppetNoCooldowns(ctx, targets(ctx),
                                                        com.mojang.brigadier.arguments.BoolArgumentType.getBool(ctx, "on")))))));
    }

    private static int debugPuppetCooldowns(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> targets) {
        int refreshed = 0;
        for (ServerPlayer player : targets) {
            if (com.oliver.witchmod.effects.blessings.puppeteer.Puppets.refreshCooldowns(player)) {
                refreshed++;
            }
        }
        int n = refreshed;
        ctx.getSource().sendSuccess(() -> Component.literal("Refreshed puppeteer cooldowns for " + targets.size() + " player(s)"
                + (n < targets.size() ? " (" + (targets.size() - n) + " had none waiting)" : "") + "."), true);
        return targets.size();
    }

    private static int debugPuppetNoCooldowns(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> targets, boolean on) {
        for (ServerPlayer player : targets) {
            if (on) {
                com.oliver.witchmod.effects.blessings.puppeteer.Puppets.NO_COOLDOWNS.add(player.getUUID());
                com.oliver.witchmod.effects.blessings.puppeteer.Puppets.refreshCooldowns(player);
            } else {
                com.oliver.witchmod.effects.blessings.puppeteer.Puppets.NO_COOLDOWNS.remove(player.getUUID());
            }
        }
        ctx.getSource().sendSuccess(() -> Component.literal("Puppeteer cooldowns " + (on ? "off" : "back on") + " for "
                + targets.size() + " player(s)."), true);
        return targets.size();
    }

    private static final java.util.List<String> RITUALFX_KINDS =
            java.util.List.of("success_blessing", "success_curse", "fizzle", "backfire", "backfire_mirror");

    private static int debugRitualFx(CommandContext<CommandSourceStack> ctx, @org.jetbrains.annotations.Nullable ServerPlayer target)
            throws CommandSyntaxException {
        ServerPlayer caster = ctx.getSource().getPlayerOrException();
        if (!(caster.level() instanceof net.minecraft.server.level.ServerLevel level)) {
            return 0;
        }
        String kind = StringArgumentType.getString(ctx, "kind").toLowerCase();
        int k;
        boolean blessing = false;
        boolean purple = false;
        switch (kind) {
            case "success_blessing" -> { k = 0; blessing = true; }
            case "success_curse" -> k = 0;
            case "fizzle" -> k = 1;
            case "backfire" -> k = 2;
            case "backfire_mirror" -> { k = 2; purple = true; }
            default -> {
                ctx.getSource().sendFailure(Component.literal("Unknown FX '" + kind + "' (" + String.join("|", RITUALFX_KINDS) + ")."));
                return 0;
            }
        }
        net.minecraft.world.item.ItemStack fxItem = caster.getMainHandItem().isEmpty()
                ? new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NETHER_STAR)
                : caster.getMainHandItem();
        // forced lash: the given target, else the nearest living thing
        net.minecraft.world.entity.LivingEntity lash = target != null && target != caster ? target : null;
        if (lash == null) {
            double bestSq = Double.MAX_VALUE;
            for (net.minecraft.world.entity.LivingEntity e : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                    caster.getBoundingBox().inflate(48.0), e -> e != caster && e.isAlive())) {
                double d = e.distanceToSqr(caster);
                if (d < bestSq) {
                    bestSq = d;
                    lash = e;
                }
            }
        }
        // a couple of blocks in front so the lash has a direction
        net.minecraft.world.phys.Vec3 look = caster.getLookAngle();
        net.minecraft.core.BlockPos origin = net.minecraft.core.BlockPos.containing(
                caster.getX() + look.x * 2.0, caster.getY(), caster.getZ() + look.z * 2.0);
        com.oliver.witchmod.network.WitchModNetwork.sendRitualFxToEntity(level, origin, k, blessing, purple, fxItem, lash);
        net.minecraft.world.entity.LivingEntity shown = lash;
        ctx.getSource().sendSuccess(() -> Component.literal("Ritual FX: " + kind
                + (shown != null ? " → " + shown.getName().getString() : " (no lash — no target nearby)")), false);
        return 1;
    }

    private static int debugVoodooTrack(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer caster = ctx.getSource().getPlayerOrException();
        net.minecraft.world.entity.Entity best = null;
        double bestSq = Double.MAX_VALUE;
        for (net.minecraft.world.entity.Entity e : caster.level().getEntities(caster,
                caster.getBoundingBox().inflate(64.0), e -> e.isAlive() && !(e instanceof net.minecraft.world.entity.player.Player))) {
            double d = e.distanceToSqr(caster);
            if (d < bestSq) {
                bestSq = d;
                best = e;
            }
        }
        if (best == null) {
            ctx.getSource().sendFailure(Component.literal("No non-player entity within 64 blocks."));
            return 0;
        }
        com.oliver.witchmod.items.ItemVoodooDoll.setDebugTrack(caster, best, 600);
        net.minecraft.world.entity.Entity found = best;
        ctx.getSource().sendSuccess(() -> Component.literal("Voodoo tracker → " + found.getName().getString() + " for 30s (hold a doll)."), false);
        return 1;
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestDebugArgs(
            CommandContext<CommandSourceStack> ctx, com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        try {
            Holder.Reference<Effect> effect = effect(ctx);
            java.util.List<String> args = effect.value().debugArgs();
            if (!args.isEmpty()) {
                // suggest against the last token so combos complete
                String remaining = builder.getRemaining();
                int lastSpace = remaining.lastIndexOf(' ');
                var b = lastSpace >= 0 ? builder.createOffset(builder.getStart() + lastSpace + 1) : builder;
                return SharedSuggestionProvider.suggest(args, b);
            }
        } catch (Exception ignored) {
            // cant resolve the effect yet, no suggestions
        }
        return builder.buildFuture();
    }

    private static int debugForce(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> targets, @Nullable String arg) throws CommandSyntaxException {
        Holder.Reference<Effect> effect = effect(ctx);
        String id = effect.key().location().toString();
        int ok = 0;
        for (ServerPlayer target : targets) {
            String feedback;
            try {
                feedback = effect.value().debugForce(target, arg == null || arg.isBlank() ? null : arg.trim());
            } catch (Exception e) {
                ctx.getSource().sendFailure(Component.literal("[debug] " + id + " on " + target.getName().getString() + " threw: " + e));
                continue;
            }
            if (feedback == null) {
                ctx.getSource().sendFailure(Component.literal(effect.key().location().getPath() + " has no forcible debug event."));
                return ok;
            }
            String line = "[debug] " + id + " -> " + target.getName().getString() + ": " + feedback;
            ctx.getSource().sendSuccess(() -> Component.literal(line), false);
            ok++;
        }
        return ok;
    }

    private static int forceVoodoo(CommandContext<CommandSourceStack> ctx, String interaction, ServerPlayer target) {
        ServerPlayer caster = ctx.getSource().getPlayer();
        ServerLevel level = target.serverLevel();
        switch (interaction.toLowerCase(java.util.Locale.ROOT)) {
            case "stab" -> com.oliver.witchmod.items.ItemVoodooDoll.voodooHurt(target,
                    caster != null ? caster : target, (float) (double) Config.VOODOO_NEEDLE_BASE_DAMAGE.get());
            case "squeeze" -> {
                com.oliver.witchmod.items.ItemVoodooDoll.voodooHurt(target, caster != null ? caster : target, 3.0F);
                target.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 40, 2, false, false, true));
            }
            case "throw" -> {
                net.minecraft.world.phys.Vec3 dir = caster != null ? caster.getLookAngle() : target.getLookAngle();
                dir = new net.minecraft.world.phys.Vec3(dir.x, 0, dir.z).normalize();
                target.push(dir.x * Config.VOODOO_THROW_FORCE.get(), 0.42, dir.z * Config.VOODOO_THROW_FORCE.get());
                target.hurtMarked = true;
            }
            case "feed" -> target.getFoodData().eat(6, 0.6F);
            case "ignite" -> target.setRemainingFireTicks(Config.VOODOO_LAVA_FIRE_TICKS.get());
            case "freeze" -> target.setTicksFrozen(target.getTicksRequiredToFreeze() + 60);
            case "wet" -> {
                target.clearFire();
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH,
                        target.getX(), target.getY() + 1.0, target.getZ(), 12, 0.35, 0.5, 0.35, 0.0);
            }
            case "lightning" -> {
                net.minecraft.world.entity.LightningBolt bolt = net.minecraft.world.entity.EntityType.LIGHTNING_BOLT.create(level);
                if (bolt != null) {
                    bolt.moveTo(target.getX(), target.getY(), target.getZ());
                    level.addFreshEntity(bolt);
                }
            }
            case "shake" -> target.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.CONFUSION, 60, 0, false, false, false));
            case "potion" -> {
                target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, 100, 0));
                target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, 100, 0));
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.EFFECT,
                        target.getX(), target.getY() + 1.0, target.getZ(), 10, 0.3, 0.5, 0.3, 0.0);
            }
            case "arrow" -> {
                target.hurt(level.damageSources().generic(), 3.0F);
                target.setArrowCount(target.getArrowCount() + 1);
                level.playSound(null, target.blockPosition(), net.minecraft.sounds.SoundEvents.ARROW_HIT,
                        net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 1.1F);
            }
            case "fishing" -> com.oliver.witchmod.items.ItemVoodooDoll.fling(target,
                    caster != null ? caster.getLookAngle() : target.getLookAngle(),
                    Config.VOODOO_FISHING_FORCE.get(), 0.55);
            default -> {
                ctx.getSource().sendFailure(Component.literal("Unknown interaction '" + interaction
                        + "'. Try: " + String.join(", ", VOODOO_INTERACTIONS)));
                return 0;
            }
        }
        ctx.getSource().sendSuccess(() -> Component.literal("Forced voodoo '" + interaction + "' on "
                + target.getName().getString() + "."), false);
        return 1;
    }

    private static int openOrganised(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        OrganisedStash.openMenu(ctx.getSource().getPlayerOrException());
        return 1;
    }

    private static com.mojang.brigadier.arguments.ArgumentType<Holder.Reference<Effect>> effectArg(CommandBuildContext context) {
        return ResourceArgument.resource(context, WitchModRegistries.EFFECT_REGISTRY_KEY);
    }

    private static Holder.Reference<Effect> effect(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return ResourceArgument.getResource(ctx, "effect", WitchModRegistries.EFFECT_REGISTRY_KEY);
    }

    private static Collection<ServerPlayer> targets(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return EntityArgument.getPlayers(ctx, "targets");
    }

    private static Collection<ServerPlayer> self(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return Collections.singletonList(ctx.getSource().getPlayerOrException());
    }

    private static int duration(CommandContext<CommandSourceStack> ctx) {
        return ctx.getArgument("duration", Integer.class);
    }

    private static void giveOrDrop(CommandContext<CommandSourceStack> ctx, net.minecraft.world.item.ItemStack stack) throws CommandSyntaxException {
        ServerPlayer receiver = ctx.getSource().getPlayerOrException();
        if (!receiver.getInventory().add(stack)) {
            receiver.drop(stack, false);
        }
    }
}
