package mcjty.incontrol.rules;

import com.google.gson.JsonElement;
import mcjty.incontrol.tools.typed.AttributeMap;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Set;

public class RightClickRule extends ClickRule {

    private RightClickRule(AttributeMap map, Set<String> phases, int index) {
        super(map, phases, index);
    }

    public boolean match(PlayerInteractEvent.RightClickBlock event) {
        return match(ClickContext.block(event));
    }

    public void action(PlayerInteractEvent.RightClickBlock event) {
        action(ClickContext.block(event));
    }

    public static RightClickRule parse(JsonElement element, int index) {
        return parse(element, index, "rightclicks.json", RightClickRule::new);
    }
}
