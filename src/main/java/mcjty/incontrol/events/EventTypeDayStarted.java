package mcjty.incontrol.events;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import mcjty.incontrol.tools.varia.Tools;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.function.Predicate;

public class EventTypeDayStarted implements EventType {

    private Predicate<Integer> dayCount = day -> true;
    private int minDayCount = Integer.MIN_VALUE;
    @Nullable
    private Integer maxDayCount;

    @Override
    public Type type() {
        return Type.DAY_STARTED;
    }

    @Override
    public boolean parse(JsonObject object) {
        if (object == null) {
            return true;
        }
        for (String key : object.keySet()) {
            JsonElement value = object.get(key);
            switch (key) {
                case "daycount" -> dayCount = parseDayCount(value);
                case "mindaycount" -> minDayCount = integer(key, value);
                case "maxdaycount" -> maxDayCount = integer(key, value);
                default -> throw new IllegalArgumentException("Unknown day_started parameter '" + key + "'");
            }
        }
        if (maxDayCount != null && minDayCount >= maxDayCount) {
            throw new IllegalArgumentException("mindaycount must be less than maxdaycount");
        }
        return true;
    }

    private static int integer(String key, JsonElement value) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber() || !value.getAsString().matches("-?[0-9]+")) {
            throw new IllegalArgumentException("Expected an integer for parameters." + key);
        }
        return Integer.parseInt(value.getAsString());
    }

    private static Predicate<Integer> parseDayCount(JsonElement value) {
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            String expression = value.getAsString().trim().toLowerCase(Locale.ROOT);
            // Validate the cycle now. The shared expression parser only divides when the rule fires.
            if (expression.startsWith("repeat(")) {
                if (!expression.matches("repeat\\([1-9]\\d*,-?\\d+,-?\\d+\\)")) {
                    throw new IllegalArgumentException("Expected repeat(cycle,min,max) with a positive cycle for parameters.daycount");
                }
            } else if (!expression.matches("[a-z]+\\(\\s*-?\\d+\\s*(,-?\\d+)?\\)")) {
                throw new IllegalArgumentException("Invalid daycount expression '" + expression + "'");
            }
            Predicate<Integer> predicate = Tools.parseExpression(expression);
            if (predicate == null) {
                throw new IllegalArgumentException("Unknown daycount expression '" + expression + "'");
            }
            return predicate;
        }
        int interval = integer("daycount", value);
        if (interval <= 0) {
            throw new IllegalArgumentException("Expected a positive interval for parameters.daycount");
        }
        return day -> day % interval == 0;
    }

    public boolean matches(int day) {
        return day >= minDayCount && (maxDayCount == null || day < maxDayCount) && dayCount.test(day);
    }
}
