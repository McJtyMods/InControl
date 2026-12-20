package mcjty.incontrol.data;

import com.google.gson.JsonParser;
import mcjty.incontrol.events.EventType;
import mcjty.incontrol.events.EventTypeDayStarted;
import mcjty.incontrol.events.EventsRule;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DayStartedTest {

    @Test
    void onlyAnObservedNightToDayTransitionStartsADay() {
        DataStorage data = new DataStorage();
        assertFalse(data.tickTime(0));
        assertFalse(data.tickTime(11999));
        assertFalse(data.tickTime(12000));
        assertFalse(data.tickTime(23999));
        assertEquals(0, data.getDaycounter());
        assertTrue(data.tickTime(24000));
        assertFalse(data.tickTime(24000));
        assertFalse(data.tickTime(24001));
        assertEquals(1, data.getDaycounter());
    }

    @Test
    void sleepAndTimeCommandsFollowTheCounterWithoutReplayingSkippedDays() {
        DataStorage data = new DataStorage();
        assertFalse(data.tickTime(14000));
        assertTrue(data.tickTime(24001));
        assertFalse(data.tickTime(96001));
        data.setDaycounter(6);
        assertFalse(data.tickTime(1000));
        assertEquals(6, data.getDaycounter());
        assertFalse(data.tickTime(13000));
        assertTrue(data.tickTime(1000));
        assertEquals(7, data.getDaycounter());
    }

    @Test
    void savingAtNightPreservesTheNextDawnAndSavingInDaylightDoesNotRepeatIt() {
        DataStorage data = new DataStorage();
        data.tickTime(23000);
        DataStorage night = new DataStorage(data.save(new CompoundTag(), null));
        assertTrue(night.tickTime(24000));
        DataStorage morning = new DataStorage(night.save(new CompoundTag(), null));
        assertFalse(morning.tickTime(24001));
        assertEquals(1, morning.getDaycounter());
    }

    @Test
    void dayFiltersAreOptionalAndUseTheNewCounterValue() {
        assertTrue(trigger(null).matches(1));
        assertTrue(trigger("{}").matches(24));
        var weekly = trigger("{\"daycount\":7,\"mindaycount\":14,\"maxdaycount\":28}");
        assertFalse(weekly.matches(7));
        assertTrue(weekly.matches(14));
        assertFalse(weekly.matches(15));
        assertTrue(weekly.matches(21));
        assertFalse(weekly.matches(28));
        var once = trigger("{\"daycount\":\"eq(7)\"}");
        assertTrue(once.matches(7));
        assertFalse(once.matches(14));
        var cycle = trigger("{\"daycount\":\"repeat(7,1,2)\"}");
        assertTrue(cycle.matches(8));
        assertFalse(cycle.matches(10));
    }

    @Test
    void invalidSchedulesAreRejectedWhenLoadingRules() {
        assertThrows(IllegalArgumentException.class, () -> trigger("{\"daycount\":0}"));
        assertThrows(IllegalArgumentException.class, () -> trigger("{\"daycount\":-1}"));
        assertThrows(IllegalArgumentException.class, () -> trigger("{\"daycount\":2.5}"));
        assertThrows(IllegalArgumentException.class, () -> trigger("{\"daycount\":\"repeat(0,0,1)\"}"));
        assertThrows(IllegalArgumentException.class, () -> trigger("{\"mindaycount\":true}"));
        assertThrows(IllegalArgumentException.class, () -> trigger("{\"mindaycount\":7,\"maxdaycount\":7}"));
        assertThrows(IllegalArgumentException.class, () -> trigger("{\"daycont\":7}"));
    }

    private static EventTypeDayStarted trigger(String parameters) {
        var json = JsonParser.parseString("""
                {"on":"day_started","number":{"name":"dawns","value":"+1"}}
                """).getAsJsonObject();
        if (parameters != null) {
            json.add("parameters", JsonParser.parseString(parameters));
        }
        EventsRule.Builder builder = EventsRule.create();
        EventsRule.parse(json, builder);
        EventType type = builder.build().getEventType();
        assertEquals(EventType.Type.DAY_STARTED, type.type());
        return assertInstanceOf(EventTypeDayStarted.class, type);
    }
}
