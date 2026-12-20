package mcjty.incontrol.events;

import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import mcjty.incontrol.ErrorHandler;
import mcjty.incontrol.data.DataStorage;
import mcjty.incontrol.mob.DefaultMob;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import static mcjty.incontrol.tools.rules.RuleBase.DEFAULT_NAME;
import static mcjty.incontrol.tools.rules.RuleBase.EMPTY;

public class EventsSystem {

    // All rules
    private static final Map<EventType.Type, List<EventsRule>> rules = new HashMap<>();

    // A map indexed by mob type that contains all rules for that mob type
    private static final Map<Identifier, List<EventsRule>> rulesByMob = new HashMap<>();

    private static final AreaTracker areas = new AreaTracker();

    private record PhaseChange(String phase, boolean active) {}

    private static final int MAX_CHAINED_CHANGES = 256;
    private static final Deque<PhaseChange> phaseChanges = new ArrayDeque<>();

    private static final Random rnd = new Random();

    public static Mob busySpawning = null;

    public static void reloadRules() {
        cleanup();
        EventsParser.readRules("events.json");
    }

    public static void cleanup() {
        areas.clear();
        phaseChanges.clear();
        customEventMap.clear();
        rules.clear();
        rulesByMob.clear();
    }

    public static void addRule(EventsRule rule) {
        rules.computeIfAbsent(rule.getEventType().type(), k -> new ArrayList<>()).add(rule);
        if (rule.getEventType() instanceof EventTypeMobKilled mobKilled) {
            for (Identifier mob : mobKilled.getMobs()) {
                rulesByMob.computeIfAbsent(mob, k -> new ArrayList<>()).add(rule);
            }
        } else if (rule.getEventType() instanceof EventTypeArea area) {
            areas.watch(area.getArea());
        }
    }

    public static void onServerTick(MinecraftServer server) {
        if (areas.isEmpty()) {
            return;
        }
        // Snapshot all dimensions before running commands that can move players.
        Map<UUID, AreaTracker.Position> positions = new LinkedHashMap<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            positions.put(player.getUUID(), new AreaTracker.Position(player.level().dimension(), player.blockPosition()));
        }
        for (AreaTracker.Crossing crossing : areas.update(positions)) {
            ServerLevel level = server.getLevel(crossing.area().dimension());
            if (level == null) {
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(crossing.player());
            for (EventsRule rule : rules.getOrDefault(crossing.type(), List.of())) {
                EventTypeArea type = (EventTypeArea) rule.getEventType();
                if (type.matches(crossing) && checkConditions(rule, level)) {
                    doActions(rule, crossing.pos(), level, player);
                }
            }
        }
    }

    public static void onEntityKilled(LivingDeathEvent event) {
        Entity entity = event.getEntity();
        Identifier key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        List<EventsRule> eventsRules = rulesByMob.get(key);
        if (eventsRules != null) {
            for (EventsRule rule : eventsRules) {
                EventTypeMobKilled eventType = (EventTypeMobKilled) rule.getEventType();
                if (eventType.isPlayerKill() && !(event.getSource().getEntity() instanceof Player)) {
                    continue;
                }
                if (!checkConditions(rule, entity.level())) {
                    continue;
                }
                doActions(rule, entity.blockPosition(), (ServerLevel) entity.level(), event.getSource().getEntity());
            }
        }
    }

    private static void doActions(EventsRule rule, BlockPos pos, ServerLevel level, @Nullable Entity actor) {
        doSpawnAction(rule, pos, level);
        doPhaseAction(rule, level);
        doNumberAction(rule, level);
        MessageAction message = rule.getMessageAction();
        if (message != null) {
            message.deliver(level, actor);
        }
        SoundAction sound = rule.getSoundAction();
        if (sound != null) {
            sound.target().deliver(level, pos, actor, sound::send);
        }
        ParticleAction particle = rule.getParticleAction();
        if (particle != null) {
            particle.target().deliver(level, pos, actor, particle::send);
        }
        doCommandAction(rule, pos, level, actor);
    }

    private static void doCommandAction(EventsRule rule, BlockPos pos, ServerLevel level, @Nullable Entity player) {
        CommandAction action = rule.getCommandAction();
        if (action != null) {
            List<String> commands = action.commands();
            CommandSourceStack stack = new CommandSourceStack(EMPTY, Vec3.atCenterOf(pos), Vec2.ZERO, level, net.minecraft.server.permissions.LevelBasedPermissionSet.GAMEMASTER,
                    DEFAULT_NAME.getString(), DEFAULT_NAME, level.getServer(), player);
            for (String command : commands) {
                level.getServer().getCommands().performPrefixedCommand(stack, command);

            }
        }
    }

