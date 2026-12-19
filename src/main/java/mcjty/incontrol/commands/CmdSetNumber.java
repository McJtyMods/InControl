package mcjty.incontrol.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import mcjty.incontrol.data.DataStorage;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;

public class CmdSetNumber {

    public static ArgumentBuilder<CommandSourceStack, ?> register(CommandDispatcher<CommandSourceStack> dispatcher) {
        return Commands.literal("setnumber")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.argument("number", StringArgument.word())
                        .then(Commands.argument("value", IntegerArgument.integer())
                                .executes(CmdSetNumber::setNumber)));
    }

    private static int setNumber(CommandContext<CommandSourceStack> context) {
        String number = context.getArgument("number", String.class);
        int value = context.getArgument("value", Integer.class);
        DataStorage data = DataStorage.getData(context.getSource().getLevel());
        data.setNumber(number, value);
        return 0;
    }
}
