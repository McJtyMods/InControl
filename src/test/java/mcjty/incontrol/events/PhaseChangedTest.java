package mcjty.incontrol.events;

import com.google.gson.JsonParser;
import mcjty.incontrol.data.DataStorage;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PhaseChangedTest {

    @AfterEach
    void clearEvents() {
        EventsSystem.cleanup();
    }

    @Test
    void filtersByNameAndOptionalNewState() {
        var either = trigger("{\"phase\":\"siege\"}");
        var start = trigger("{\"phase\":\"siege\",\"active\":true}");
        var end = trigger("{\"phase\":\"siege\",\"active\":false}");
        assertTrue(either.matches("siege", true));
        assertTrue(either.matches("siege", false));
        assertFalse(either.matches("other", true));
        assertTrue(start.matches("siege", true));
        assertFalse(start.matches("siege", false));
        assertTrue(end.matches("siege", false));
        assertFalse(end.matches("siege", true));
    }

    @Test
    void invalidFiltersCannotSilentlyMatchBothDirections() {
        assertThrows(IllegalArgumentException.class, () -> trigger("{}"));
        assertThrows(IllegalArgumentException.class, () -> trigger("{\"phase\":\" \"}"));
        assertThrows(IllegalArgumentException.class, () -> trigger("{\"phase\":\"siege\",\"active\":\"false\"}"));
        assertThrows(IllegalArgumentException.class, () -> trigger("{\"phase\":\"siege\",\"actve\":true}"));
    }

    @Test
    void repeatedWritesAndSavingDoNotReplayTransitions() {
        trigger("{\"phase\":\"siege\"}");
        DataStorage data = new DataStorage();
        data.setPhase("siege", false);
        data.setPhase("siege", true);
        data.setPhase("siege", true);
        data.togglePhase("siege");
        data.setPhase("siege", false);
        data.togglePhase("siege");
        List<Boolean> states = new ArrayList<>();
        EventsSystem.dispatchPhaseChanges((name, active) -> states.add(active));
        assertEquals(List.of(true, false, true), states);

        DataStorage restored = new DataStorage(data.save(new CompoundTag(), null));
        assertTrue(restored.getPhases().contains("siege"));
        restored.setPhase("siege", true);
        EventsSystem.dispatchPhaseChanges((name, active) -> fail("Replayed " + name));
    }

    @Test
    void chainedChangesRunAfterAlreadyQueuedChangesAndCleanupDiscardsPendingWork() {
        trigger("{\"phase\":\"first\"}");
        trigger("{\"phase\":\"second\"}");
        DataStorage data = new DataStorage();
        data.setPhase("first", true);
        data.setPhase("second", true);
        List<String> changes = new ArrayList<>();
        EventsSystem.dispatchPhaseChanges((name, active) -> {
            changes.add(name + "=" + active);
            data.setPhase("first", false);
        });
        assertEquals(List.of("first=true", "second=true", "first=false"), changes);
        data.togglePhase("second");
        EventsSystem.cleanup();
        EventsSystem.dispatchPhaseChanges((name, active) -> fail("Stale change for " + name));
    }

    private static EventTypePhaseChanged trigger(String parameters) {
        EventsRule.Builder builder = EventsRule.create();
        EventsRule.parse(JsonParser.parseString("""
                {"on":"phase_changed","parameters":%s,"number":{"name":"changes","value":"+1"}}
                """.formatted(parameters)).getAsJsonObject(), builder);
        EventsRule rule = builder.build();
        EventsSystem.addRule(rule);
        return assertInstanceOf(EventTypePhaseChanged.class, rule.getEventType());
    }
}
