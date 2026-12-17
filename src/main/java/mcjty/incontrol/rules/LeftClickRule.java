package mcjty.incontrol.rules;

import com.google.gson.JsonElement;
import mcjty.incontrol.tools.typed.AttributeMap;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Set;

public class LeftClickRule extends ClickRule {

    private LeftClickRule(AttributeMap map, Set<String> phases, int index) {
        super(map, phases, index);
    }

    public boolean match(PlayerInteractEvent.LeftClickBlock event) {
        return match(ClickContext.block(event));
    }

    public void action(PlayerInteractEvent.LeftClickBlock event) {
        action(ClickContext.block(event));
    }

    public static LeftClickRule parse(JsonElement element, int index) {
        return parse(element, index, "leftclicks.json", LeftClickRule::new);
    }
}