    private static void doSpawnAction(EventsRule rule, BlockPos pos, ServerLevel level) {
        SpawnEventAction action = rule.getSpawnAction();
        if (action != null) {
            List<DefaultMob> mobs = action.mobid();
            // Pick a random mob
            DefaultMob mob = mobs.get(rnd.nextInt(mobs.size()));
            // Get a random count
            int count = action.minamount() + rnd.nextInt(action.maxamount() - action.minamount() + 1);
            for (int i = 0; i < count; i++) {
                for (int a = 0; a < action.attempts(); a++) {
                    BlockPos randomPos = getRandomPos(pos, action.mindistance(), action.maxdistance());
                    if (spawn(mob, action, level, randomPos)) {
                        break;
                    }
                }
            }
        }
    }

    private static void doPhaseAction(EventsRule rule, Level level) {
        PhaseAction action = rule.getPhaseAction();
        if (action != null) {
            DataStorage data = DataStorage.getData(level);
            action.phases().forEach(p -> data.setPhase(p, action.set()));
        }
    }

    private static void doNumberAction(EventsRule rule, Level level) {
        NumberAction action = rule.getNumberAction();
        if (action != null) {
            DataStorage data = DataStorage.getData(level);
            int number = data.getNumber(action.name());
            data.setNumber(action.name(), action.perform(number));
        }
    }

    private static boolean checkConditions(EventsRule rule, Level level) {
        EventsConditions conditions = rule.getConditions();
        float random = conditions.getRandom();
        if (random >= 0 && rnd.nextFloat() >= random) {
            return false;
        }
        if (!checkPhases(level, conditions)) return false;
        if (!checkNumbers(level, conditions)) return false;
        if (!conditions.matchesKubeJS(level.getServer())) return false;
        Set<ResourceKey<Level>> dimensions = conditions.getDimensions();
        if (!dimensions.isEmpty() && !dimensions.contains(level.dimension())) {
            return false;
        }
        return true;
    }

