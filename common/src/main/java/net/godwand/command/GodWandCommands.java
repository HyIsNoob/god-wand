package net.godwand.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.item.WandSkillLock;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import java.util.function.Predicate;

public final class GodWandCommands {
    private static final String[] SKILLS = GodWandConfig.SKILL_IDS;
    private GodWandCommands() {}
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        Predicate<CommandSourceStack> ownerOnly = source -> source.hasPermission(4);
        var root = Commands.literal("godwand").requires(source -> source.hasPermission(2));
        var lock = Commands.literal("lock");
        for (int mode = 0; mode < SKILLS.length; mode++) {
            final int skill = mode;
            lock.then(Commands.literal(SKILLS[mode]).executes(context -> change(context.getSource(), skill)));
        }
        root.then(lock).then(Commands.literal("unlock").executes(context -> change(context.getSource(), -1)));
        // Owner level only: clearing every cooldown skips the balance each skill relies on.
        root.then(Commands.literal("reset_cooldowns").requires(ownerOnly)
                .executes(context -> resetCooldowns(context.getSource(), java.util.List.of(context.getSource().getPlayerOrException())))
                .then(Commands.argument("targets", EntityArgument.players())
                        .executes(context -> resetCooldowns(context.getSource(), EntityArgument.getPlayers(context, "targets")))));

