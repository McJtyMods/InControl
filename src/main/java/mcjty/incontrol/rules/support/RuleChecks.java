package mcjty.incontrol.rules.support;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import mcjty.incontrol.data.DataStorage;
import mcjty.incontrol.rules.SpawnTrace;
import mcjty.incontrol.tools.rules.IEventQuery;
import mcjty.incontrol.tools.rules.TestingTools;
import mcjty.incontrol.tools.typed.AttributeMap;
import mcjty.incontrol.tools.typed.Key;
import mcjty.incontrol.tools.varia.Tools;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LightLayer;
import org.apache.commons.lang3.StringUtils;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static mcjty.incontrol.rules.support.RuleKeys.*;

/** Source information for spawn.json, separate from the normal predicate list. */
final class RuleChecks {

    @FunctionalInterface
    interface MeasuredTest {

        boolean test(Object event, IEventQuery query, SpawnTrace trace);
    }

    private record Condition(Key<?> key, JsonElement value, JsonElement offset, @Nullable MeasuredTest measured)
            implements Supplier<String> {

        @Override
        public String get() {
            String setting = key.name() + "=" + value;
            if (offset != null) {
                setting += " blockoffset=" + offset;
            }
            return StringUtils.abbreviate(setting, 120);
        }
    }

    private final List<Condition> conditions = new ArrayList<>();
    private MeasuredTest measured;

    // A keyword can register zero or multiple checks. Associate them in evaluator
    // order, independently of the order of properties in the source JSON.
    static final class Conditions {

        private final AttributeMap attributes;
        private final JsonObject source;
        private final List<?> checks;
        private final RuleChecks diagnostics;

        Conditions(AttributeMap attributes, @Nullable JsonObject source, List<?> checks, @Nullable RuleChecks diagnostics) {
            this.diagnostics = diagnostics;
            this.attributes = attributes;
            this.source = source;
            this.checks = checks;
        }

        private void record(Key<?> key) {
            if (diagnostics != null) {
                while (diagnostics.conditions.size() < checks.size()) {
                    JsonElement offset = key == BLOCK ? source.get(BLOCKOFFSET.name()) : null;
                    diagnostics.conditions.add(new Condition(key, source.get(key.name()), offset, diagnostics.measured));
                }
                diagnostics.measured = null;
            }
        }

        <T> void consume(Key<T> key, Consumer<T> register) {
            attributes.consume(key, register);
            record(key);
        }

        <T> void consumeAsList(Key<T> key, Consumer<List<T>> register) {
            attributes.consumeAsList(key, register);
            record(key);
        }
    }

    void measure(MeasuredTest test) {
        measured = test;
    }

    boolean match(List<BiFunction<Object, IEventQuery, Boolean>> checks, Object event, IEventQuery query, SpawnTrace trace) {
        for (int i = 0; i < checks.size(); i++) {
            Condition condition = conditions.get(i);
            boolean passed = condition.measured() == null
                    ? checks.get(i).apply(event, query)
                    : condition.measured().test(event, query, trace);
            if (!passed) {
                if (condition.measured() == null) {
                    trace.observed(observation(condition.key(), event, query));
                }
                trace.failed(condition);
                return false;
            }
        }
        trace.matched();
        return true;
    }

    // Only read context for the failed check, during the event and before any
    // later rule can act. Random rolls and counts use the measured test instead.
    @Nullable
    private static Object observation(Key<?> key, Object event, IEventQuery query) {
        if (key == HEIGHT || key == MINHEIGHT || key == MAXHEIGHT) {
            return query.getY(event);
        }
        if (key == TIME || key == MINTIME || key == MAXTIME) {
            return query.getWorld(event) instanceof Level level ? level.getOverworldClockTime() % 24000 : "time unavailable";
        }
        if (key == DAYCOUNT || key == MINDAYCOUNT || key == MAXDAYCOUNT) {
            return DataStorage.getData(Tools.getServerWorld(query.getWorld(event))).getDaycounter();
        }
        if (key == BIOME || key == BIOMETAGS) {
            return Tools.getBiomeId(query.getWorld(event).getBiome(query.getPos(event)));
        }
        if (key == DIFFICULTY) {
            return query.getWorld(event).getDifficulty().getSerializedName();
        }
        if (key == MINDIFFICULTY || key == MAXDIFFICULTY) {
            return Tools.getServerWorld(query.getWorld(event)).getCurrentDifficultyAt(query.getPos(event)).getEffectiveDifficulty();
        }
        if (key == MINDIST || key == MAXDIST) {
            Player player = query.getPlayer(event);
            return player == null ? "no nearby player" : Math.sqrt(query.getPos(event).distSqr(player.blockPosition()));
        }
        if (key == MINSPAWNDIST || key == MAXSPAWNDIST) {
            return Math.sqrt(query.getPos(event).distSqr(Tools.getServerWorld(query.getWorld(event)).getRespawnData().pos()));
        }
        if (key == LIGHT || key == MINLIGHT || key == MAXLIGHT || key == MINLIGHT_SKY || key == MAXLIGHT_SKY
                || key == MINLIGHT_FULL || key == MAXLIGHT_FULL) {
            LevelAccessor world = query.getWorld(event);
            BlockPos pos = query.getPos(event);
            if (TestingTools.isChunkInvalid(world, pos)) {
                return "chunk unavailable";
            }
            if (key == MINLIGHT_FULL || key == MAXLIGHT_FULL) {
                return world.getMaxLocalRawBrightness(pos);
            }
            return world.getBrightness(key == MINLIGHT_SKY || key == MAXLIGHT_SKY ? LightLayer.SKY : LightLayer.BLOCK, pos);
        }
        return null;
    }
}
