package mcjty.incontrol.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public final class DebugMobKey implements ClientModInitializer {

    private final KeyMapping debugMob = new KeyMapping("key.incontrol.debug_mob", InputConstants.Type.KEYBOARD,
            InputConstants.KEY_I, KeyMapping.Category.register(Identifier.parse("incontrol:debug")));
    private boolean held;

    @Override
    public void onInitializeClient() {
        KeyMappingHelper.registerKeyMapping(debugMob);
        ClientTickEvents.END_CLIENT_TICK.register(this::handleInput);
    }

    private void handleInput(Minecraft minecraft) {
        // Drain repeats and clicks made in menus so they cannot trigger a later inspection.
        boolean pressed = false;
        while (debugMob.consumeClick()) {
            pressed = true;
        }
        if (pressed && !held && minecraft.player != null && minecraft.gui.screen() == null && minecraft.gui.overlay() == null) {
            minecraft.player.connection.sendCommand("incontrol debug mob");
        }
        held = debugMob.isDown();
    }
}
