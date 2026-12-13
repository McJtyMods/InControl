package mcjty.incontrol.spawner;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import mcjty.incontrol.ErrorHandler;
import mcjty.incontrol.InControl;
import mcjty.incontrol.events.SpawnEventAction;
import mcjty.incontrol.mob.DefaultMob;
import mcjty.incontrol.rules.support.RuleKeys;
import mcjty.incontrol.tools.rules.TestingTools;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

import java.text.Normalizer;
import java.util.*;
import java.util.function.Predicate;

import static mcjty.incontrol.rules.support.RuleKeys.NUMBER;
import static mcjty.incontrol.rules.support.RuleKeys.PHASE;

public class SpawnerRule {

    private final int index;
    private final List<DefaultMob> mobs = new ArrayList<>();
    private final List<Float> weights = new ArrayList<>();
    private final List<String> scoreboardTags = new ArrayList<>();
    private final MobCategory mobsFromBiome;

    private final float maxWeight;
    private final float persecond;
    private final int attempts;
    private final int minSpawn;
    private final int maxSpawn;
    private final int groupDistance;
    private final Set<String> phases;
    private final Map<String, Predicate<Integer>> numbers;
    private final SpawnerConditions conditions;

    enum Cmd {
        MOB,
        WEIGHTS,
        MOBSFROMBIOME,
        PHASE,
        NUMBER,
        PERSECOND,
        ATTEMPTS,
        ADDSCOREBOARDTAGS,
        AMOUNT,
        CONDITIONS
    }

    private static final Map<String, Cmd> COMMANDS = new HashMap<>();
    static {
        for (Cmd cmd : Cmd.values()) {
            COMMANDS.put(cmd.name().toLowerCase(), cmd);
        }
    }

    private SpawnerRule(Builder builder) {
        index = builder.index;
        mobs.addAll(builder.mobs);
        weights.addAll(builder.weights);
        scoreboardTags.addAll(builder.scoreboardTags);
        mobsFromBiome = builder.mobsFromBiome;

        phases = builder.phases;
        numbers = builder.numbers;
        persecond = builder.persecond;
        attempts = builder.attempts;
        conditions = builder.conditions;
        minSpawn = builder.minSpawn;
        maxSpawn = builder.maxSpawn;
        groupDistance = builder.groupDistance;
        float w = 0;
        for (Float weight : weights) {
            w += weight;
        }
        if (w <= 0) {
            w = mobs.size();
        }
        maxWeight = w;

    }

    /** Zero-based position in spawner.json before filtering by dimension. */
    public int getIndex() {
        return index;
    }

    public List<DefaultMob> getMobs() {
        return mobs;
    }

    public List<String> getScoreboardTags() {
        return scoreboardTags;
    }

    public List<Float> getWeights() {
        return weights;
    }

    public MobCategory getMobsFromBiome() {
        return mobsFromBiome;
    }

    public float getMaxWeight() {
        return maxWeight;
    }

    public Set<String> getPhases() {
        return phases;
    }

    public Map<String, Predicate<Integer>> getNumbers() {
        return numbers;
    }

    public float getPersecond() {
        return persecond;
    }

    public int getAttempts() {
        return attempts;
    }

    public int getMinSpawn() {
        return minSpawn;
    }

    public int getMaxSpawn() {
        return maxSpawn;
    }

    public int getGroupDistance() {
        return groupDistance;
    }

    public SpawnerConditions getConditions() {
        return conditions;
    }

    public static Builder create() {
        return new Builder();
    }

