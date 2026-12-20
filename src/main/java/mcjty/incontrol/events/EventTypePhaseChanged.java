package mcjty.incontrol.events;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import javax.annotation.Nullable;

public class EventTypePhaseChanged implements EventType {

    private String phase;
    @Nullable
    private Boolean active;

    @Override
    public Type type() {
        return Type.PHASE_CHANGED;
    }

    @Override
    public boolean parse(JsonObject object) {
        JsonElement name = object == null ? null : object.get("phase");
        if (name == null || !name.isJsonPrimitive() || !name.getAsJsonPrimitive().isString() || name.getAsString().isBlank()) {
            throw new IllegalArgumentException("phase_changed requires a non-empty string in parameters.phase");
        }
        for (String key : object.keySet()) {
            if (!key.equals("phase") && !key.equals("active")) {
                throw new IllegalArgumentException("Unknown phase_changed parameter '" + key + "'");
            }
        }
        JsonElement state = object.get("active");
        if (state != null && (!state.isJsonPrimitive() || !state.getAsJsonPrimitive().isBoolean())) {
            throw new IllegalArgumentException("phase_changed requires true or false for parameters.active");
        }
        phase = name.getAsString();
        active = state == null ? null : state.getAsBoolean();
        return true;
    }

    public boolean matches(String name, boolean nowActive) {
        return phase.equals(name) && (active == null || active == nowActive);
    }
}
