package mcjty.incontrol.events;

import com.google.gson.JsonParser;
import mcjty.incontrol.areas.Area;
import mcjty.incontrol.areas.AreaSystem;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static mcjty.incontrol.events.EventType.Type.AREA_ENTERED;
import static mcjty.incontrol.events.EventType.Type.AREA_LEFT;
import static org.junit.jupiter.api.Assertions.*;

class AreaEventTest {

    private static final UUID ALICE = new UUID(0, 1);
    private static final UUID BOB = new UUID(0, 2);

    private final AreaTracker tracker = new AreaTracker();
    private final Area courtyard = area("courtyard", "overworld", 10);
    private final Area shrine = area("shrine", "overworld", 2);
    private final Area portal = area("portal", "the_nether", 2);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void watchCourtyard() {
        tracker.watch(courtyard);
    }

    @Test
    void nestedAreasHaveIndependentInclusiveBoundaries() {
        tracker.watch(shrine);
        tracker.update(Map.of(ALICE, at(courtyard, 11)));
        var entry = tracker.update(Map.of(ALICE, at(courtyard, 10)));
        assertEquals(1, entry.size());
        assertEquals(AREA_ENTERED, entry.get(0).type());
        assertEquals(courtyard, entry.get(0).area());
        assertTrue(tracker.update(Map.of(ALICE, at(courtyard, 10))).isEmpty());
        assertTrue(tracker.update(Map.of(ALICE, at(courtyard, 3))).isEmpty());
        var inner = tracker.update(Map.of(ALICE, at(courtyard, 2)));
        assertEquals(1, inner.size());
        assertEquals(shrine, inner.get(0).area());
        var exits = tracker.update(Map.of(ALICE, at(courtyard, 50)));
        assertEquals(List.of(courtyard, shrine), exits.stream().map(AreaTracker.Crossing::area).toList());
        for (var exit : exits) {
            assertEquals(AREA_LEFT, exit.type());
            assertEquals(new BlockPos(2, 64, 0), exit.pos());
            assertEquals(ALICE, exit.player());
        }
    }

    @Test
    void dimensionTransferUsesSourceThenDestinationEvenAtIdenticalCoordinates() {
        tracker.watch(portal);
        assertTrue(tracker.update(Map.of(ALICE, at(courtyard, 1))).isEmpty());
        var changes = tracker.update(Map.of(ALICE, at(portal, 1)));
        assertEquals(2, changes.size());
        assertEquals(AREA_LEFT, changes.get(0).type());
        assertEquals(courtyard, changes.get(0).area());
        assertEquals(AREA_ENTERED, changes.get(1).type());
        assertEquals(portal, changes.get(1).area());
    }

    @Test
    void firstAndLastUseOccupancyAcrossPlayersAndRules() {
        var first = rule("area_entered", "\"area\":\"courtyard\",\"first\":true");
        var additional = rule("area_entered", "\"area\":\"courtyard\",\"first\":false");
        var any = rule("area_left", "\"area\":\"courtyard\"");
        var last = rule("area_left", "\"area\":\"courtyard\",\"last\":true");
        var pair = rule("area_entered", "\"area\":\"courtyard\",\"playersbefore\":1,\"playersafter\":2");
        tracker.watch(first.getArea());
        tracker.update(Map.of());
        var one = Map.of(ALICE, at(courtyard, 5));
        var two = Map.of(ALICE, at(courtyard, 5), BOB, at(courtyard, 9));
        var start = tracker.update(one).get(0);
        assertTrue(first.matches(start));
        assertFalse(pair.matches(start));
        assertFalse(additional.matches(start));
        assertFalse(any.matches(start));
        var next = tracker.update(two).get(0);
        assertFalse(first.matches(next));
        assertTrue(additional.matches(next));
        assertTrue(pair.matches(next));
        assertEquals(2, next.after());
        var departure = tracker.update(one).get(0);
        assertTrue(any.matches(departure));
        assertFalse(last.matches(departure));
        var end = tracker.update(Map.of()).get(0);
        assertTrue(last.matches(end));
        assertTrue(tracker.update(Map.of()).isEmpty());
    }

    @Test
    void simultaneousReplacementAndReloadDoNotRestartAnEncounter() {
        var one = Map.of(ALICE, at(courtyard, 3));
        var two = Map.of(BOB, at(courtyard, 4));
        tracker.update(one);
        var changes = tracker.update(two);
        assertEquals(2, changes.size());
        assertTrue(changes.stream().allMatch(change -> change.before() > 0 && change.after() > 0));
        tracker.clear();
        assertTrue(tracker.isEmpty());
        tracker.watch(courtyard);
        assertTrue(tracker.update(one).isEmpty());
        assertEquals(0, tracker.update(Map.of()).get(0).after());
    }

    @Test
    void distantPlayersAndZeroRadiiDoNotTriggerCurvedAreas() {
        for (String shape : List.of("sphere", "cylinder")) {
            Area area = area(shape, "overworld", 4, shape);
            assertTrue(area.isInArea(4, 64, 0));
            assertFalse(area.isInArea(50000, 64, 0));
            assertFalse(area.isInArea(0, 64, -50000));
            assertFalse(area(shape, "overworld", 0, shape).isInArea(0, 64, 0));
        }
    }

    @Test
    void rejectsUnknownAreasAndInvalidFilters() {
        assertThrows(IllegalArgumentException.class, () -> rule("area_entered", ""));
        assertThrows(IllegalArgumentException.class, () -> rule("area_left", "\"area\":\"unknown\""));
        assertThrows(IllegalArgumentException.class, () -> rule("area_entered", "\"area\":\"courtyard\",\"last\":true"));
        assertThrows(IllegalArgumentException.class, () -> rule("area_left", "\"area\":\"courtyard\",\"last\":\"false\""));
        assertThrows(IllegalArgumentException.class, () -> rule("area_left", "\"area\":\"courtyard\",\"playersafter\":-1"));
        assertThrows(IllegalArgumentException.class, () -> rule("area_entered", "\"area\":\"courtyard\",\"playersbefore\":1.5"));
    }

    private static EventTypeArea rule(String type, String parameters) {
        EventsRule.Builder builder = EventsRule.create();
        EventsRule.parse(JsonParser.parseString("""
                {"on":"%s","parameters":{%s},"command":["say Crossing"]}
                """.formatted(type, parameters)).getAsJsonObject(), builder);
        return assertInstanceOf(EventTypeArea.class, builder.build().getEventType());
    }

    private static AreaTracker.Position at(Area area, int x) {
        return new AreaTracker.Position(area.dimension(), new BlockPos(x, 64, 0));
    }

    private static Area area(String name, String dimension, int radius) {
        return area(name, dimension, radius, "box");
    }

    private static Area area(String name, String dimension, int radius, String shape) {
        Area.Builder builder = Area.create();
        assertTrue(Area.parse(JsonParser.parseString("""
                {"name":"%s","dimension":"minecraft:%s","type":"%s","x":0,"y":64,"z":0,"dimx":%d,"dimy":2,"dimz":2}
                """.formatted(name, dimension, shape, radius)).getAsJsonObject(), builder));
        Area area = builder.build();
        AreaSystem.addArea(area);
        return area;
    }
}
