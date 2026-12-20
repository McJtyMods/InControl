package mcjty.incontrol.data;

import mcjty.incontrol.events.EventsSystem;
import mcjty.incontrol.rules.PhaseRule;
import mcjty.incontrol.rules.RulesManager;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;

import javax.annotation.Nonnull;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public class DataStorage extends SavedData {

    private static final String NAME = "InControlData";

    private Boolean isDay = null;
    private int daycounter = 0;
    private final Set<String> phases = new HashSet<>();
    private final Map<String, Integer> numbers = new HashMap<>();

    private int checkCounter = 0;   // We only check every X ticks for efficiency
    private boolean phasesInitialized;

    public DataStorage() {
    }

    public DataStorage(CompoundTag tag) {
        daycounter = tag.getInt("daycounter");
        if (tag.contains("isday")) {
            isDay = tag.getBoolean("isday");
        } else {
            isDay = null;
        }
        ListTag phasesTag = tag.getList("phases", Tag.TAG_STRING);
        for (int i = 0 ; i < phasesTag.size() ; i++) {
            phases.add(phasesTag.getString(i));
        }
        CompoundTag numbersTag = tag.getCompound("numbers");
        for (String key : numbersTag.getAllKeys()) {
            numbers.put(key, numbersTag.getInt(key));
        }
    }

    @Nonnull
    public static DataStorage getData(LevelAccessor world) {
        if (world.isClientSide()) {
            throw new RuntimeException("Don't access this client-side!");
        }
        MinecraftServer server = world.getServer();
        ServerLevel overworld = server.getLevel(Level.OVERWORLD);

        DimensionDataStorage storage = overworld.getDataStorage();
        return storage.computeIfAbsent(new Factory<>(DataStorage::new, (compoundTag, provider) -> new DataStorage(compoundTag), null), NAME);
    }

    public int getDaycounter() {
        return daycounter;
    }

    public void setDaycounter(int daycounter) {
        this.daycounter = daycounter;
        setDirty();
    }

    public void tick(Level world) {
        boolean notifyDayStarted = tickTime(world.getDayTime()) && EventsSystem.hasDayStartedRules();

        // A dawn rule may depend on an automatic phase for the new day.
        if (--checkCounter <= 0 || notifyDayStarted) {
            checkCounter = 10;
            tickPhases(world);
        }
        if (notifyDayStarted && world instanceof ServerLevel level) {
            EventsSystem.onDayStarted(level, daycounter);
        }
    }

    boolean tickTime(long dayTime) {
        long time = dayTime % 24000;
        boolean day = time >= 0 && time < 12000;
        if (isDay != null && isDay == day) {
            return false;
        }
        boolean started = isDay != null && day;
        isDay = day;
        if (started) {
            daycounter++;
        }
        setDirty();
        return started;
    }

    public Map<String, Integer> getNumbers() {
        return numbers;
    }

    public void setNumber(String name, int value) {
        numbers.put(name, value);
        setDirty();
    }

    public int getNumber(String name) {
        return numbers.getOrDefault(name, 0);
    }

    public Set<String> getPhases() {
        return phases;
    }

    public void setPhase(String phase, boolean value) {
        updatePhase(phase, value, true);
    }

    public void togglePhase(String phase) {
        setPhase(phase, !phases.contains(phase));
    }

    private void updatePhase(String phase, boolean active, boolean notify) {
        boolean changed = active ? phases.add(phase) : phases.remove(phase);
        if (changed) {
            RulesManager.onPhaseChange();
            setDirty();
            if (notify) {
                EventsSystem.onPhaseChanged(phase, active);
            }
        }
    }

    private void tickPhases(Level world) {
        // The last rule for a name wins. Intermediate results are not transitions.
        Map<String, Boolean> results = new LinkedHashMap<>();
        for (PhaseRule rule : RulesManager.phaseRules) {
            results.put(rule.getName(), rule.match(world));
        }
        // Establish the initial state silently, even when it differs from the save.
        results.forEach((phase, active) -> updatePhase(phase, active, phasesInitialized));
        phasesInitialized = true;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.putInt("daycounter", daycounter);
        if (isDay != null) {
            tag.putBoolean("isday", isDay);
        }
        ListTag phasesTag = new ListTag();
        for (String phase : phases) {
            phasesTag.add(StringTag.valueOf(phase));
        }
        tag.put("phases", phasesTag);
        CompoundTag numbersTag = new CompoundTag();
        for (Map.Entry<String, Integer> entry : numbers.entrySet()) {
            numbersTag.putInt(entry.getKey(), entry.getValue());
        }
        tag.put("numbers", numbersTag);
        return tag;
    }
}
