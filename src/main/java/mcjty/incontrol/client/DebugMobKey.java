package mcjty.incontrol.client;

import com.mojang.blaze3d.platform.InputConstants;
import mcjty.incontrol.InControl;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = InControl.MODID, dist = Dist.CLIENT)
public final class DebugMobKey {

    private final KeyMapping debugMob = new KeyMapping("key.incontrol.debug_mob", KeyConflictContext.IN_GAME,
            InputConstants.getKey("key.keyboard.i"), KeyMapping.Category.register(Identifier.parse("incontrol:debug")));

    public DebugMobKey(IEventBus modBus) {
        modBus.addListener((RegisterKeyMappingsEvent event) -> event.register(debugMob));
        NeoForge.EVENT_BUS.addListener((InputEvent.Key event) -> handleInput(event.getAction()));
        NeoForge.EVENT_BUS.addListener((InputEvent.MouseButton.Post event) -> handleInput(event.getAction()));
    }

    private void handleInput(int action) {
        // Consume queued repeats without sending another command.
        if (!debugMob.consumeClick() || action != InputConstants.PRESS) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.gui.screen() == null && minecraft.gui.overlay() == null) {
            minecraft.player.connection.sendCommand("incontrol debug mob");
        }
    }
}
