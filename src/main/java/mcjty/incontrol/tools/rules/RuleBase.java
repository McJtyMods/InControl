package mcjty.incontrol.tools.rules;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import mcjty.incontrol.ErrorHandler;
import mcjty.incontrol.InControl;
import mcjty.incontrol.ai.AISystem;
import mcjty.incontrol.data.DataStorage;
import mcjty.incontrol.events.EventsSystem;
import mcjty.incontrol.events.NumberAction;
import mcjty.incontrol.setup.Config;
import mcjty.incontrol.tools.typed.AttributeMap;
import mcjty.incontrol.tools.varia.LookAtTools;
import mcjty.incontrol.tools.varia.Tools;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;

import javax.annotation.Nonnull;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

import static mcjty.incontrol.rules.support.RuleKeys.*;

public class RuleBase<T extends RuleBase.EventGetter> {

    protected final List<Consumer<T>> actions = new ArrayList<>();
    private final Set<String> phases;
    private final int index;

    private static final Random rnd = new Random();

    public RuleBase(Set<String> phases, int index) {
        this.phases = phases;
        this.index = index;
    }

    public Set<String> getPhases() {
        return phases;
    }

    public int getIndex() {
        return index;
    }

    /** One-based position in the original JSON array, before filtering by stage or phase. */
    public int getRuleNumber() {
        return getIndex() + 1;
    }

    protected List<Pair<Float, ItemStack>> getItemsWeighted(List<String> itemNames) {
        List<Pair<Float, ItemStack>> items = new ArrayList<>();
        for (String json : itemNames) {
            JsonParser parser = new JsonParser();
            JsonElement element = parser.parse(json);
            if (element.isJsonPrimitive()) {
                String name = element.getAsString();
                Pair<Float, ItemStack> pair = Tools.parseStackWithFactor(name);
                if (pair.getValue().isEmpty()) {
                    ErrorHandler.error("Unknown item '" + name + "'!");
                } else {
                    items.add(pair);
                }
            } else if (element.isJsonObject()) {
                JsonObject obj = element.getAsJsonObject();
                Pair<Float, ItemStack> pair = Tools.parseStackWithFactor(obj);
                if (pair != null) {
                    items.add(pair);
                }
            } else {
                ErrorHandler.error("Item description '" + json + "' is not valid!");
            }
        }
        return items;
    }

    protected ItemStack getRandomItem(List<Pair<Float, ItemStack>> items, float total) {
        float r = rnd.nextFloat() * total;
        for (Pair<Float, ItemStack> pair : items) {
            if (r <= pair.getLeft()) {
                return pair.getRight().copy();
            }
            r -= pair.getLeft();
        }
        return ItemStack.EMPTY;
    }

    protected float getTotal(List<Pair<Float, ItemStack>> items) {
        float total = 0.0f;
        for (Pair<Float, ItemStack> pair : items) {
            total += pair.getLeft();
        }
        return total;
    }

    public interface EventGetter {
        LivingEntity getEntityLiving();

        Player getPlayer();

        LevelAccessor getWorld();

        BlockPos getPosition();
    }

