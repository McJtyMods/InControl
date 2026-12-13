package mcjty.incontrol.spawner;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import mcjty.incontrol.ErrorHandler;
import mcjty.incontrol.InControl;
import mcjty.incontrol.tools.varia.JSonTools;
import org.apache.logging.log4j.Level;

import java.nio.file.Path;

public class SpawnerParser {

    private static String path;

    public static void readRules(String filename) {
        JsonElement element = JSonTools.getRootElement(path, filename, InControl.setup.getLogger());
        if (element == null) {
            return;
        }
        JsonArray rules = element.getAsJsonArray();
        for (int index = 0; index < rules.size(); index++) {
            SpawnerRule.Builder builder = SpawnerRule.create().index(index);
            try {
                SpawnerRule.parse(rules.get(index).getAsJsonObject(), builder);
                SpawnerSystem.addRule(builder.build());
            } catch (Exception e) {
                String message = "Error parsing rule " + (index + 1) + " in '" + filename + "'";
                ErrorHandler.error(message + " (" + e.getMessage() + ")");
                InControl.setup.getLogger().log(Level.ERROR, message, e);
            }
        }
    }

    public static void setRulePath(Path path) {
        SpawnerParser.path = path.toString();
    }
}
