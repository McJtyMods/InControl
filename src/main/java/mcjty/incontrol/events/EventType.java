package mcjty.incontrol.events;

import com.google.gson.JsonObject;

public interface EventType {

    Type type();

    boolean parse(JsonObject object);

    enum Type {
        AREA_ENTERED,
        AREA_LEFT,
        MOB_KILLED,
        BLOCK_BROKEN,
        DAY_STARTED,
        PHASE_CHANGED,
        CUSTOM;

        public static EventType.Type getType(String str) {
            return valueOf(str.toUpperCase());
        }
    }
}
