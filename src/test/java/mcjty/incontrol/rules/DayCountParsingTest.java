package mcjty.incontrol.rules;

import com.google.gson.JsonParser;
import mcjty.incontrol.tools.typed.Attribute;
import mcjty.incontrol.tools.typed.AttributeMap;
import mcjty.incontrol.tools.typed.GenericAttributeMapFactory;
import org.junit.jupiter.api.Test;

import static mcjty.incontrol.rules.support.RuleKeys.*;
import static org.junit.jupiter.api.Assertions.*;

class DayCountParsingTest {

    private static AttributeMap parse(String json) {
        return new GenericAttributeMapFactory()
                .attribute(Attribute.create(DAYCOUNT))
                .attribute(Attribute.create(MINDAYCOUNT))
                .attribute(Attribute.create(MAXDAYCOUNT))
                .attribute(Attribute.create(MAXCOUNT))
                .parse(JsonParser.parseString(json), "spawn.json");
    }

    @Test
    void numericDayCountReachesTheIntegerCheckAlongsideBounds() {
        AttributeMap map = parse("""
                {"daycount":7,"mindaycount":1,"maxdaycount":15}
                """);
        assertEquals(7, map.get(DAYCOUNT));
        assertEquals(1, map.get(MINDAYCOUNT));
        assertEquals(15, map.get(MAXDAYCOUNT));
    }

    @Test
    void stringsRemainExpressionsAndQuotedNumbersAreNotIntervals() {
        for (String value : new String[]{"eq(7)", "repeat(7,0,0)", "7"}) {
            assertEquals(value, parse("{\"daycount\":\"" + value + "\"}").get(DAYCOUNT));
        }
    }

    @Test
    void numericJsonAttributesRetainTheirStringRepresentation() {
        AttributeMap map = parse("{\"maxcount\":7}");
        assertFalse(map.has(DAYCOUNT));
        assertEquals("7", map.get(MAXCOUNT));
    }
}
