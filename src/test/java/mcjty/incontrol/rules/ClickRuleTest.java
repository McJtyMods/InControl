package mcjty.incontrol.rules;

import com.google.gson.JsonParser;
import mcjty.incontrol.tools.typed.AttributeMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.eventbus.api.Event;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static mcjty.incontrol.rules.support.RuleKeys.*;
import static org.junit.jupiter.api.Assertions.*;

class ClickRuleTest {

    @Test
    void legacyBlockRulesKeepPhasesAndResultAliases() {
        var rule = LeftClickRule.parse(JsonParser.parseString("""
                {"phase":"start","result":false,"setheldamount":"-1"}
                """), 2);
        assertEquals(Set.of("start"), rule.getPhases());
        assertEquals(3, rule.getRuleNumber());
        assertEquals(Event.Result.DENY, rule.getResult());
        assertEquals(Event.Result.ALLOW, RightClickRule.parse(JsonParser.parseString("{\"result\":true}"), 0).getResult());
        assertEquals(Event.Result.DEFAULT, RightClickRule.parse(JsonParser.parseString("{}"), 0).getResult());
    }

    @Test
    void rightClickFallbackCannotChargeTwiceOrAffectAnotherTarget() {
        var specific = new ClickEvents.RightClick(17, InteractionHand.MAIN_HAND, true, 10, Event.Result.DENY);
        assertTrue(specific.isFollowUp(17, InteractionHand.MAIN_HAND, false));
        assertTrue(specific.isFollowUp(17, InteractionHand.OFF_HAND, true));
        assertFalse(specific.isFollowUp(17, InteractionHand.MAIN_HAND, true));
        assertFalse(specific.isFollowUp(18, InteractionHand.MAIN_HAND, false));

        var noMatch = new ClickEvents.RightClick(17, InteractionHand.MAIN_HAND, true, 10, null);
        assertTrue(noMatch.isFollowUp(17, InteractionHand.MAIN_HAND, false));
        assertFalse(noMatch.isFollowUp(17, InteractionHand.OFF_HAND, true));
    }

    @Test
    void consumptionRequiresABooleanOrNonNegativeCount() {
        assertEquals(0, ClickRule.consumption("false"));
        assertEquals(1, ClickRule.consumption("true"));
        assertEquals(3, ClickRule.consumption("3"));
        assertThrows(IllegalArgumentException.class, () -> ClickRule.consumption("-1"));
        assertThrows(IllegalArgumentException.class, () -> ClickRule.consumption("1.5"));
    }

    @Test
    void repairStagesMergeAndRemainLocalToTheTarget() {
        AttributeMap first = new AttributeMap();
        first.set(NOTENTITYDATA, "{frame:true}");
        first.set(ACTION_SETENTITYDATA, "{frame:true}");
        AttributeMap last = new AttributeMap();
        last.set(ENTITYDATA, "{frame:true}");
        last.set(NOTENTITYDATA, "{repaired:true}");
        last.set(ACTION_SETENTITYDATA, "{repaired:true}");
        ClickData frame = new ClickData(first);
        ClickData finish = new ClickData(last);

        CompoundTag target = new CompoundTag();
        target.putString("other_mod", "untouched");
        assertTrue(frame.matchesData(target.getCompound("incontrol")));
        assertFalse(finish.matchesData(target.getCompound("incontrol")));
        frame.updateData(target);

        CompoundTag restored = target.copy();
        assertFalse(frame.matchesData(restored.getCompound("incontrol")));
        assertTrue(finish.matchesData(restored.getCompound("incontrol")));
        assertFalse(finish.matchesData(new CompoundTag()));
        finish.updateData(restored);

        assertFalse(frame.matchesData(restored.getCompound("incontrol")));
        assertFalse(finish.matchesData(restored.getCompound("incontrol")));
        assertTrue(restored.getCompound("incontrol").getBoolean("repaired"));
        assertEquals("untouched", restored.getString("other_mod"));
    }
}
