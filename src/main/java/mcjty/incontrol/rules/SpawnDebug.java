package mcjty.incontrol.rules;

import com.google.common.collect.MapMaker;
import mcjty.incontrol.events.EventsSystem;
import mcjty.incontrol.platform.MobState;
import mcjty.incontrol.platform.RuleEvents.EntityJoinLevelEvent;
import mcjty.incontrol.platform.RuleEvents.FinalizeSpawnEvent;
import mcjty.incontrol.platform.RuleEvents.MobSpawnEvent;
import mcjty.incontrol.spawner.SpawnerSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Server-side spawn history for one debug session. */
public final class SpawnDebug {

    private static volatile SpawnDebug current;

    // A mob can fail vanilla checks or be cancelled by another mod before joining.
    private final Map<Entity, History> pending = new MapMaker().weakKeys().makeMap();
    private final Map<UUID, History> histories = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, LastFailures> lastFailures = new ConcurrentHashMap<>();

    private SpawnDebug() {
    }

    @Nullable
    public static SpawnDebug current() {
        return current;
    }

    public static void setEnabled(boolean enabled) {
        current = enabled ? new SpawnDebug() : null;
    }

    // World generation can record denials concurrently with the server thread.
    // Both lookups share the same history, detached from the live mob maps.
    static final class LastFailures {

        private final Map<Integer, History> byRule = new HashMap<>();
        private History latest;

        synchronized void record(int rule, History history) {
            byRule.put(rule, history);
            latest = history;
        }

        @Nullable
        synchronized History get(@Nullable Integer rule) {
            return rule == null ? latest : byRule.get(rule);
        }
    }

    static final class History {

        SpawnTrace position;
        SpawnTrace finalizeSpawn;
        SpawnTrace join;
        SpawnTrace rejoin;
        boolean loadedFromDisk;

        @Nullable
        private SpawnTrace firstSpawnStage() {
            if (position != null) {
                return position;
            }
            return finalizeSpawn != null ? finalizeSpawn : join;
        }

        List<String> report(String mobId) {
            List<String> lines = new ArrayList<>();
            SpawnTrace spawn = firstSpawnStage();
            if (spawn == null && rejoin != null && rejoin.deniedBy() != 0) {
                lines.add(mobId + " " + rejoin.context());
            } else if (spawn == null) {
                lines.add(mobId + " (original spawn unknown)");
            } else {
                lines.add(mobId + " " + spawn.context());
                describe(lines, "position", position);
                if (position != null && position.deniedBy() != 0) {
                    return lines;
                }
                describe(lines, "finalize", finalizeSpawn);
                if (finalizeSpawn != null && finalizeSpawn.deniedBy() != 0) {
                    return lines;
                }
                describe(lines, "onjoin", join);
            }
            if (rejoin != null) {
                rejoin.describe(lines, loadedFromDisk ? "onjoin (loaded from disk)" : "onjoin (rejoin)");
            }
            return lines;
        }

        private static void describe(List<String> lines, String stage, @Nullable SpawnTrace trace) {
            if (trace == null) {
                lines.add("  " + stage + " - no event recorded");
            } else {
                trace.describe(lines, stage);
            }
        }
    }

    public SpawnTrace begin(MobSpawnEvent event, MobSpawnType type, List<SpawnRule> rules) {
        BlockPos pos = new BlockPos((int) event.getX(), (int) event.getY(), (int) event.getZ());
        return new SpawnTrace(rules, context(pos, type));
    }

    public SpawnTrace begin(EntityJoinLevelEvent event, List<SpawnRule> rules) {
        Entity entity = event.getEntity();
        MobSpawnType type = entity instanceof MobState mob ? mob.incontrol$getSpawnType() : null;
        return new SpawnTrace(rules, context(entity.blockPosition(), type));
    }

    private static String context(BlockPos pos, @Nullable MobSpawnType type) {
        return pos.toShortString()
                + " spawntype=" + (type == null ? "unknown" : type.name().toLowerCase(Locale.ROOT))
                + (SpawnerSystem.busySpawning != null ? " incontrol=true" : "")
                + (EventsSystem.busySpawning != null ? " eventspawn=true" : "");
    }

    public void position(MobSpawnEvent.PositionCheck event, SpawnTrace trace) {
        Entity entity = event.getEntity();
        History history = new History();
        history.position = trace;
        if (event.getResult() == MobSpawnEvent.PositionCheck.Result.FAIL) {
            pending.remove(entity);
            recordDenial(entity, trace, history);
        } else {
            pending.put(entity, history);
        }
    }

    public void finalizeSpawn(FinalizeSpawnEvent event, SpawnTrace trace) {
        Entity entity = event.getEntity();
        History history = pending.computeIfAbsent(entity, mob -> new History());
        history.finalizeSpawn = trace;
        if (event.isSpawnCancelled()) {
            pending.remove(entity);
            recordDenial(entity, trace, history);
            return;
        }
        // World generation serializes the mob before it joins, changing its Java identity.
        if (event.getLevel() instanceof WorldGenRegion) {
            histories.put(entity.getUUID(), history);
            pending.remove(entity);
        }
    }

    public void join(EntityJoinLevelEvent event, boolean firstJoin, SpawnTrace trace) {
        Entity entity = event.getEntity();
        History history = pending.remove(entity);
        if (history == null) {
            history = histories.get(entity.getUUID());
        }
        // A rejected reload or dimension transfer has its own location and checks.
        if (history == null || (event.isCanceled() && (history.join != null || history.rejoin != null))) {
            history = new History();
        }
        if (firstJoin) {
            history.join = trace;
        } else {
            history.rejoin = trace;
            history.loadedFromDisk = event.loadedFromDisk();
        }
        if (event.isCanceled()) {
            histories.remove(entity.getUUID());
            recordDenial(entity, trace, history);
        } else {
            histories.put(entity.getUUID(), history);
        }
    }

    private void recordDenial(Entity entity, SpawnTrace trace, History history) {
        // A different mod may have blocked the attempt without a spawn.json denial.
        if (trace.deniedBy() != 0) {
            ResourceLocation mobId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
            if (mobId != null) {
                lastFailures.computeIfAbsent(mobId, id -> new LastFailures()).record(trace.deniedBy(), history);
            }
        }
    }

    public List<String> lastFailure(ResourceLocation mobId, @Nullable Integer rule) {
        LastFailures failures = lastFailures.get(mobId);
        History history = failures == null ? null : failures.get(rule);
        return history == null ? List.of() : history.report(mobId.toString());
    }

    public void remove(Entity entity) {
        histories.remove(entity.getUUID());
        pending.remove(entity);
    }

    public List<String> report(Entity target) {
        History history = histories.get(target.getUUID());
        if (history == null) {
            return List.of();
        }
        return history.report(String.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(target.getType())));
    }
}
