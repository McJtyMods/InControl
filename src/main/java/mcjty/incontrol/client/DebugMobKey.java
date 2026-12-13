package mcjty.incontrol.client;

import com.mojang.blaze3d.platform.InputConstants;
import mcjty.incontrol.InControl;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = InControl.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public class DebugMobKey {

    private static final KeyMapping DEBUG_MOB = new KeyMapping("key.incontrol.debug_mob", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, InputConstants.KEY_I, "key.categories.incontrol");

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(DEBUG_MOB);
        MinecraftForge.EVENT_BUS.addListener((InputEvent.Key input) -> handleInput(input.getAction()));
        MinecraftForge.EVENT_BUS.addListener((InputEvent.MouseButton.Post input) -> handleInput(input.getAction()));
    }

    private static void handleInput(int action) {
        // Minecraft queues clicks for key repeats too. Consume them without sending another command.
        if (!DEBUG_MOB.consumeClick() || action != InputConstants.PRESS) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.screen == null && minecraft.getOverlay() == null) {
            minecraft.player.connection.sendCommand("incontrol debug mob");
        }
    }
}
