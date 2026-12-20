package mcjty.incontrol.events;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import mcjty.incontrol.data.DataStorage;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

record MessageAction(ActionAudience audience, String text, boolean translated, List<String> arguments, boolean actionbar) {

    private static final Pattern VALUE = Pattern.compile("\\{(day|actor|number:([^{}]+))}");

    static MessageAction parse(JsonElement value) {
        ActionOptions options = ActionOptions.parse("message", value, "text", "translate", "with", "to", "actionbar");
        JsonObject fields = options.fields();
        boolean translated = fields.has("translate");
        if (translated == fields.has("text")) {
            throw new IllegalArgumentException("Expected exactly one of message.text or message.translate");
        }
        String text = options.string(translated ? "translate" : "text");
        List<String> arguments = new ArrayList<>();
        if (fields.has("with")) {
            if (!translated || !fields.get("with").isJsonArray()) {
                throw new IllegalArgumentException("message.with requires message.translate and an array of strings");
            }
            for (JsonElement argument : fields.getAsJsonArray("with")) {
                if (!argument.isJsonPrimitive() || !argument.getAsJsonPrimitive().isString()) {
                    throw new IllegalArgumentException("Expected string arguments for message.with");
                }
                arguments.add(argument.getAsString());
            }
        }
        JsonElement bar = fields.get("actionbar");
        if (bar != null && (!bar.isJsonPrimitive() || !bar.getAsJsonPrimitive().isBoolean())) {
            throw new IllegalArgumentException("Expected true or false for message.actionbar");
        }
        ActionAudience audience = fields.has("to") ? ActionAudience.parse(options.string("to")) : ActionAudience.ACTOR;
        return new MessageAction(audience, text, translated, List.copyOf(arguments), bar != null && bar.getAsBoolean());
    }

    private static String expand(String template, DataStorage data, @Nullable Entity actor) {
        return VALUE.matcher(template).replaceAll(match -> {
            String value = switch (match.group(1)) {
                case "day" -> Integer.toString(data.getDaycounter());
                case "actor" -> actor == null ? "" : actor.getName().getString();
                default -> Integer.toString(data.getNumber(match.group(2)));
            };
            return Matcher.quoteReplacement(value);
        });
    }

    Component component(DataStorage data, @Nullable Entity actor) {
        if (translated) {
            Object[] args = arguments.stream().map(arg -> expand(arg, data, actor)).toArray();
            return Component.translatable(text, args);
        }
        return Component.literal(expand(text, data, actor));
    }

    void deliver(ServerLevel level, @Nullable Entity actor) {
        Component message = component(DataStorage.getData(level), actor);
        audience.forEach(level, actor, player -> player.sendSystemMessage(message, actionbar));
    }
}