    protected void addActions(AttributeMap map, IModRuleCompatibilityLayer layer) {
        map.consume(ACTION_CUSTOMEVENT, this::addCustomEventAction);
        map.consumeAsList(ACTION_COMMAND, this::addCommandAction);
        map.consume(ACTION_ADDSTAGE, stage -> addAddStage(stage, layer));
        map.consume(ACTION_REMOVESTAGE, stage -> addRemoveStage(stage, layer));

        map.consume(ACTION_HEALTHSET, v -> addAttributeAction("ctrlHealthS" + index, Attributes.MAX_HEALTH, (m, a) -> {
            a.setBaseValue(v);
            m.setHealth(v);
        }));
        map.consume(ACTION_HEALTHMULTIPLY, v -> addAttributeAction("ctrlHealthM" + index, Attributes.MAX_HEALTH, (m, a) -> {
            double newMax = a.getBaseValue() * v;
            a.setBaseValue(newMax);
            m.setHealth((float) newMax);
        }));
        map.consume(ACTION_HEALTHADD, v -> addAttributeAction("ctrlHealthA" + index, Attributes.MAX_HEALTH, (m, a) -> {
            double newMax = a.getBaseValue() + v;
            a.setBaseValue(newMax);
            m.setHealth((float) newMax);
        }));

        map.consume(ACTION_SPEEDSET, v -> addAttributeAction("ctrlSpeedS" + index, Attributes.MOVEMENT_SPEED, (m, a) -> a.setBaseValue(v)));
        map.consume(ACTION_SPEEDMULTIPLY, v -> addAttributeAction("ctrlSpeedM" + index, Attributes.MOVEMENT_SPEED, (m, a) -> a.setBaseValue(a.getBaseValue() * v)));
        map.consume(ACTION_SPEEDADD, v -> addAttributeAction("ctrlSpeedA" + index, Attributes.MOVEMENT_SPEED, (m, a) -> a.setBaseValue(a.getBaseValue() + v)));

        map.consume(ACTION_DAMAGESET, v -> addAttributeAction("ctrlDamageS" + index, Attributes.ATTACK_DAMAGE, (m, a) -> a.setBaseValue(v)));
        map.consume(ACTION_DAMAGEMULTIPLY, v -> addAttributeAction("ctrlDamageM" + index, Attributes.ATTACK_DAMAGE, (m, a) -> a.setBaseValue(a.getBaseValue() * v)));
        map.consume(ACTION_DAMAGEADD, v -> addAttributeAction("ctrlDamageA" + index, Attributes.ATTACK_DAMAGE, (m, a) -> a.setBaseValue(a.getBaseValue() + v)));

        map.consume(ACTION_ARMORSET, v -> addAttributeAction("ctrlArmorS" + index, Attributes.ARMOR, (m, a) -> a.setBaseValue(v)));
        map.consume(ACTION_ARMORMULTIPLY, v -> addAttributeAction("ctrlArmorM" + index, Attributes.ARMOR, (m, a) -> a.setBaseValue(a.getBaseValue() * v)));
        map.consume(ACTION_ARMORADD, v -> addAttributeAction("ctrlArmorA" + index, Attributes.ARMOR, (m, a) -> a.setBaseValue(a.getBaseValue() + v)));

        map.consume(ACTION_ARMORTOUGHNESSSET, v -> addAttributeAction("ctrlArmorToS" + index, Attributes.ARMOR_TOUGHNESS, (m, a) -> a.setBaseValue(v)));
        map.consume(ACTION_ARMORTOUGHNESSMULTIPLY, v -> addAttributeAction("ctrlArmorToM" + index, Attributes.ARMOR_TOUGHNESS, (m, a) -> a.setBaseValue(a.getBaseValue() * v)));
        map.consume(ACTION_ARMORTOUGHNESSADD, v -> addAttributeAction("ctrlArmorToA" + index, Attributes.ARMOR_TOUGHNESS, (m, a) -> a.setBaseValue(a.getBaseValue() + v)));

        map.consume(ACTION_ATTACKSPEEDSET, v -> addAttributeAction("ctrlAttackSpS" + index, Attributes.ATTACK_SPEED, (m, a) -> a.setBaseValue(v)));
        map.consume(ACTION_ATTACKSPEEDMULTIPLY, v -> addAttributeAction("ctrlAttackSpM" + index, Attributes.ATTACK_SPEED, (m, a) -> a.setBaseValue(a.getBaseValue() * v)));
        map.consume(ACTION_ATTACKSPEEDADD, v -> addAttributeAction("ctrlAttackSpA" + index, Attributes.ATTACK_SPEED, (m, a) -> a.setBaseValue(a.getBaseValue() + v)));

        map.consume(ACTION_FOLLOWRANGESET, v -> addAttributeAction("ctrlFollowS" + index, Attributes.FOLLOW_RANGE, (m, a) -> a.setBaseValue(v)));
        map.consume(ACTION_FOLLOWRANGEMULTIPLY, v -> addAttributeAction("ctrlFollowM" + index, Attributes.FOLLOW_RANGE, (m, a) -> a.setBaseValue(a.getBaseValue() * v)));
        map.consume(ACTION_FOLLOWRANGEADD, v -> addAttributeAction("ctrlFollowA" + index, Attributes.FOLLOW_RANGE, (m, a) -> a.setBaseValue(a.getBaseValue() + v)));

        map.consume(ACTION_KNOCKBACKSET, v -> addAttributeAction("ctrlKnockbackS" + index, Attributes.ATTACK_KNOCKBACK, (m, a) -> a.setBaseValue(v)));
        map.consume(ACTION_KNOCKBACKMULTIPLY, v -> addAttributeAction("ctrlKnockbackM" + index, Attributes.ATTACK_KNOCKBACK, (m, a) -> a.setBaseValue(a.getBaseValue() * v)));
        map.consume(ACTION_KNOCKBACKADD, v -> addAttributeAction("ctrlKnockbackA" + index, Attributes.ATTACK_KNOCKBACK, (m, a) -> a.setBaseValue(a.getBaseValue() + v)));

        map.consume(ACTION_KNOCKBACKRESISTANCESET, v -> addAttributeAction("ctrlKnockbackResS" + index, Attributes.KNOCKBACK_RESISTANCE, (m, a) -> a.setBaseValue(v)));
        map.consume(ACTION_KNOCKBACKRESISTANCEMULTIPLY, v -> addAttributeAction("ctrlKnockbackResM" + index, Attributes.KNOCKBACK_RESISTANCE, (m, a) -> a.setBaseValue(a.getBaseValue() * v)));
        map.consume(ACTION_KNOCKBACKRESISTANCEADD, v -> addAttributeAction("ctrlKnockbackResA" + index, Attributes.KNOCKBACK_RESISTANCE, (m, a) -> a.setBaseValue(a.getBaseValue() + v)));
        
        map.consume2(ACTION_SIZEMULTIPLY, ACTION_SIZEADD, this::addSizeActions);
        map.consumeAsList(ACTION_POTION, this::addPotionsAction);
        map.consumeAsList(ACTION_POTION_NOPARTICLES, this::addPotionsNoParticlesAction);
        map.consume(ACTION_NODESPAWN, this::addNoDespawnAction);
        map.consume(ACTION_ANGRY, this::addAngryAction);
        map.consume(ACTION_CUSTOMNAME, this::addCustomName);
        map.consume(ACTION_MOBNBT, this::addMobNBT);
        map.consumeAsList(ACTION_HELDITEM, this::addHeldItem);
        map.consumeAsList(ACTION_ARMORBOOTS, items -> addArmorItem(items, EquipmentSlot.FEET));
        map.consumeAsList(ACTION_ARMORLEGS, items -> addArmorItem(items, EquipmentSlot.LEGS));
        map.consumeAsList(ACTION_ARMORHELMET, items -> addArmorItem(items, EquipmentSlot.HEAD));
        map.consumeAsList(ACTION_ARMORCHEST, items -> addArmorItem(items, EquipmentSlot.CHEST));
        map.consume(ACTION_FIRE, this::addFireAction);
        map.consume(ACTION_EXPLOSION, this::addExplosionAction);
        map.consume(ACTION_CLEAR, this::addClearAction);
        map.consume(ACTION_DAMAGE, this::addDoDamageAction);
        map.consume(ACTION_MESSAGE, this::addDoMessageAction);
        map.consume(ACTION_AI, this::addAiAction);
        map.consumeAsList(ACTION_ADDSCOREBOARDTAGS, this::addAddScoreboardTagsAction);
        map.consumeAsList(ACTION_GIVE, this::addGiveAction);
        map.consumeAsList(ACTION_DROP, this::addDropAction);
        map.consume2(ACTION_SETBLOCK, BLOCKOFFSET, this::addSetBlockAction);
        map.consume(ACTION_SETHELDITEM, this::addSetHeldItemAction);
        map.consume(ACTION_SETHELDAMOUNT, this::addSetHeldAmountAction);
        map.consume(ACTION_SETPHASE, this::addSetPhaseAction);
        map.consume(ACTION_CLEARPHASE, this::addClearPhaseAction);
        map.consume(ACTION_TOGGLEPHASE, this::addTogglePhaseAction);
        map.consume(ACTION_CHANGENUMBER, this::addChangeNumberAction);
        map.consume(ACTION_SETSTATE, state -> {
            if (layer.hasEnigmaScript()) {
                addStateAction(state, layer);
            } else {
                InControl.setup.getLogger().warn("EnigmaScript is missing: this action cannot work!");
            }
        });
        map.consume(ACTION_SETPSTATE, state -> {
            if (layer.hasEnigmaScript()) {
                addPStateAction(state, layer);
            } else {
                InControl.setup.getLogger().warn("EnigmaScript is missing: this action cannot work!");
            }
        });
    }

