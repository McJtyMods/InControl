package mcjty.incontrol.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public final class DebugMobKey implements ClientModInitializer {

    private final KeyMapping debugMob = new KeyMapping("key.incontrol.debug_mob", InputConstants.Type.KEYSYM,
            InputConstants.KEY_I, "key.categories.incontrol");
    private boolean held;

    @Override
    public void onInitializeClient() {
        KeyBindingHelper.registerKeyBinding(debugMob);
        ClientTickEvents.END_CLIENT_TICK.register(this::handleInput);
    }

    private void handleInput(Minecraft minecraft) {
        // Drain repeats and clicks made in menus so they cannot trigger a later inspection.
        boolean pressed = false;
        while (debugMob.consumeClick()) {
            pressed = true;
        }
        if (pressed && !held && minecraft.player != null && minecraft.screen == null && minecraft.getOverlay() == null) {
            minecraft.player.connection.sendCommand("incontrol debug mob");
        }
        held = debugMob.isDown();
    }
}
