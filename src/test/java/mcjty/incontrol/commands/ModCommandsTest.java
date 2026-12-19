package mcjty.incontrol.commands;

import net.minecraft.SharedConstants;
import net.minecraft.commands.Commands;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class ModCommandsTest {

    @Test
    void minecraftCanBuildTheCommandAndSuggestionTrees() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        // Raw Brigadier arguments compile but fail when Minecraft loads a world.
        assertDoesNotThrow(() -> new Commands(ModCommands::register));
    }
}
