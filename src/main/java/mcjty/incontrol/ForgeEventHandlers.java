package mcjty.incontrol;

import mcjty.incontrol.areas.AreaSystem;
import mcjty.incontrol.commands.ModCommands;
import mcjty.incontrol.data.DataStorage;
import mcjty.incontrol.data.Statistics;
import mcjty.incontrol.events.EventsSystem;
import mcjty.incontrol.rules.*;
import mcjty.incontrol.rules.support.ICResult;
import mcjty.incontrol.rules.support.SpawnWhen;
import mcjty.incontrol.rules.support.FirstJoinTracker;
import mcjty.incontrol.spawner.SpawnerSystem;
import mcjty.incontrol.tools.varia.Tools;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.ZombieAttackGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import org.apache.commons.lang3.tuple.Pair;

import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

public class ForgeEventHandlers {

    public static boolean loaded = false;

    @SubscribeEvent
    public void onLevelLoad(LevelEvent.Load event) {
        tryLoadRules();
    }

    private static void tryLoadRules() {
        if (!loaded) {
            loaded = true;
            AreaSystem.reloadRules();
            RulesManager.reloadRules();
            SpawnerSystem.reloadRules();
            EventsSystem.reloadRules();
        }
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppedEvent event) {
        loaded = false;
        SpawnDebug.setEnabled(false);
    }

    @SubscribeEvent
    public void registerCommands(RegisterCommandsEvent event) {
        ModCommands.register(event.getDispatcher());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onEntityJoinWorld(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof LivingEntity)) {
            return;
        }
        if (event.getEntity() instanceof Player) {
            return;
        }
        if (event.getLevel().isClientSide) {
            return;
        }

//        if (event.getEntity() instanceof Mob mob) {
//            if (mob instanceof Cow cow) {
//                cow.targetSelector.addGoal(1, (new HurtByTargetGoal(cow)).setAlertOthers(ZombifiedPiglin.class));
//                cow.targetSelector.addGoal(2, new NearestAttackableTargetGoal(cow, Player.class, true));
//                cow.goalSelector.addGoal(1, new MeleeAttackGoal(cow, (double)1.0F, false));
//            }
//        } else if (event.getEntity() instanceof Sheep sheep) {
//        }


        boolean firstJoin = FirstJoinTracker.beginJoin(event.loadedFromDisk(), event.getEntity().getTags());
        List<SpawnRule> rules = RulesManager.getFilteredRules(event.getLevel(), SpawnWhen.ONJOIN);
        SpawnDebug debug = SpawnDebug.current();
        if (debug != null) {
            SpawnTrace trace = debug.begin(event, rules);
            trace.evaluate(rule -> rule.match(event, firstJoin, trace), rule -> {
                InControl.setup.getLogger().info("Join Rule {}: {} entity: {} y: {}", rule.getRuleNumber(), rule.getResult(),
                        event.getEntity().getName(), event.getEntity().blockPosition().getY());
                applyJoinRule(event, rule);
            });
            debug.join(event, firstJoin, trace);
            return;
        }

