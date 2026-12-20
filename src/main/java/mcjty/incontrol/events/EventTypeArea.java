package mcjty.incontrol.events;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import mcjty.incontrol.areas.Area;
import mcjty.incontrol.areas.AreaSystem;

import javax.annotation.Nullable;

public class EventTypeArea implements EventType {

    private final Type type;
    private Area area;
    @Nullable
    private Boolean firstOrLast;
    private int playersBefore;
    private int playersAfter;

    public EventTypeArea(Type type) {
        this.type = type;
    }

    @Override
    public Type type() {
        return type;
    }

    public Area getArea() {
        return area;
    }

    @Override
    public boolean parse(JsonObject object) {
        JsonElement name = object == null ? null : object.get("area");
        if (name == null || !name.isJsonPrimitive() || !name.getAsJsonPrimitive().isString() || name.getAsString().isBlank()) {
            throw new IllegalArgumentException("Expected a non-empty area name in parameters.area");
        }
        area = AreaSystem.getArea(name.getAsString());
        if (area == null) {
            throw new IllegalArgumentException("Unknown area '" + name.getAsString() + "' in events.json. Check areas.json");
        }
        String filter = type == Type.AREA_ENTERED ? "first" : "last";
        for (String key : object.keySet()) {
            if (!key.equals("area") && !key.equals(filter) && !key.equals("playersbefore") && !key.equals("playersafter")) {
                throw new IllegalArgumentException("Unknown area event parameter '" + key + "'. Expected 'area', '" + filter
                        + "', 'playersbefore' or 'playersafter'");
            }
        }
        JsonElement value = object.get(filter);
        if (value != null && (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean())) {
            throw new IllegalArgumentException("Expected true or false for parameters." + filter);
        }
        firstOrLast = value == null ? null : value.getAsBoolean();
        playersBefore = count(object, "playersbefore");
        playersAfter = count(object, "playersafter");
        return true;
    }

    private static int count(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null) {
            return -1;
        }
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber() || !value.getAsString().matches("[0-9]+")) {
            throw new IllegalArgumentException("Expected a non-negative integer for parameters." + key);
        }
        return Integer.parseInt(value.getAsString());
    }

    boolean matches(AreaTracker.Crossing crossing) {
        if (crossing.area() != area || crossing.type() != type) {
            return false;
        }
        boolean empty = type == Type.AREA_ENTERED ? crossing.before() == 0 : crossing.after() == 0;
        return (firstOrLast == null || firstOrLast == empty)
                && (playersBefore < 0 || playersBefore == crossing.before())
                && (playersAfter < 0 || playersAfter == crossing.after());
    }
}
