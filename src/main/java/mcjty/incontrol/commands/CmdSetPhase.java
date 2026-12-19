package mcjty.incontrol.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import mcjty.incontrol.data.DataStorage;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;

public class CmdSetPhase {

    public static ArgumentBuilder<CommandSourceStack, ?> register(CommandDispatcher<CommandSourceStack> dispatcher) {
        return Commands.literal("setphase")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.argument("phase", StringArgument.word())
                        .executes(CmdSetPhase::setPhase));
    }

    private static int setPhase(CommandContext<CommandSourceStack> context) {
        String phase = context.getArgument("phase", String.class);
        DataStorage data = DataStorage.getData(context.getSource().getLevel());
        data.setPhase(phase, true);
        return 0;
    }
}