        // Live server configuration commands (OP Level 4): take effect immediately and persist to godwand-server.json.
        var config = Commands.literal("config").requires(ownerOnly);
        config.then(Commands.literal("status").executes(context -> configStatus(context.getSource())));
        config.then(Commands.literal("reload").executes(context -> configReload(context.getSource())));
        config.then(Commands.literal("terrainDamage")
                .then(Commands.argument("enabled", BoolArgumentType.bool())
                        .executes(c -> setBool(c.getSource(), "terrainDamage", BoolArgumentType.getBool(c, "enabled"), v -> GodWandConfig.SERVER.terrainDamage = v))));
        config.then(Commands.literal("protectTeammates")
                .then(Commands.argument("enabled", BoolArgumentType.bool())
                        .executes(c -> setBool(c.getSource(), "protectTeammates", BoolArgumentType.getBool(c, "enabled"), v -> GodWandConfig.SERVER.protectTeammates = v))));
        config.then(Commands.literal("pvp")
                .then(Commands.argument("enabled", BoolArgumentType.bool())
                        .executes(c -> setBool(c.getSource(), "pvp", BoolArgumentType.getBool(c, "enabled"), v -> GodWandConfig.SERVER.pvp = v))));
        config.then(Commands.literal("allowUnbreakable")
                .then(Commands.argument("enabled", BoolArgumentType.bool())
                        .executes(c -> setBool(c.getSource(), "blockDominionAllowUnbreakable", BoolArgumentType.getBool(c, "enabled"), v -> GodWandConfig.SERVER.blockDominionAllowUnbreakable = v))));
        config.then(Commands.literal("landingCooldown")
                .then(Commands.argument("enabled", BoolArgumentType.bool())
                        .executes(c -> setBool(c.getSource(), "blockDominionLandingCooldown", BoolArgumentType.getBool(c, "enabled"), v -> GodWandConfig.SERVER.blockDominionLandingCooldown = v))));
        var spellTargets = Commands.literal("spellTargets");
        for (String mode : new String[]{"no_pets", "all", "hostile"}) {
            spellTargets.then(Commands.literal(mode).executes(c -> setSpellTargets(c.getSource(), mode)));
        }
        config.then(spellTargets);
        config.then(Commands.literal("damageMultiplier")
                .then(Commands.argument("value", FloatArgumentType.floatArg(0.0f, 100.0f))
                        .executes(c -> setFloat(c.getSource(), "damageMultiplier", FloatArgumentType.getFloat(c, "value"), v -> GodWandConfig.SERVER.damageMultiplier = v))));
        config.then(Commands.literal("cooldownMultiplier")
                .then(Commands.argument("value", FloatArgumentType.floatArg(0.1f, 10.0f))
                        .executes(c -> setFloat(c.getSource(), "cooldownMultiplier", FloatArgumentType.getFloat(c, "value"), v -> GodWandConfig.SERVER.cooldownMultiplier = v))));
        config.then(Commands.literal("wingMaxSeconds")
                .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 3600))
                        .executes(c -> setWingMaxSeconds(c.getSource(), IntegerArgumentType.getInteger(c, "seconds")))));
        config.then(Commands.literal("wingMaxSpeed")
                .then(Commands.argument("blocksPerSecond", FloatArgumentType.floatArg(20.0f, 100.0f))
                        .executes(c -> setFloat(c.getSource(), "blockDominionWingMaxSpeedBps",
                                FloatArgumentType.getFloat(c, "blocksPerSecond"),
                                v -> GodWandConfig.SERVER.blockDominionWingMaxSpeedBps = v))));
        var skillCmd = Commands.literal("skill");
        var enableSkill = Commands.literal("enable");
        var disableSkill = Commands.literal("disable");
        for (int mode = 0; mode < SKILLS.length; mode++) {
            final int idx = mode;
            enableSkill.then(Commands.literal(SKILLS[mode]).executes(c -> toggleSkill(c.getSource(), idx, true)));
            disableSkill.then(Commands.literal(SKILLS[mode]).executes(c -> toggleSkill(c.getSource(), idx, false)));
        }
        skillCmd.then(enableSkill).then(disableSkill);
        config.then(skillCmd);
        root.then(config);

        dispatcher.register(root);
    }

    private static int configStatus(CommandSourceStack source) {
        var cfg = GodWandConfig.SERVER;
        String disabled = cfg.disabledSkills == null || cfg.disabledSkills.isEmpty() ? "none" : String.join(", ", cfg.disabledSkills);
        String wingLimit = cfg.blockDominionWingMaxTicks <= 0 ? "unlimited" : (cfg.blockDominionWingMaxTicks / 20) + "s";
        source.sendSuccess(() -> Component.translatable("command.godwand.config_status",
                cfg.terrainDamage, cfg.pvp, cfg.spellTargets,
                String.format(java.util.Locale.ROOT, "%.2fx", cfg.damageMultiplier),
                String.format(java.util.Locale.ROOT, "%.2fx", cfg.cooldownMultiplier),
                cfg.blockDominionAllowUnbreakable, wingLimit, cfg.blockDominionLandingCooldown, disabled), false);
        return 1;
    }

    private static int configReload(CommandSourceStack source) {
        GodWandConfig.reloadServer();
        net.godwand.config.GodWandConfigSync.broadcastAll(source.getServer());
        source.sendSuccess(() -> Component.translatable("command.godwand.config_reloaded"), true);
        return 1;
    }

    private static int setBool(CommandSourceStack source, String key, boolean value, java.util.function.Consumer<Boolean> setter) {
        setter.accept(value);
        GodWandConfig.SERVER.validate();
        GodWandConfig.saveServer();
        net.godwand.config.GodWandConfigSync.broadcastAll(source.getServer());
        source.sendSuccess(() -> Component.translatable("command.godwand.config_set", key, String.valueOf(value)), true);
        return 1;
    }

    private static int setFloat(CommandSourceStack source, String key, float value, java.util.function.Consumer<Float> setter) {
        setter.accept(value);
        GodWandConfig.SERVER.validate();
        GodWandConfig.saveServer();
        net.godwand.config.GodWandConfigSync.broadcastAll(source.getServer());
        source.sendSuccess(() -> Component.translatable("command.godwand.config_set", key, String.format(java.util.Locale.ROOT, "%.2f", value)), true);
        return 1;
    }

    private static int setSpellTargets(CommandSourceStack source, String mode) {
        GodWandConfig.SERVER.spellTargets = mode;
        GodWandConfig.SERVER.validate();
        GodWandConfig.saveServer();
        net.godwand.config.GodWandConfigSync.broadcastAll(source.getServer());
        source.sendSuccess(() -> Component.translatable("command.godwand.config_set", "spellTargets", mode), true);
        return 1;
    }

    private static int setWingMaxSeconds(CommandSourceStack source, int seconds) {
        GodWandConfig.SERVER.blockDominionWingMaxTicks = Math.min(72000, Math.max(0, seconds * 20));
        GodWandConfig.SERVER.validate();
        GodWandConfig.saveServer();
        net.godwand.config.GodWandConfigSync.broadcastAll(source.getServer());
        String label = seconds == 0 ? "0 (unlimited)" : seconds + "s (" + GodWandConfig.SERVER.blockDominionWingMaxTicks + " ticks)";
        source.sendSuccess(() -> Component.translatable("command.godwand.config_set", "blockDominionWingMaxTicks", label), true);
        return 1;
    }

    private static int toggleSkill(CommandSourceStack source, int mode, boolean enable) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var list = GodWandConfig.SERVER.disabledSkills;
        if (list == null) {
            list = new java.util.ArrayList<>();
            GodWandConfig.SERVER.disabledSkills = list;
        }
        String canonical = SKILLS[mode];
        if (enable) {
            list.removeIf(entry -> GodWandConfig.resolveSkillMode(entry) == mode);
        } else {
            int nextMask = GodWandConfig.SERVER.disabledMask() | (1 << mode);
            if (nextMask == (1 << SKILLS.length) - 1) {
                throw new SimpleCommandExceptionType(Component.translatable("command.godwand.config_all_disabled")).create();
            }
            if (list.stream().noneMatch(entry -> GodWandConfig.resolveSkillMode(entry) == mode)) {
                list.add(canonical);
            }
        }
        GodWandConfig.SERVER.validate();
        GodWandConfig.saveServer();
        net.godwand.config.GodWandConfigSync.broadcastAll(source.getServer());
        source.sendSuccess(() -> Component.translatable(enable ? "command.godwand.skill_enabled" : "command.godwand.skill_disabled",
                Component.translatable("skill.godwand." + mode)), true);
        return 1;
    }

    private static int resetCooldowns(CommandSourceStack source, java.util.Collection<net.minecraft.server.level.ServerPlayer> players) {
        for (var player : players) net.godwand.skill.SkillCooldowns.reset(player);
        source.sendSuccess(() -> Component.translatable("command.godwand.cooldowns_reset", players.size()), true);
        return players.size();
    }
    private static int change(CommandSourceStack source, int mode) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = source.getPlayerOrException();
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof GodWandItem))
            throw new SimpleCommandExceptionType(Component.translatable("command.godwand.hold_wand")).create();
        if (player.isUsingItem())
            throw new SimpleCommandExceptionType(Component.translatable("command.godwand.stop_casting")).create();
        if (mode < 0) WandSkillLock.unlock(stack); else WandSkillLock.lock(stack, mode);
        player.containerMenu.broadcastChanges();
        source.sendSuccess(() -> mode < 0 ? Component.translatable("command.godwand.unlocked") :
                Component.translatable("message.godwand.skill_locked", Component.translatable("skill.godwand." + mode)), true);
        return 1;
    }
}