        for (SpawnRule rule : rules) {
            if (rule.match(event, firstJoin)) {
                applyJoinRule(event, rule);
                if (!rule.isDoContinue()) {
                    return;
                }
            }
        }
    }

    private static void applyJoinRule(EntityJoinLevelEvent event, SpawnRule rule) {
        switch (rule.getResult()) {
            case ALLOW:
            case DEFAULT:
                Statistics.addSpawnStat(rule.getIndex(), false);
                rule.action(event);
                break;
            case DENY:
                Statistics.addSpawnStat(rule.getIndex(), true);
                event.setCanceled(true);
                break;
            case DENY_WITH_ACTIONS:
                Statistics.addSpawnStat(rule.getIndex(), true);
                rule.action(event);
                event.setCanceled(true);
                break;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onEntityJoinWorldLast(EntityJoinLevelEvent event) {
        // We register spawns in a high priority event so that we take things that other mods
        // do into account
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity) {
            if (!(event.getEntity() instanceof Player)) {
                InControl.setup.cache.addMob(event.getLevel(), event.getEntity());
            }
        }
    }

    @SubscribeEvent
    public void onEntityLeavesWorld(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof Player) {
            return;
        }
        if (event.getLevel().isClientSide) {
            return;
        }
        SpawnDebug debug = SpawnDebug.current();
        if (debug != null && event.getEntity().getRemovalReason() != null && event.getEntity().getRemovalReason().shouldDestroy()) {
            debug.remove(event.getEntity());
        }
        InControl.setup.cache.removeMob(event.getLevel(), event.getEntity());
    }

    @SubscribeEvent
    public void onWorldTick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.START && !event.level.isClientSide) {
            // For every world tick we reset the cache
            InControl.setup.cache.performCount(event.level);

            if (!event.level.players().isEmpty()) {
                // If a world has players we do mob spawning in it
                SpawnerSystem.checkRules(event);
            }

            if (event.level.dimension().equals(Level.OVERWORLD)) {
                DataStorage.getData(event.level).tick(event.level);
            }

            EventsSystem.onLevelTick(event);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onEntitySpawnEvent(MobSpawnEvent.FinalizeSpawn event) {
        List<SpawnRule> rules = RulesManager.getFilteredRules(event.getEntity().getCommandSenderWorld(), SpawnWhen.FINALIZE);
        SpawnDebug debug = SpawnDebug.current();
        if (debug != null) {
            SpawnTrace trace = debug.begin(event, event.getSpawnType(), rules);
            trace.evaluate(rule -> rule.match(event, trace), rule -> {
                logSpawnRule("Finalize", event, rule);
                applyFinalizeRule(event, rule);
            });
            debug.finalizeSpawn(event, trace);
            return;
        }

        for (SpawnRule rule : rules) {
            if (rule.match(event)) {
                applyFinalizeRule(event, rule);
                if (!rule.isDoContinue()) {
                    return;
                }
            }
        }
    }

    private static void logSpawnRule(String stage, MobSpawnEvent event, SpawnRule rule) {
        BlockPos pos = new BlockPos((int) event.getX(), (int) event.getY(), (int) event.getZ());
        InControl.setup.getLogger().info("{} Rule {}: {} entity: {} y: {} biome: {}", stage, rule.getRuleNumber(), rule.getResult(),
                event.getEntity().getName(), event.getY(), Tools.getBiomeId(event.getLevel().getBiome(pos)));
    }

    private static void applyFinalizeRule(MobSpawnEvent.FinalizeSpawn event, SpawnRule rule) {
        switch (rule.getResult()) {
            case ALLOW:
                // We perform the actions but don't allow the default finalize to occur
                rule.action(event);
                event.setCanceled(true);
                break;
            case DEFAULT:
                // We perform the actions and also allow the default finalize to occur
                rule.action(event);
                break;
            case DENY:
                // We cancel the event and also the spawn
                event.setCanceled(true);
                event.setSpawnCancelled(true);
                break;
            case DENY_WITH_ACTIONS:
                // We cancel the event and also the spawn but allow actions
                rule.action(event);
                event.setCanceled(true);
                event.setSpawnCancelled(true);
                break;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPositionCheck(MobSpawnEvent.PositionCheck event) {
        List<SpawnRule> rules = RulesManager.getFilteredRules(event.getEntity().getCommandSenderWorld(), SpawnWhen.POSITION);
        SpawnDebug debug = SpawnDebug.current();
        if (debug != null) {
            SpawnTrace trace = debug.begin(event, event.getSpawnType(), rules);
            trace.evaluate(rule -> rule.match(event, trace), rule -> {
                logSpawnRule("Position", event, rule);
                applyPositionRule(event, rule);
            });
            debug.position(event, trace);
            return;
        }

        for (SpawnRule rule : rules) {
            if (rule.match(event)) {
                applyPositionRule(event, rule);
                if (!rule.isDoContinue()) {
                    return;
                }
            }
        }
    }

    private static void applyPositionRule(MobSpawnEvent.PositionCheck event, SpawnRule rule) {
        switch (rule.getResult()) {
            case ALLOW:
                event.setResult(Event.Result.ALLOW);
                Statistics.addSpawnStat(rule.getIndex(), false);
                rule.action(event);
                break;
            case DEFAULT:
                event.setResult(Event.Result.DEFAULT);
                Statistics.addSpawnStat(rule.getIndex(), false);
                rule.action(event);
                break;
            case DENY:
                event.setResult(Event.Result.DENY);
                Statistics.addSpawnStat(rule.getIndex(), true);
                break;
            case DENY_WITH_ACTIONS:
                event.setResult(Event.Result.DENY);
                Statistics.addSpawnStat(rule.getIndex(), true);
                rule.action(event);
                break;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onCheckDespawn(MobSpawnEvent.AllowDespawn event) {
        for (SpawnRule rule : RulesManager.getFilteredRules(event.getEntity().getCommandSenderWorld(), SpawnWhen.DESPAWN)) {
            if (rule.match(event)) {
                ICResult result = rule.getResult();
                if (SpawnDebug.current() != null) {
                    logSpawnRule("Despawn", event, rule);
                }
                switch (result) {
                    case ALLOW:
                        event.setResult(Event.Result.ALLOW);
                        rule.action(event);
                        break;
                    case DEFAULT:
                        event.setResult(Event.Result.DEFAULT);
                        rule.action(event);
                        break;
                    case DENY:
                        event.setResult(Event.Result.DENY);
                        break;
                    case DENY_WITH_ACTIONS:
                        event.setResult(Event.Result.DENY);
                        rule.action(event);
                        break;
                }

                if (!rule.isDoContinue()) {
                    return;
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onSummonAidEvent(ZombieEvent.SummonAidEvent event) {
        for (SummonAidRule rule : RulesManager.getFilteredSummonAidRules(event.getLevel())) {
            if (rule.match(event)) {
                Event.Result result = rule.getResult();
                if (SpawnDebug.current() != null) {
                    Holder<Biome> biome = event.getLevel().getBiome(new BlockPos((int) event.getX(), (int) event.getY(), (int) event.getZ()));
                    String biomeId = Tools.getBiomeId(biome);
                    InControl.setup.getLogger().log(org.apache.logging.log4j.Level.INFO, "SummonAid " + rule.getRuleNumber() + ": " + result
                            + " entity: " + event.getEntity().getName()
                            + " y: " + event.getY()
                            + " biome: " + biomeId);
                }
                event.setResult(result);
                if (result != Event.Result.DENY) {
                    rule.action(event);
                }
                return;
            }
        }

    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingExperienceDrop(LivingExperienceDropEvent event) {
        for (ExperienceRule rule : RulesManager.getFilteredExperienceRuiles(event.getEntity().level())) {
            if (rule.match(event)) {
                Event.Result result = rule.getResult();
                if (SpawnDebug.current() != null) {
                    InControl.setup.getLogger().log(org.apache.logging.log4j.Level.INFO, "Experience Rule " + rule.getRuleNumber() + ": " + result
                            + " entity: " + event.getEntity().getName()
                            + " y: " + event.getEntity().blockPosition().getY());
                }
                if (result != Event.Result.DENY) {
                    int newxp = rule.modifyXp(event.getDroppedExperience());
                    event.setDroppedExperience(newxp);
                } else {
                    event.setCanceled(true);
                }
                return;
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDrops(LivingDropsEvent event) {
        Level world = event.getEntity().getCommandSenderWorld();
        for (LootRule rule : RulesManager.getFilteredLootRules(world)) {
            if (rule.match(event)) {
                if (SpawnDebug.current() != null) {
                    InControl.setup.getLogger().log(org.apache.logging.log4j.Level.INFO, "Loot " + rule.getRuleNumber() + ": "
                            + " entity: " + event.getEntity().getName());
                }

                if (rule.isRemoveAll()) {
                    event.getDrops().clear();
                } else {
                    List<ItemEntity> toRemove = null;
                    for (Predicate<ItemStack> stackTest : rule.getToRemoveItems()) {
                        Collection<ItemEntity> drops = event.getDrops();
                        for (ItemEntity drop : drops) {
                            ItemStack stack = drop.getItem();
                            if (stackTest.test(stack)) {
                                if (toRemove == null) {
                                    toRemove = new ArrayList<>();
                                };
                                toRemove.add(drop);
                            }
                        }
                    }
                    if (toRemove != null) {
                        Collection<ItemEntity> drops = event.getDrops();
                        for (ItemEntity entity : toRemove) {
                            drops.remove(entity);
                        }

                    }
                }

                for (Pair<ItemStack, Function<Integer, Integer>> pair : rule.getToAddItems()) {
                    ItemStack item = pair.getLeft();
                    int fortune = event.getLootingLevel();
                    int amount = pair.getValue().apply(fortune);
                    BlockPos pos = event.getEntity().blockPosition();
                    while (amount > item.getMaxStackSize()) {
                        ItemStack copy = item.copy();
                        copy.setCount(item.getMaxStackSize());
                        amount -= item.getMaxStackSize();
                        event.getDrops().add(new ItemEntity(world, pos.getX(), pos.getY(), pos.getZ(),
                                copy));
                    }
                    if (amount > 0) {
                        ItemStack copy = item.copy();
                        copy.setCount(amount);
                        event.getDrops().add(new ItemEntity(world, pos.getX(), pos.getY(), pos.getZ(),
                                copy));
                    }
                }
            }
        }
    }

    public static Map<Integer, Integer> tickCounters = new HashMap<>();

    @SubscribeEvent
    public void onRightClickEvent(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide) {
            return;
        }
        for (RightClickRule rule : RulesManager.getFilteredRightClickRules(event.getLevel())) {
            if (rule.match(event)) {
                Event.Result result = rule.getResult();
                if (SpawnDebug.current() != null) {
                    Holder<Biome> biome = event.getLevel().getBiome(event.getPos());
                    String biomeId = Tools.getBiomeId(biome);
                    InControl.setup.getLogger().log(org.apache.logging.log4j.Level.INFO, "Rule " + rule.getRuleNumber() + ": "+ result
                            + " entity: " + event.getEntity().getName()
                            + " y: " + event.getPos().getY()
                            + " biome: " + biomeId);
                }
                rule.action(event);
                event.setUseBlock(result);
                if (result == Event.Result.DENY) {
                    event.setCanceled(true);
                }
                return;
            }
        }
    }

    @SubscribeEvent
    public void onLeftClickEvent(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getLevel().isClientSide) {
            return;
        }
        for (LeftClickRule rule : RulesManager.getFilteredLeftClickRules(event.getLevel())) {
            if (rule.match(event)) {
                Event.Result result = rule.getResult();
                if (SpawnDebug.current() != null) {
                    Holder<Biome> biome = event.getLevel().getBiome(event.getPos());
                    String biomeId = Tools.getBiomeId(biome);
                    InControl.setup.getLogger().log(org.apache.logging.log4j.Level.INFO, "Rule " + rule.getRuleNumber() + ": "+ result
                            + " entity: " + event.getEntity().getName()
                            + " y: " + event.getPos().getY()
                            + " biome: " + biomeId);
                }
                rule.action(event);
                event.setUseBlock(result);
                if (result == Event.Result.DENY) {
                    event.setCanceled(true);
                }
                return;
            }
        }
    }


    @SubscribeEvent
    public void onBlockPaceEvent(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        for (PlaceRule rule : RulesManager.getFilteredPlaceRules(event.getLevel())) {
            if (rule.match(event)) {
                Event.Result result = rule.getResult();
                if (SpawnDebug.current() != null) {
                    Holder<Biome> biome = event.getLevel().getBiome(event.getPos());
                    String biomeId = Tools.getBiomeId(biome);
                    InControl.setup.getLogger().log(org.apache.logging.log4j.Level.INFO, "Rule " + rule.getRuleNumber() + ": "+ result
                            + " entity: " + event.getEntity().getName()
                            + " y: " + event.getPos().getY()
                            + " biome: " + biomeId);
                }
                rule.action(event);
                if (result == Event.Result.DENY) {
                    event.setCanceled(true);
                }
                return;
            }
        }
    }

    @SubscribeEvent
    public void onBlockBreakEvent(BlockEvent.BreakEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        for (HarvestRule rule : RulesManager.getFilteredHarvestRules(event.getLevel())) {
            if (rule.match(event)) {
                Event.Result result = rule.getResult();
                if (SpawnDebug.current() != null) {
                    Holder<Biome> biome = event.getLevel().getBiome(event.getPos());
                    String biomeId = Tools.getBiomeId(biome);
                    InControl.setup.getLogger().log(org.apache.logging.log4j.Level.INFO, "Rule " + rule.getRuleNumber() + ": "+ result
                            + " entity: " + event.getPlayer().getName()
                            + " y: " + event.getPos().getY()
                            + " biome: " + biomeId);
                }
                rule.action(event);
                if (result == Event.Result.DENY) {
                    event.setCanceled(true);
                }
                return;
            }
        }

        EventsSystem.onBlockBreak(event);
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (event.side != LogicalSide.SERVER) {
            return;
        }

        int id = event.player.getId();
        if (!tickCounters.containsKey(id)) {
            tickCounters.put(id, 0);
        }
        int tickCounter = tickCounters.get(id) + 1;
        tickCounters.put(id, tickCounter);
        for (EffectRule rule : RulesManager.getFilteredEffectRules(event.player.getCommandSenderWorld())) {
            if (tickCounter % rule.getTimeout() == 0 && rule.match(event)) {
                if (SpawnDebug.current() != null) {
                    InControl.setup.getLogger().log(org.apache.logging.log4j.Level.INFO, "Effect Rule " + rule.getRuleNumber()
                            + " entity: " + event.player.getName()
                            + " y: " + event.player.blockPosition().getY());
                }
                rule.action(event);
                return;
            }
        }
    }

    @SubscribeEvent
    public void onEntityKilled(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide) {
            EventsSystem.onEntityKilled(event);
        }
    }
}