    private void addAiAction(String json) {
        Consumer<Mob> action = AISystem.parse(json);
        actions.add(event -> {
            LivingEntity living = event.getEntityLiving();
            if (living instanceof Mob mob) {
                action.accept(mob);
            }
        });
    }

    private void addTogglePhaseAction(String phase) {
        actions.add(event -> {
            DataStorage data = DataStorage.getData(Tools.getServerWorld(event.getWorld()));
            data.togglePhase(phase);
        });
    }

    private void addClearPhaseAction(String phase) {
        actions.add(event -> {
            DataStorage data = DataStorage.getData(Tools.getServerWorld(event.getWorld()));
            data.setPhase(phase, false);
        });
    }

    private void addChangeNumberAction(String s) {
        try {
            String[] split = StringUtils.split(s, '=');
            String number = split[0];
            String value = split[1];
            NumberAction action = NumberAction.createUnnamed(value);
            if (action == null) {
                return;
            }
            actions.add(event -> {
                DataStorage data = DataStorage.getData(Tools.getServerWorld(event.getWorld()));
                int n = data.getNumber(number);
                n = action.perform(n);
                data.setNumber(number, n);
            });
        } catch (Exception e) {
            ErrorHandler.error("Bad number=expression specifier '" + s + "'!");
        }
    }

