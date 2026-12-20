package mcjty.incontrol.commands;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import mcjty.incontrol.areas.Area;
import mcjty.incontrol.areas.AreaPreview;
import mcjty.incontrol.areas.AreaSystem;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public class CmdViewArea {

    public static ArgumentBuilder<CommandSourceStack, ?> register() {
        return Commands.literal("viewarea")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("off").executes(ctx -> stop(ctx.getSource())))
                .then(Commands.argument("area", StringArgument.string())
                        .suggests(SuggestionProviders.serverOnly((server, ctx, builder) ->
                                SuggestionContext.suggest(AreaSystem.getAreaNames().map(CmdViewArea::quoteName), builder)))
                        .executes(ctx -> show(ctx, 30))
                        .then(Commands.argument("seconds", IntegerArgument.integer(1))
                                .executes(ctx -> show(ctx, IntegerArgument.getInteger(ctx, "seconds")))));
    }

    private static String quoteName(String name) {
        return name.equals("off") ? "\"off\"" : StringArgumentType.escapeIfRequired(name);
    }

    private static int show(CommandContext<CommandSourceStack> context, int seconds) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String name = StringArgument.getString(context, "area");
        Area area = AreaSystem.getArea(name);
        if (area == null) {
            source.sendFailure(Component.literal("Unknown area '" + name + "'."));
            return 0;
        }
        if (area.dimension() != player.level().dimension()) {
            source.sendFailure(Component.literal("Area '" + name + "' is in " + area.dimension().identifier() + "."));
            return 0;
        }
        if (!AreaPreview.start(player, area, seconds)) {
            source.sendFailure(Component.literal("Area '" + name + "' contains no blocks. Check its dimensions."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Previewing '" + name + "' for " + seconds + "s (center "
                + area.center().toShortString() + "). Only lines within " + AreaPreview.RANGE + " blocks are shown."), false);
        return 1;
    }

    private static int stop(CommandSourceStack source) throws CommandSyntaxException {
        AreaPreview.stop(source.getPlayerOrException());
        source.sendSuccess(() -> Component.literal("Area preview off."), false);
        return 1;
    }
}
