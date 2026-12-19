package mcjty.incontrol.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import mcjty.incontrol.rules.SpawnDebug;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import javax.annotation.Nullable;
import java.util.List;

public class CmdDebug {

    public static ArgumentBuilder<CommandSourceStack, ?> register(CommandDispatcher<CommandSourceStack> dispatcher) {
        return Commands.literal("debug")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ALL))
                .executes(ctx -> toggle(ctx.getSource()))
                .then(Commands.literal("mob")
                        .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .executes(ctx -> inspectLookedAtMob(ctx.getSource()))
                        .then(Commands.argument("target", EntityArgument.entity())
                                .executes(ctx -> inspect(ctx.getSource(), EntityArgument.getEntity(ctx, "target")))))
                .then(Commands.literal("lastfail")
                        .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("mob", IdentifierArgument.id())
                                .suggests(SuggestionProviders.serverOnly((server, ctx, builder) ->
                                        SuggestionContext.suggestResource(BuiltInRegistries.ENTITY_TYPE.keySet(), builder)))
                                .executes(ctx -> lastFailure(ctx.getSource(), IdentifierArgument.getId(ctx, "mob"), null))
                                .then(Commands.argument("rule", IntegerArgument.integer(1))
                                        .executes(ctx -> lastFailure(ctx.getSource(), IdentifierArgument.getId(ctx, "mob"),
                                                IntegerArgument.getInteger(ctx, "rule"))))));
    }

    private static int inspectLookedAtMob(CommandSourceStack source) throws CommandSyntaxException {
        Player player = source.getPlayerOrException();
        HitResult hit = ProjectileUtil.getHitResultOnViewVector(player, CmdDebug::isMob, 32);
        if (hit instanceof EntityHitResult target) {
            return inspect(source, target.getEntity());
        }
        source.sendFailure(Component.literal("Look at a mob within 32 blocks or specify a single target."));
        return 0;
    }

    private static boolean isMob(Entity entity) {
        return entity instanceof LivingEntity && !(entity instanceof Player);
    }

    private static int toggle(CommandSourceStack source) {
        boolean enabled = SpawnDebug.current() == null;
        SpawnDebug.setEnabled(enabled);
        source.sendSuccess(() -> Component.literal(enabled
                ? "Enabled InControl debug mode. Use /incontrol debug mob or /incontrol debug lastfail <mob> [rule]."
                : "Disabled InControl debug mode and cleared spawn history."), false);
        return 1;
    }

    private static int inspect(CommandSourceStack source, Entity target) {
        SpawnDebug debug = SpawnDebug.current();
        if (debug == null) {
            source.sendFailure(Component.literal("Enable /incontrol debug before the mob spawns."));
            return 0;
        }
        if (!isMob(target)) {
            source.sendFailure(Component.literal("Select a single non-player living entity."));
            return 0;
        }
        List<String> lines = debug.report(target);
        if (lines.isEmpty()) {
            source.sendFailure(Component.literal("No spawn history for this mob. Reproduce the spawn with debug on after the last rule reload."));
            return 0;
        }
        return showReport(source, lines);
    }

    private static int lastFailure(CommandSourceStack source, Identifier mobId, @Nullable Integer rule) {
        SpawnDebug debug = SpawnDebug.current();
        if (debug == null) {
            source.sendFailure(Component.literal("Enable /incontrol debug before reproducing the failed spawn."));
            return 0;
        }
        if (!BuiltInRegistries.ENTITY_TYPE.containsKey(mobId)) {
            source.sendFailure(Component.literal("Unknown entity type " + mobId));
            return 0;
        }
        List<String> lines = debug.lastFailure(mobId, rule);
        if (lines.isEmpty()) {
            String filter = rule == null ? "" : " by rule #" + rule;
            source.sendFailure(Component.literal("No spawn.json denial recorded for " + mobId + filter + " in this debug session."));
            return 0;
        }
        return showReport(source, lines);
    }

    private static int showReport(CommandSourceStack source, List<String> lines) {
        source.sendSuccess(() -> Component.literal(lines.get(0)).withStyle(ChatFormatting.GOLD), false);
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            ChatFormatting color = line.startsWith("    #") ? ChatFormatting.WHITE : ChatFormatting.AQUA;
            source.sendSuccess(() -> Component.literal(line).withStyle(color), false);
        }
        return 1;
    }
}