    private void addSetPhaseAction(String phase) {
        actions.add(event -> {
            DataStorage data = DataStorage.getData(Tools.getServerWorld(event.getWorld()));
            data.setPhase(phase, true);
        });
    }

    public static final Component DEFAULT_NAME = Component.literal("@");
    public static final CommandSource EMPTY = new CommandSource() {
        @Override
        public void sendSystemMessage(Component component) {
        }

        @Override
        public boolean acceptsSuccess() {
            return false;
        }

        @Override
        public boolean acceptsFailure() {
            return false;
        }

        @Override
        public boolean shouldInformAdmins() {
            return false;
        }
    };

    private void addCustomEventAction(String eventname) {
        actions.add(event -> {
            ServerLevel level = Tools.getServerWorld(event.getWorld());
            EventsSystem.onCustomEvent(level, event.getPosition(), eventname);
        });
    }

    private void addCommandAction(List<String> commands) {
        actions.add(event -> {
            MinecraftServer server = event.getWorld().getServer();
            Player player = event.getPlayer();
            CommandSourceStack stack = new CommandSourceStack(EMPTY, Vec3.atCenterOf(event.getPosition()), Vec2.ZERO, (ServerLevel) event.getWorld(), net.minecraft.server.permissions.LevelBasedPermissionSet.GAMEMASTER,
                    DEFAULT_NAME.getString(), DEFAULT_NAME, server, player);
            for (String command : commands) {
                server.getCommands().performPrefixedCommand(stack, command);
            }
        });
    }

    private void addAddStage(String stage, IModRuleCompatibilityLayer layer) {
        actions.add(event -> {
            Player player = event.getPlayer();
            if (player != null) {
                layer.addGameStage(player, stage);
            }
        });
    }

    private void addRemoveStage(String stage, IModRuleCompatibilityLayer layer) {
        actions.add(event -> {
            Player player = event.getPlayer();
            if (player != null) {
                layer.removeGameStage(player, stage);
            }
        });
    }

    private void addNoDespawnAction(boolean a) {
        actions.add(event -> {
            LivingEntity living = event.getEntityLiving();
            if (living instanceof Mob mob) {
                mob.setPersistenceRequired();
            }
        });
    }