    private static boolean checkNumbers(Level level, EventsConditions conditions) {
        if (!conditions.getNumbers().isEmpty()) {
            DataStorage data = DataStorage.getData(level);
            for (Map.Entry<String, Predicate<Integer>> entry : conditions.getNumbers().entrySet()) {
                int number = data.getNumber(entry.getKey());
                if (!entry.getValue().test(number)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean checkPhases(Level level, EventsConditions conditions) {
        if (!conditions.getPhases().isEmpty()) {
            Set<String> phases = DataStorage.getData(level).getPhases();
            if (!phases.containsAll(conditions.getPhases())) {
                return false;
            }
        }
        return true;
    }

    private static BlockPos getRandomPos(BlockPos center, float mindistance, float maxdistance) {
        float distance = mindistance + rnd.nextFloat() * (maxdistance - mindistance);
        double angle = rnd.nextFloat() * Math.PI * 2.0;
        int x = (int) (center.getX() + distance * Math.cos(angle));
        int z = (int) (center.getZ() + distance * Math.sin(angle));
        return new BlockPos(x, center.getY(), z);
    }

    private static boolean spawn(DefaultMob mob, SpawnEventAction action, ServerLevelAccessor world, BlockPos pos) {
        Entity entity = mob.getEntity(world.getLevel());
        if (entity == null) {
            return false;
        }
        Mob mobEntity = (Mob) entity;
        entity.snapTo(pos.getX(), pos.getY(), pos.getZ(), rnd.nextFloat() * 360.0F, 0.0F);
        busySpawning = mobEntity;
        if (canSpawn(world.getLevel(), mobEntity, action) && isNotColliding(world.getLevel(), mobEntity, action)) {
            EventHooks.finalizeMobSpawn(mobEntity, world, world.getCurrentDifficultyAt(pos), EntitySpawnReason.NATURAL, null);
            if (!((Mob) entity).isSpawnCancelled()) {
                world.addFreshEntityWithPassengers(entity);
                busySpawning = null;
                return true;
            }
        }
        busySpawning = null;
        return false;
    }

    private static boolean canSpawn(Level world, Mob mobEntity, SpawnEventAction action) {
        if (action.norestrictions()) {
            return true;
        } else {
            return EventHooks.checkSpawnPosition(mobEntity, (ServerLevelAccessor) world, EntitySpawnReason.NATURAL);
        }
    }

    private static boolean isNotColliding(Level world, Mob mobEntity, SpawnEventAction action) {
//        if (conditions.isInLiquid()) {
//            return world.containsAnyLiquid(mobEntity.getBoundingBox()) && world.isUnobstructed(mobEntity);
//        } else if (conditions.isInWater()) {
//            return containsLiquid(world, mobEntity.getBoundingBox(), FluidTags.WATER);
//        } else if (conditions.isInLava()) {
//            return containsLiquid(world, mobEntity.getBoundingBox(), FluidTags.LAVA);
//        } else {
            return mobEntity.checkSpawnObstruction(world);
//        }
    }


    public static void onBlockBreak(BreakBlockEvent event) {
        List<EventsRule> eventsRules = rules.get(EventType.Type.BLOCK_BROKEN);
        if (eventsRules != null) {
            for (EventsRule rule : eventsRules) {
                EventTypeBlockBroken eventType = (EventTypeBlockBroken) rule.getEventType();
                if (!checkConditions(rule, event.getPlayer().level())) {
                    continue;
                }
                if (eventType.getBlockTest().test(event.getLevel(), event.getPos())) {
                    doActions(rule, event.getPos(), (ServerLevel) event.getLevel(), event.getPlayer());
                }
            }
        }
    }

    public static boolean hasDayStartedRules() {
        return rules.containsKey(EventType.Type.DAY_STARTED);
    }

    public static void onDayStarted(ServerLevel level, int day) {
        for (EventsRule rule : rules.getOrDefault(EventType.Type.DAY_STARTED, List.of())) {
            EventTypeDayStarted type = (EventTypeDayStarted) rule.getEventType();
            if (type.matches(day) && checkConditions(rule, level)) {
                doActions(rule, level.getRespawnData().pos(), level, null);
            }
        }
    }

    public static void onPhaseChanged(String phase, boolean active) {
        if (rules.containsKey(EventType.Type.PHASE_CHANGED)) {
            phaseChanges.addLast(new PhaseChange(phase, active));
        }
    }

    static void dispatchPhaseChanges(BiConsumer<String, Boolean> handler) {
        // Process all original changes. Bound the extra work if actions keep flipping phases.
        int remaining = phaseChanges.size() + MAX_CHAINED_CHANGES;
        while (!phaseChanges.isEmpty()) {
            PhaseChange change = phaseChanges.removeFirst();
            if (remaining-- == 0) {
                phaseChanges.clear();
                ErrorHandler.error("Too many chained phase_changed events at '" + change.phase() + "'. Check events.json for a loop.");
                return;
            }
            handler.accept(change.phase(), change.active());
        }
    }

    private static void handlePhaseChange(ServerLevel level, String phase, boolean active) {
        for (EventsRule rule : rules.get(EventType.Type.PHASE_CHANGED)) {
            EventTypePhaseChanged type = (EventTypePhaseChanged) rule.getEventType();
            if (type.matches(phase, active) && checkConditions(rule, level)) {
                doActions(rule, level.getRespawnData().pos(), level, null);
            }
        }
    }

    private record ScheduledCustomEvent(BlockPos pos, String name) {}

    private static Map<Level, List<ScheduledCustomEvent>> customEventMap = new HashMap<>();

    public static void onLevelTick(LevelTickEvent.Pre event) {
        // Phases belong to the save. Dispatch once, after all automatic phases were evaluated.
        if (event.getLevel().dimension() == Level.OVERWORLD && !phaseChanges.isEmpty()) {
            dispatchPhaseChanges((phase, active) -> handlePhaseChange((ServerLevel) event.getLevel(), phase, active));
        }
        List<ScheduledCustomEvent> events = customEventMap.get(event.getLevel());
        if (events != null && !events.isEmpty()) {
            // Make a copy of events and loop over the copy
            var copy = new ArrayList<>(events);
            events.clear();
            for (ScheduledCustomEvent scheduledCustomEvent : copy) {
                handleCustomEvent((ServerLevel) event.getLevel(), scheduledCustomEvent.pos, scheduledCustomEvent.name);
            }
        }
    }

    public static void onCustomEvent(Level level, BlockPos pos, String name) {
        List<ScheduledCustomEvent> events = customEventMap.computeIfAbsent(level, k -> new ArrayList<>());
        events.add(new ScheduledCustomEvent(pos, name));
    }

    private static void handleCustomEvent(ServerLevel level, BlockPos pos, String name) {
        List<EventsRule> eventsRules = rules.get(EventType.Type.CUSTOM);
        if (eventsRules != null) {
            for (EventsRule rule : eventsRules) {
                EventTypeCustom eventType = (EventTypeCustom) rule.getEventType();
                if (!checkConditions(rule, level)) {
                    continue;
                }
                if (eventType.getName().equals(name)) {
                    doActions(rule, pos, level, null);
                }
            }
        }
    }
}
