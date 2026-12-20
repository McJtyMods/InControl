package mcjty.incontrol.events;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Set;

record ActionOptions(String action, JsonObject fields) {

    static ActionOptions parse(String action, JsonElement value, String shorthand, String... options) {
        JsonObject fields;
        if (value.isJsonObject()) {
            fields = value.getAsJsonObject();
            Set<String> allowed = Set.of(options);
            for (String key : fields.keySet()) {
                if (!shorthand.equals(key) && !allowed.contains(key)) {
                    throw new IllegalArgumentException("Unknown " + action + " option '" + key + "'");
                }
            }
        } else {
            fields = new JsonObject();
            fields.add(shorthand, value);
        }
        return new ActionOptions(action, fields);
    }

    String string(String key) {
        JsonElement value = fields.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString() || value.getAsString().isBlank()) {
            throw new IllegalArgumentException("Expected a non-empty string for " + action + "." + key);
        }
        return value.getAsString();
    }

    float number(String key, float fallback) {
        return fields.has(key) ? number(key, fields.get(key)) : fallback;
    }

    float number(String key, JsonElement value) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber() || !Float.isFinite(value.getAsFloat())) {
            throw new IllegalArgumentException("Expected a finite number for " + action + "." + key);
        }
        return value.getAsFloat();
    }
}