    private void addDoDamageAction(String damage) {
        String[] split = StringUtils.split(damage, "=");
        Registry<DamageType> damageTypes = ServerLifecycleHooks.getCurrentServer().registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE);
        Optional<Holder.Reference<DamageType>> type = damageTypes.get(ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse(split[0])));
        if (!type.isPresent()) {
            ErrorHandler.error("Can't find damage source '" + split[0] + "'!");
            return;
        }
        DamageSource source = new DamageSource(type.get());
        float amount = 1.0f;
        if (split.length > 1) {
            amount = Float.parseFloat(split[1]);
        }

        float finalAmount = amount;
        actions.add(event -> {
            LivingEntity living = event.getEntityLiving();
            if (living != null) {
                living.hurt(source, finalAmount);
            }
        });
    }

    private void addDoMessageAction(String message) {
        actions.add(event -> {
            Player player = event.getPlayer();
            if (player == null) {
                player = event.getWorld().getNearestPlayer(event.getEntityLiving(), Config.PERPLAYER_RADIUS.get());
            }
            if (player != null) {
                player.sendSystemMessage(Component.literal(message));
            }
        });
    }


    private void addGiveAction(List<String> itemList) {
        final List<Pair<Float, ItemStack>> items = getItemsWeighted(itemList);
        if (items.isEmpty()) {
            return;
        }
        if (items.size() == 1) {
            ItemStack item = items.get(0).getRight();
            actions.add(event -> {
                Player player = event.getPlayer();
                if (player != null) {
                    if (!player.getInventory().add(item.copy())) {
                        player.spawnAtLocation((ServerLevel) player.level(), item.copy(), 1.05f);
                    }
                }
            });
        } else {
            final float total = getTotal(items);
            actions.add(event -> {
                Player player = event.getPlayer();
                if (player != null) {
                    ItemStack item = getRandomItem(items, total);
                    if (!player.getInventory().add(item.copy())) {
                        player.spawnAtLocation((ServerLevel) player.level(), item.copy(), 1.05f);
                    }
                }
            });
        }
    }

    private void addStateAction(String s, IModRuleCompatibilityLayer layer) {
        String[] split = StringUtils.split(s, '=');
        String state;
        String value;
        try {
            state = split[0];
            value = split[1];
        } catch (Exception e) {
            ErrorHandler.error("Bad state=value specifier '" + s + "'!");
            return;
        }
        String finalState = state;
        String finalValue = value;
        actions.add(event -> layer.setState(event.getWorld(), finalState, finalValue));
    }

    private void addPStateAction(String s, IModRuleCompatibilityLayer layer) {
        String[] split = StringUtils.split(s, '=');
        String state;
        String value;
        try {
            state = split[0];
            value = split[1];
        } catch (Exception e) {
            ErrorHandler.error("Bad state=value specifier '" + s + "'!");
            return;
        }
        String finalState = state;
        String finalValue = value;
        actions.add(event -> layer.setPlayerState(event.getPlayer(), finalState, finalValue));
    }

    @Nonnull
    private Function<EventGetter, BlockPos> parseOffset(String json) {
        JsonParser parser = new JsonParser();
        JsonElement element = parser.parse(json);
        JsonObject obj = element.getAsJsonObject();

        int offsetX;
        int offsetY;
        int offsetZ;

        if (obj.has("offset")) {
            JsonObject offset = obj.getAsJsonObject("offset");
            offsetX = offset.has("x") ? offset.get("x").getAsInt() : 0;
            offsetY = offset.has("y") ? offset.get("y").getAsInt() : 0;
            offsetZ = offset.has("z") ? offset.get("z").getAsInt() : 0;
        } else {
            offsetX = 0;
            offsetY = 0;
            offsetZ = 0;
        }

        if (obj.has("look")) {
            return event -> {
                HitResult result = LookAtTools.getMovingObjectPositionFromPlayer(event.getWorld(), event.getPlayer(), false);
                if (result instanceof BlockHitResult) {
                    return ((BlockHitResult) result).getBlockPos().offset(offsetX, offsetY, offsetZ);
                } else {
                    return event.getPosition().offset(offsetX, offsetY, offsetZ);
                }
            };

        }
        return event -> event.getPosition().offset(offsetX, offsetY, offsetZ);
    }

    private void addSetHeldItemAction(String json) {
        JsonParser parser = new JsonParser();
        JsonElement element = parser.parse(json);
        ItemStack stack;
        if (element.isJsonPrimitive()) {
            String name = element.getAsString();
            stack = Tools.parseStack(name);
        } else if (element.isJsonObject()) {
            JsonObject obj = element.getAsJsonObject();
            stack = Tools.parseStack(obj);
            if (stack == null) {
                return;
            }
        } else {
            ErrorHandler.error("Item description '" + json + "' is not valid!");
            return;
        }
        actions.add(event -> event.getPlayer().setItemInHand(InteractionHand.MAIN_HAND, stack.copy()));
    }

    private void addSetHeldAmountAction(String amount) {
        int add = 0;
        int set = -1;
        if (amount.startsWith("+")) {
            add = Integer.parseInt(amount.substring(1));
        } else if (amount.startsWith("-")) {
            add = -Integer.parseInt(amount.substring(1));
        } else if (amount.startsWith("=")) {
            set = Integer.parseInt(amount.substring(1));
        } else {
            set = Integer.parseInt(amount);
        }

        int finalSet = set;
        if (finalSet >= 0) {
            actions.add(event -> {
                ItemStack item = event.getPlayer().getMainHandItem();
                item.setCount(finalSet);
                event.getPlayer().setItemInHand(InteractionHand.MAIN_HAND, item.copy());
            });
        } else {
            int finalAdd = add;
            actions.add(event -> {
                ItemStack item = event.getPlayer().getMainHandItem();
                int newCount = item.getCount() + finalAdd;
                if (newCount < 0) {
                    newCount = 0;
                } else if (newCount >= item.getMaxStackSize()) {
                    newCount = item.getMaxStackSize() - 1;
                }
                item.setCount(newCount);
                event.getPlayer().setItemInHand(InteractionHand.MAIN_HAND, item.copy());
            });
        }
    }

    private void addSetBlockAction(String json, String bo) {
        Function<EventGetter, BlockPos> posFunction;
        if (bo != null) {
            posFunction = parseOffset(bo);
        } else {
            posFunction = EventGetter::getPosition;
        }

        JsonParser parser = new JsonParser();
        JsonElement element = parser.parse(json);
        if (element.isJsonPrimitive()) {
            String blockname = element.getAsString();
            Block block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(blockname));
            if (block == null) {
                ErrorHandler.error("Block '" + blockname + "' is not valid!");
                return;
            }
            BlockState state = block.defaultBlockState();
            actions.add(event -> {
                BlockPos pos = posFunction.apply(event);
                if (pos != null) {
                    event.getWorld().setBlock(pos, state, 3);
                }
            });
        } else {
            JsonObject obj = element.getAsJsonObject();
            if (!obj.has("block")) {
                ErrorHandler.error("Block is not valid!");
                return;
            }

            String blockname = obj.get("block").getAsString();
            Block block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(blockname));
            if (block == null) {
                ErrorHandler.error("Block '" + blockname + "' is not valid!");
                return;
            }
            BlockState state = block.defaultBlockState();
            if (obj.has("properties")) {
                JsonArray propArray = obj.get("properties").getAsJsonArray();
                for (JsonElement el : propArray) {
                    JsonObject propObj = el.getAsJsonObject();
                    String name = propObj.get("name").getAsString();
                    String value = propObj.get("value").getAsString();
                    for (Property<?> key : state.getProperties()) {
                        if (name.equals(key.getName())) {
                            state = TestingTools.set(state, key, value);
                        }
                    }
                }
            }
            BlockState finalState = state;
            actions.add(event -> {
                BlockPos pos = posFunction.apply(event);
                if (pos != null) {
                    event.getWorld().setBlock(pos, finalState, 3);
                }
            });
        }
    }

    private void addDropAction(List<String> itemList) {
        final List<Pair<Float, ItemStack>> items = getItemsWeighted(itemList);
        if (items.isEmpty()) {
            return;
        }
        if (items.size() == 1) {
            ItemStack item = items.get(0).getRight();
            actions.add(event -> {
                if (event.getWorld() instanceof Level) {
                    BlockPos pos = event.getPosition();
                    ItemEntity entityItem = new ItemEntity((Level) event.getWorld(), pos.getX(), pos.getY(), pos.getZ(), item.copy());
                    event.getWorld().addFreshEntity(entityItem);
                }
            });
        } else {
            final float total = getTotal(items);
            actions.add(event -> {
                if (event.getWorld() instanceof Level) {
                    BlockPos pos = event.getPosition();
                    ItemStack item = getRandomItem(items, total);
                    ItemEntity entityItem = new ItemEntity((Level) event.getWorld(), pos.getX(), pos.getY(), pos.getZ(), item.copy());
                    event.getWorld().addFreshEntity(entityItem);
                }
            });
        }
    }


    private void addClearAction(boolean clear) {
        if (clear) {
            actions.add(event -> {
                LivingEntity living = event.getEntityLiving();
                if (living != null) {
                    living.removeAllEffects();
                }
            });
        }
    }

    private void addFireAction(int fireAction) {
        actions.add(event -> {
            LivingEntity living = event.getEntityLiving();
            if (living != null) {
                living.hurt(living.damageSources().onFire(), 0.1f);
                living.igniteForTicks(fireAction * 20);
            }
        });
    }

    private void addExplosionAction(String fireAction) {
        String[] split = StringUtils.split(fireAction, ",");
        float strength = 1.0f;
        boolean flaming = false;
        boolean smoking = false;
        try {
            strength = Float.parseFloat(split[0]);
            flaming = "1".equalsIgnoreCase(split[1]) || "true".equals(split[1].toLowerCase()) || "yes".equals(split[1].toLowerCase());
            smoking = "1".equalsIgnoreCase(split[2]) || "true".equals(split[2].toLowerCase()) || "yes".equals(split[2].toLowerCase());
        } catch (Exception ignore) {
        }

        float finalStrength = strength;
        boolean finalFlaming = flaming;
        boolean finalSmoking = smoking;
        actions.add(event -> {
            BlockPos pos = event.getPosition();
            if (pos != null) {
                // @todo 1.15 check if this is right and what to do about finalSmoking
//                event.getWorld().createExplosion(null, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, finalStrength, finalFlaming, finalSmoking);
                if (event.getWorld() instanceof Level) {
                    ((Level) event.getWorld()).explode(null, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, finalStrength, finalFlaming, Level.ExplosionInteraction.TNT);
                }
            }
        });
    }

    private void addPotionsAction(List<String> potions) {
        this.addPotionsAction(potions, true);
    }

    private void addPotionsNoParticlesAction(List<String> potions) {
        this.addPotionsAction(potions, false);
    }

    protected void addPotionsAction(List<String> potions, boolean showParticles) {
        List<MobEffectInstance> effects = new ArrayList<>();
        for (String p : potions) {
            String[] splitted = StringUtils.split(p, ',');
            if (splitted == null || splitted.length != 3) {
                ErrorHandler.error("Bad potion specifier '" + p + "'! Use <potion>,<duration>,<amplifier>");
                continue;
            }
            Optional<Holder.Reference<MobEffect>> potion = BuiltInRegistries.MOB_EFFECT.get(Identifier.parse(splitted[0]));
            if (potion.isEmpty()) {
                ErrorHandler.error("Can't find potion '" + p + "'!");
                continue;
            }
            int duration = 0;
            int amplifier = 0;
            try {
                duration = Integer.parseInt(splitted[1]);
                amplifier = Integer.parseInt(splitted[2]);
            } catch (NumberFormatException e) {
                ErrorHandler.error("Bad duration or amplifier integer for '" + p + "'!");
                continue;
            }
            effects.add(new MobEffectInstance(potion.get(), duration, amplifier));
        }
        if (!effects.isEmpty()) {
            actions.add(event -> {
                LivingEntity living = event.getEntityLiving();
                if (living != null) {
                    for (MobEffectInstance effect : effects) {
                        MobEffectInstance neweffect = new MobEffectInstance(effect.getEffect(), effect.getDuration(), effect.getAmplifier(), false, showParticles);
                        living.addEffect(neweffect);
                    }
                }
            });
        }
    }

    private void addAddScoreboardTagsAction(List<String> tags) {
        actions.add(event -> {
            LivingEntity entityLiving = event.getEntityLiving();
            if (entityLiving != null) {
                for (String tag : tags) {
                    entityLiving.addTag(tag);
                }
            }
        });
    }

    private void addAttributeAction(String key, Holder<Attribute> attribute, BiConsumer<LivingEntity, AttributeInstance> action) {
        actions.add(event -> {
            LivingEntity entityLiving = event.getEntityLiving();
            if (entityLiving != null) {
                if (!entityLiving.entityTags().contains(key)) {
                    AttributeInstance attr = entityLiving.getAttribute(attribute);
                    if (attr != null) {
                        action.accept(entityLiving, attr);
                        entityLiving.addTag(key);
                    }
                }
            }
        });
    }

    private void addSizeActions(Float m, Float a) {
        m = m == null ? 1 : m;
        a = a == null ? 0 : a;
        ErrorHandler.error("Mob resizing not implemented yet!");
        actions.add(event -> {
            LivingEntity entityLiving = event.getEntityLiving();
            if (entityLiving != null) {
                // Not implemented yet
//                entityLiving.setSize(entityLiving.width * m + a, entityLiving.height * m + a);
            }
        });
    }

    private void addDamageSetAction(float s, int index) {
        actions.add(event -> {
            LivingEntity entityLiving = event.getEntityLiving();
            if (entityLiving != null) {
                if (!entityLiving.entityTags().contains("ctrlDamageSet" + index)) {
                    AttributeInstance entityAttribute = entityLiving.getAttribute(Attributes.ATTACK_DAMAGE);
                    if (entityAttribute != null) {
                        entityAttribute.setBaseValue(s);
                        entityLiving.addTag("ctrlDamageSet" + index);
                    }
                }
            }
        });
    }

    private void addDamageAction(Float m, Float a, int index) {
        float finalM = m == null ? 1 : m;
        float finalA = a == null ? 0 : a;
        actions.add(event -> {
            LivingEntity entityLiving = event.getEntityLiving();
            if (entityLiving != null) {
                if (!entityLiving.entityTags().contains("ctrlDamage" + index)) {
                    AttributeInstance entityAttribute = entityLiving.getAttribute(Attributes.ATTACK_DAMAGE);
                    if (entityAttribute != null) {
                        double newMax = entityAttribute.getBaseValue() * finalM + finalA;
                        entityAttribute.setBaseValue(newMax);
                        entityLiving.addTag("ctrlDamage" + index);
                    }
                }
            }
        });
    }

    protected void addArmorItem(List<String> itemList, EquipmentSlot slot) {
        final List<Pair<Float, ItemStack>> items = getItemsWeighted(itemList);
        if (items.isEmpty()) {
            return;
        }
        if (items.size() == 1) {
            ItemStack item = items.get(0).getRight();
            actions.add(event -> {
                LivingEntity entityLiving = event.getEntityLiving();
                if (entityLiving != null) {
                    entityLiving.setItemSlot(slot, item.copy());
                }
            });
        } else {
            final float total = getTotal(items);
            actions.add(event -> {
                LivingEntity entityLiving = event.getEntityLiving();
                if (entityLiving != null) {
                    entityLiving.setItemSlot(slot, getRandomItem(items, total));
                }
            });
        }
    }

    protected void addHeldItem(List<String> heldItems) {
        final List<Pair<Float, ItemStack>> items = getItemsWeighted(heldItems);
        if (items.isEmpty()) {
            return;
        }
        if (items.size() == 1) {
            ItemStack item = items.get(0).getRight();
            actions.add(event -> {
                LivingEntity entityLiving = event.getEntityLiving();
                if (entityLiving != null) {
                    if (entityLiving instanceof EnderMan) {
                        if (item.getItem() instanceof BlockItem) {
                            BlockItem b = (BlockItem) item.getItem();
                            ((EnderMan) entityLiving).setCarriedBlock(b.getBlock().defaultBlockState());
                        }
                    } else {
                        entityLiving.setItemInHand(InteractionHand.MAIN_HAND, item.copy());
                    }
                }
            });
        } else {
            final float total = getTotal(items);
            actions.add(event -> {
                LivingEntity entityLiving = event.getEntityLiving();
                if (entityLiving != null) {
                    ItemStack item = getRandomItem(items, total);
                    if (entityLiving instanceof EnderMan) {
                        if (item.getItem() instanceof BlockItem) {
                            BlockItem b = (BlockItem) item.getItem();
                            ((EnderMan) entityLiving).setCarriedBlock(b.getBlock().defaultBlockState());
                        }
                    } else {
                        entityLiving.setItemInHand(InteractionHand.MAIN_HAND, item.copy());
                    }
                }
            });
        }
    }

    private void addMobNBT(String mobnbt) {
        if (mobnbt != null) {
            CompoundTag tagCompound;
            try {
                tagCompound = TagParser.parseCompoundFully(mobnbt);
            } catch (CommandSyntaxException e) {
                ErrorHandler.error("Bad NBT for mob!");
                return;
            }
            actions.add(event -> {
                LivingEntity entityLiving = event.getEntityLiving();
                Tools.applyEntityNbt(entityLiving, tagCompound);
            });
        }
    }

    private void addCustomName(String customName) {
        if (customName != null) {
            actions.add(event -> {
                LivingEntity entityLiving = event.getEntityLiving();
                entityLiving.setCustomName(Component.literal(customName));
            });
        }
    }

    protected void addAngryAction(boolean angry) {
        if (angry) {
            actions.add(event -> {
                LivingEntity entityLiving = event.getEntityLiving();
                if (entityLiving != null) {
                    Player player = event.getWorld().getNearestPlayer(entityLiving, 50);
                    if (player != null) {
                        entityLiving.setLastHurtByMob(player);
                        entityLiving.setLastHurtMob(player);
                        if (entityLiving instanceof NeutralMob) {
                            ((NeutralMob) entityLiving).setTarget(player);
                        }
                    }
                }
            });
        }
    }
}
