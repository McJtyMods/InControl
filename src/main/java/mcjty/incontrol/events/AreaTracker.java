package mcjty.incontrol.events;

import mcjty.incontrol.areas.Area;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

class AreaTracker {

    record Position(ResourceKey<Level> dimension, BlockPos pos) {

        boolean inside(Area area) {
            return dimension == area.dimension() && area.isInArea(pos.getX(), pos.getY(), pos.getZ());
        }
    }

    record Crossing(Area area, UUID player, BlockPos pos, int before, int after) {

        EventType.Type type() {
            return after > before ? EventType.Type.AREA_ENTERED : EventType.Type.AREA_LEFT;
        }
    }

    private final Map<Area, Integer> counts = new LinkedHashMap<>();
    private Map<UUID, Position> previous = Map.of();
    private boolean initialized;

    void watch(Area area) {
        counts.putIfAbsent(area, 0);
    }

    boolean isEmpty() {
        return counts.isEmpty();
    }

    void clear() {
        counts.clear();
        previous = Map.of();
        initialized = false;
    }

    List<Crossing> update(Map<UUID, Position> current) {
        if (initialized && previous.equals(current)) {
            return List.of();
        }
        // Count arrivals first so two players swapping places never briefly empty the area.
        List<Crossing> entered = crossings(current, previous, 1);
        List<Crossing> left = crossings(previous, current, -1);
        previous = current;
        if (!initialized) {
            initialized = true;
            return List.of();
        }
        // Run departures before arrivals, including when a player changes dimensions.
        left.addAll(entered);
        return left;
    }

    private List<Crossing> crossings(Map<UUID, Position> inside, Map<UUID, Position> outside, int delta) {
        List<Crossing> changes = new ArrayList<>();
        for (var player : inside.entrySet()) {
            Position pos = player.getValue();
            Position other = outside.get(player.getKey());
            if (pos.equals(other)) {
                continue;
            }
            for (var entry : counts.entrySet()) {
                Area area = entry.getKey();
                if (pos.inside(area) && (other == null || !other.inside(area))) {
                    int before = entry.getValue();
                    entry.setValue(before + delta);
                    changes.add(new Crossing(area, player.getKey(), pos.pos(), before, before + delta));
                }
            }
        }
        return changes;
    }
}