    public static void parse(JsonObject object, Builder builder) {
        for (String attr : object.keySet()) {
            String normalized = Normalizer.normalize(attr, Normalizer.Form.NFD).trim();
            Cmd cmd = COMMANDS.get(normalized);
            if (cmd == null) {
                // Build a debug string showing code points
                StringBuilder codes = new StringBuilder();
                for (int i = 0; i < attr.length(); i++) {
                    codes.append(String.format(" U+%04X", (int) attr.charAt(i)));
                }
                ErrorHandler.error(
                        "Invalid command '" + attr + "' for spawner rule! " +
                                "Detected characters:" + codes +
                                " (normalized='" + normalized + "')"
                );
                return;
            }

            switch (cmd) {
                case MOB -> {
                    JsonElement mob = object.get("mob");
                    if (mob.isJsonArray()) {
                        for (JsonElement element : mob.getAsJsonArray()) {
                            addMob(builder, element);
                        }
                    } else {
                        addMob(builder, mob);
                    }
                }
                case WEIGHTS -> {
                    JsonElement weights = object.get("weights");
                    if (weights.isJsonArray()) {
                        for (JsonElement element : weights.getAsJsonArray()) {
                            builder.weights(element.getAsFloat());
                        }
                    } else {
                        builder.weights(weights.getAsFloat());
                    }
                }
                case MOBSFROMBIOME -> {
                    if (!builder.mobs.isEmpty()) {
                        InControl.setup.getLogger().error("'mobsfrombiome' cannot be combined with manual mobs!");
                        throw new RuntimeException("'mobsfrombiome' cannot be combined with manual mobs!");
                    }
                    String name = object.get("mobsfrombiome").getAsString().toUpperCase();
                    MobCategory classification = MobCategory.valueOf(name);
                    if (classification == null) {
                        InControl.setup.getLogger().error("Unknown classification " + name + "!");
                        throw new RuntimeException("Unknown classification " + name + "!");
                    }
                    builder.mobsFromBiome(classification);
                }
                case PHASE -> {
                    JsonElement phaseElement = object.get(PHASE.name());
                    if (phaseElement.isJsonArray()) {
                        for (JsonElement element : phaseElement.getAsJsonArray()) {
                            builder.phases(element.getAsString());
                        }
                    } else {
                        builder.phases(phaseElement.getAsString());
                    }
                }
                case NUMBER -> {
                    JsonElement number = object.get(NUMBER.name());
                    if (number.isJsonArray()) {
                        for (JsonElement element : number.getAsJsonArray()) {
                            TestingTools.NumberResult result = TestingTools.parseNumberCheck(element);
                            if (result == null) {
                                return;
                            }
                            builder.number(result.number(), result.test());
                        }
                    } else {
                        TestingTools.NumberResult result = TestingTools.parseNumberCheck(number);
                        if (result == null) {
                            return;
                        }
                        builder.number(result.number(), result.test());
                    }
                }
                case PERSECOND -> {
                    builder.perSecond(object.getAsJsonPrimitive("persecond").getAsFloat());
                }
                case ATTEMPTS -> {
                    builder.attempts(object.getAsJsonPrimitive("attempts").getAsInt());
                }
                case ADDSCOREBOARDTAGS -> {
                    JsonElement tags = object.get("addscoreboardtags");
                    if (tags.isJsonArray()) {
                        for (JsonElement element : tags.getAsJsonArray()) {
                            builder.addScoreboardTags(element.getAsString());
                        }
                    } else {
                        builder.addScoreboardTags(tags.getAsString());
                    }
                }
                case AMOUNT -> {
                    JsonObject amount = object.getAsJsonObject("amount");
                    if (amount.has("minimum")) {
                        builder.minSpawn(amount.getAsJsonPrimitive("minimum").getAsInt());
                    }
                    if (amount.has("maximum")) {
                        builder.maxSpawn(amount.getAsJsonPrimitive("maximum").getAsInt());
                    }
                    if (amount.has("groupdistance")) {
                        builder.groupDistance(amount.getAsJsonPrimitive("groupdistance").getAsInt());
                    }
                }
                case CONDITIONS -> {
                    JsonObject conditions = object.getAsJsonObject("conditions");
                    SpawnerConditions.Builder conditionsBuilder = SpawnerConditions.create();
                    SpawnerConditions.parse(conditions, conditionsBuilder);
                    SpawnerConditions cnd = conditionsBuilder.build();
                    cnd.validate();
                    builder.conditions(cnd);
                }
            }
        }
    }

    private static void addMob(Builder builder, JsonElement element) {
        DefaultMob defaultMob = SpawnEventAction.parseMob(element);
        if (defaultMob == null) {
            InControl.setup.getLogger().error("Error parsing mob in spawner rule!");
            throw new RuntimeException("Error parsing mob in spawner rule!");
        }
        builder.mobs(defaultMob);
    }

    public static class Builder {
        private int index;
        private final List<DefaultMob> mobs = new ArrayList<>();
        private final List<Float> weights = new ArrayList<>();
        private final List<String> scoreboardTags = new ArrayList<>();
        private MobCategory mobsFromBiome = null;

        private final Set<String> phases = new HashSet<>();
        private final Map<String, Predicate<Integer>> numbers = new HashMap<>();
        private float persecond = 1.0f;
        private int attempts = 1;
        private int minSpawn = 1;
        private int maxSpawn = 1;
        private int groupDistance = -1;
        private SpawnerConditions conditions = SpawnerConditions.DEFAULT;

        public Builder index(int index) {
            this.index = index;
            return this;
        }

        public Builder mobs(DefaultMob... mobs) {
            Collections.addAll(this.mobs, mobs);
            return this;
        }

        public Builder addScoreboardTags(String... tags) {
            Collections.addAll(this.scoreboardTags, tags);
            return this;
        }

        public Builder weights(Float... weights) {
            Collections.addAll(this.weights, weights);
            return this;
        }

        public Builder mobsFromBiome(MobCategory mobsFromBiome) {
            this.mobsFromBiome = mobsFromBiome;
            return this;
        }

        public Builder phases(String... phases) {
            Collections.addAll(this.phases, phases);
            return this;
        }

        public Builder number(String name, Predicate<Integer> predicate) {
            numbers.put(name, predicate);
            return this;
        }

        public Builder perSecond(float persecond) {
            this.persecond = persecond;
            return this;
        }

        public Builder attempts(int attempts) {
            this.attempts = attempts;
            return this;
        }

        public Builder minSpawn(int minSpawn) {
            this.minSpawn = minSpawn;
            return this;
        }

        public Builder maxSpawn(int maxSpawn) {
            this.maxSpawn = maxSpawn;
            return this;
        }

        public Builder groupDistance(int groupDistance) {
            this.groupDistance = groupDistance;
            return this;
        }

        public Builder conditions(SpawnerConditions conditions) {
            this.conditions = conditions;
            return this;
        }

        public SpawnerRule build() {
            return new SpawnerRule(this);
        }
    }

}
