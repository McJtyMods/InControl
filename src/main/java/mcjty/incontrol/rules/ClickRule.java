package mcjty.incontrol.rules;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import mcjty.incontrol.ErrorHandler;
import mcjty.incontrol.compat.ModRuleCompatibilityLayer;
import mcjty.incontrol.data.PhaseTools;
import mcjty.incontrol.rules.support.GenericRuleEvaluator;
import mcjty.incontrol.tools.rules.RuleBase;
import mcjty.incontrol.tools.rules.TestingTools;
import mcjty.incontrol.tools.typed.Attribute;
import mcjty.incontrol.tools.typed.AttributeMap;
import mcjty.incontrol.tools.typed.GenericAttributeMapFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import static mcjty.incontrol.rules.support.RuleKeys.*;

public abstract class ClickRule extends RuleBase<ClickContext> {

    private static final GenericAttributeMapFactory FACTORY = new GenericAttributeMapFactory();

    static {
        FACTORY
                .attribute(Attribute.createMulti(PHASE))
                .attribute(Attribute.create(NUMBER))
                .attribute(Attribute.createMulti(KUBEJS))

                .attribute(Attribute.create(MINTIME))
                .attribute(Attribute.create(MAXTIME))
                .attribute(Attribute.create(MINLIGHT))
                .attribute(Attribute.create(MAXLIGHT))
                .attribute(Attribute.create(MINHEIGHT))
                .attribute(Attribute.create(MAXHEIGHT))
                .attribute(Attribute.create(MINDIFFICULTY))
                .attribute(Attribute.create(MAXDIFFICULTY))
                .attribute(Attribute.create(MINSPAWNDIST))
                .attribute(Attribute.create(MAXSPAWNDIST))
                .attribute(Attribute.create(RANDOM))
                .attribute(Attribute.create(CAVE))
                .attribute(Attribute.create(SEESKY))
                .attribute(Attribute.create(WEATHER))
                .attribute(Attribute.createMulti(BIOMETAGS))
                .attribute(Attribute.create(DIFFICULTY))
                .attribute(Attribute.create(HASSTRUCTURE))
                .attribute(Attribute.createMulti(STRUCTURE))
                .attribute(Attribute.createMulti(STRUCTURETAGS))
                .attribute(Attribute.createMulti(MOD))

                .attribute(Attribute.create(GAMESTAGE))

                .attribute(Attribute.create(WINTER))
                .attribute(Attribute.create(SUMMER))
                .attribute(Attribute.create(SPRING))
                .attribute(Attribute.create(AUTUMN))

                .attribute(Attribute.create(INBUILDING))
                .attribute(Attribute.create(INMULTIBUILDING))
                .attribute(Attribute.createMulti(BUILDING))
                .attribute(Attribute.createMulti(MULTIBUILDING))
                .attribute(Attribute.create(INCITY))
                .attribute(Attribute.create(INSTREET))
                .attribute(Attribute.create(INSPHERE))

                .attribute(Attribute.createMulti(AMULET))
                .attribute(Attribute.createMulti(RING))
                .attribute(Attribute.createMulti(BELT))
                .attribute(Attribute.createMulti(TRINKET))
                .attribute(Attribute.createMulti(HEAD))
                .attribute(Attribute.createMulti(BODY))
                .attribute(Attribute.createMulti(CHARM))

                .attribute(Attribute.create(AREA))
                .attribute(Attribute.createMulti(BLOCK))
                .attribute(Attribute.createMulti(ENTITY))
                .attribute(Attribute.create(HAND))
                .attribute(Attribute.create(MATCHNBT))
                .attribute(Attribute.create(ENTITYDATA))
                .attribute(Attribute.create(NOTENTITYDATA))
                .attribute(Attribute.create(BLOCKOFFSET))
                .attribute(Attribute.createMulti(BLOCKTEST))
                .attribute(Attribute.createMulti(HELMET))
                .attribute(Attribute.createMulti(CHESTPLATE))
                .attribute(Attribute.createMulti(LEGGINGS))
                .attribute(Attribute.createMulti(BOOTS))
                .attribute(Attribute.createMulti(LACKHELMET))
                .attribute(Attribute.createMulti(LACKCHESTPLATE))
                .attribute(Attribute.createMulti(LACKLEGGINGS))
                .attribute(Attribute.createMulti(LACKBOOTS))
                .attribute(Attribute.createMulti(HELDITEM))
                .attribute(Attribute.createMulti(PLAYER_HELDITEM))
                .attribute(Attribute.createMulti(LACKHELDITEM))
                .attribute(Attribute.createMulti(OFFHANDITEM))
                .attribute(Attribute.createMulti(LACKOFFHANDITEM))
                .attribute(Attribute.createMulti(BOTHHANDSITEM))
                .attribute(Attribute.createMulti(BIOME))
                .attribute(Attribute.createMulti(BIOMETYPE))
                .attribute(Attribute.createMulti(DIMENSION))
                .attribute(Attribute.createMulti(DIMENSION_MOD))

                .attribute(Attribute.create(ACTION_CUSTOMEVENT))
                .attribute(Attribute.createMulti(ACTION_COMMAND))
                .attribute(Attribute.create(ACTION_ADDSTAGE))
                .attribute(Attribute.create(ACTION_REMOVESTAGE))
                .attribute(Attribute.create(ACTION_MESSAGE))
                .attribute(Attribute.create(ACTION_FIRE))
                .attribute(Attribute.create(ACTION_EXPLOSION))
                .attribute(Attribute.create(ACTION_CLEAR))
                .attribute(Attribute.create(ACTION_DAMAGE))
                .attribute(Attribute.create(ACTION_CONSUME))
                .attribute(Attribute.create(ACTION_DROPBLOCK))
                .attribute(Attribute.create(ACTION_MOBNBT))
                .attribute(Attribute.create(ACTION_SETENTITYDATA))
                .attribute(Attribute.create(ACTION_ATTRIBUTES))
                .attribute(Attribute.create(ACTION_SETBLOCK))
                .attribute(Attribute.create(ACTION_SETHELDITEM))
                .attribute(Attribute.create(ACTION_SETHELDAMOUNT))
                .attribute(Attribute.create(ACTION_RESULT))
                .attribute(Attribute.create(ACTION_SETSTATE))
                .attribute(Attribute.create(ACTION_SETPSTATE))
                .attribute(Attribute.create(ACTION_SETPHASE))
                .attribute(Attribute.create(ACTION_CLEARPHASE))
                .attribute(Attribute.create(ACTION_TOGGLEPHASE))
                .attribute(Attribute.create(ACTION_CHANGENUMBER))
                .attribute(Attribute.createMulti(ACTION_POTION))
                .attribute(Attribute.createMulti(ACTION_POTION_NOPARTICLES))
                .attribute(Attribute.createMulti(ACTION_GIVE))
                .attribute(Attribute.createMulti(ACTION_DROP))
        ;
    }

    private final GenericRuleEvaluator ruleEvaluator;
    private final List<Predicate<ClickContext>> conditions = new ArrayList<>();
    private final boolean entityRule;
    private final InteractionHand hand;
    private final boolean legacyBlock;
    private final int consume;
    private final boolean dropBlock;
    private final Event.Result result;

    protected ClickRule(AttributeMap map, Set<String> phases, int index) {
        super(phases, index);
        entityRule = map.has(ENTITY);
        validateTargets(map);
        legacyBlock = !entityRule && !map.has(HAND) && !map.has(ACTION_CONSUME)
                && !map.has(ACTION_DROPBLOCK) && !map.has(ACTION_MOBNBT) && !map.has(MATCHNBT);
        hand = switch (map.consumeAndFetch(HAND, "main")) {
            case "main" -> InteractionHand.MAIN_HAND;
            case "off" -> InteractionHand.OFF_HAND;
            default -> throw new IllegalArgumentException("Expected hand 'main' or 'off'");
        };
        consume = consumption(map.consumeAndFetch(ACTION_CONSUME, "false"));
        dropBlock = map.consumeAndFetch(ACTION_DROPBLOCK, false);
        if (dropBlock && !map.has(ACTION_SETBLOCK)) {
            throw new IllegalArgumentException("dropblock requires setblock");
        }
        result = parseResult(map.consumeAndFetch(ACTION_RESULT, "default"));

        addHandChecks(map);
        ruleEvaluator = new GenericRuleEvaluator(map);
        ClickData data = new ClickData(map);
        if (data.hasConditions()) {
            conditions.add(data::matches);
        }
        if (dropBlock) {
            // Use the original tool and its enchantments, even when the last
            // item in the stack is consumed by this click.
            map.consume2(ACTION_SETBLOCK, BLOCKOFFSET, this::addSetBlockAction);
        }
        if (consume > 0) {
            actions.add(click -> click.stack().shrink(consume));
        }
        addActions(map, new ModRuleCompatibilityLayer());
        if (data.hasActions()) {
            actions.add(data::apply);
        }
    }

    private void validateTargets(AttributeMap map) {
        if (entityRule) {
            if (map.has(BLOCK) || map.has(ACTION_SETBLOCK) || map.has(ACTION_DROPBLOCK)) {
                throw new IllegalArgumentException("Use either entity or block actions in a click rule");
            }
            // Reuse the normal mob ID and entity type tag tests. An unknown ID must
            // never turn a consuming rule into a match for every entity.
            for (String id : map.getList(ENTITY)) {
                if (!id.startsWith("#") && !ForgeRegistries.ENTITY_TYPES.containsKey(new ResourceLocation(id))) {
                    throw new IllegalArgumentException("Unknown entity '" + id + "'");
                }
                map.addList(MOB, id);
            }
        } else if (map.has(ENTITYDATA) || map.has(NOTENTITYDATA) || map.has(ACTION_SETENTITYDATA) || map.has(ACTION_ATTRIBUTES)) {
            throw new IllegalArgumentException("Entity data and attributes require an entity target");
        }
        // The generic block matcher can omit an unknown block test. A typo
        // must never let a click rule replace an arbitrary block.
        for (String block : map.getList(BLOCK)) {
            JsonElement value = JsonParser.parseString(block);
            if (value.isJsonObject()) {
                value = value.getAsJsonObject().get("block");
            }
            if (value != null && !value.getAsString().startsWith("tag:")) {
                requireBlock(value.getAsString());
            }
        }
        if (map.has(ACTION_SETBLOCK)) {
            JsonElement value = parseResourceOrJson(map.get(ACTION_SETBLOCK));
            if (value.isJsonObject()) {
                value = value.getAsJsonObject().get("block");
            }
            if (value == null) {
                throw new IllegalArgumentException("Missing block ID in setblock");
            }
            Block block = requireBlock(value.getAsString());
            if (map.has(ACTION_MOBNBT) && !block.defaultBlockState().hasBlockEntity()) {
                throw new IllegalArgumentException("nbt requires a replacement with a block entity");
            }
        }
    }

    private static Block requireBlock(String name) {
        ResourceLocation id = new ResourceLocation(name);
        if (!ForgeRegistries.BLOCKS.containsKey(id)) {
            throw new IllegalArgumentException("Unknown block '" + name + "'");
        }
        return ForgeRegistries.BLOCKS.getValue(id);
    }

    private void addHandChecks(AttributeMap map) {
        map.consumeAsList(HELDITEM, items -> addHandCheck(items, ClickContext::stack, false));
        map.consumeAsList(LACKHELDITEM, items -> addHandCheck(items, ClickContext::stack, true));
        map.consumeAsList(PLAYER_HELDITEM, items -> addHandCheck(items, click -> click.player().getMainHandItem(), false));
        map.consumeAsList(OFFHANDITEM, items -> addHandCheck(items, click -> click.player().getOffhandItem(), false));
        map.consumeAsList(LACKOFFHANDITEM, items -> addHandCheck(items, click -> click.player().getOffhandItem(), true));
        map.consumeAsList(BOTHHANDSITEM, items -> {
            Predicate<ItemStack> test = handMatcher(items);
            conditions.add(click -> test.test(click.player().getOffhandItem()) || test.test(click.player().getMainHandItem()));
        });
    }

    private void addHandCheck(List<String> items, Function<ClickContext, ItemStack> stack, boolean lacking) {
        Predicate<ItemStack> test = handMatcher(items);
        conditions.add(click -> test.test(stack.apply(click)) != lacking);
    }

    // Only an explicit empty test can match an empty slot. In particular older
    // mod, damage and count predicates must never start matching empty hands.
    private static Predicate<ItemStack> handMatcher(List<String> items) {
        List<Predicate<ItemStack>> tests = TestingTools.getItems(items);
        boolean empty = items.stream().map(JsonParser::parseString).filter(JsonElement::isJsonObject)
                .map(JsonElement::getAsJsonObject).anyMatch(obj -> obj.has("empty") && obj.get("empty").getAsBoolean());
        return stack -> stack.isEmpty() ? empty : tests.stream().anyMatch(test -> test.test(stack));
    }

    private static Event.Result parseResult(String result) {
        if (result.startsWith("def")) {
            return Event.Result.DEFAULT;
        }
        return "allow".equals(result) || "true".equals(result) ? Event.Result.ALLOW : Event.Result.DENY;
    }

    static int consumption(String value) {
        return switch (value) {
            case "true" -> 1;
            case "false" -> 0;
            default -> {
                int count = Integer.parseInt(value);
                if (count < 0) {
                    throw new IllegalArgumentException("consume must be a non-negative count or a boolean");
                }
                yield count;
            }
        };
    }

    // Older block rules always read and modified the main hand, even for
    // mods which send only an off-hand block event.
    private ClickContext ruleContext(ClickContext click) {
        if (legacyBlock && click.hand() == InteractionHand.OFF_HAND) {
            return new ClickContext(click.player(), InteractionHand.MAIN_HAND, click.pos(), null);
        }
        return click;
    }

    public boolean match(ClickContext event) {
        if (entityRule != (event.target() != null)) {
            return false;
        }
        ClickContext click = ruleContext(event);
        if (hand != click.hand() || (consume > 0 && click.stack().getCount() < consume)) {
            return false;
        }
        if (!ruleEvaluator.match(click, ClickContext.QUERY)) {
            return false;
        }
        for (Predicate<ClickContext> condition : conditions) {
            if (!condition.test(click)) {
                return false;
            }
        }
        return true;
    }

    public void action(ClickContext event) {
        ClickContext click = ruleContext(event);
        actions.forEach(action -> action.accept(click));
    }

    @Override
    protected void setBlock(ClickContext click, BlockPos pos, BlockState replacement) {
        if (!dropBlock) {
            super.setBlock(click, pos, replacement);
            return;
        }
        ServerLevel level = (ServerLevel) click.getWorld();
        BlockState original = level.getBlockState(pos);
        if (original.is(replacement.getBlock()) || original.isAir()) {
            super.setBlock(click, pos, replacement);
            return;
        }
        // Resolve loot while the old block entity still exists. Do not spawn it
        // until the replacement succeeds.
        ItemStack tool = click.stack();
        List<ItemStack> drops = Block.getDrops(original, level, pos, level.getBlockEntity(pos), click.player(), tool);
        if (level.setBlockAndUpdate(pos, replacement)) {
            drops.forEach(stack -> Block.popResource(level, pos, stack));
            original.spawnAfterBreak(level, pos, tool, true);
        }
    }

    public Event.Result getResult() {
        return result;
    }

    @FunctionalInterface
    protected interface Factory<R> {

        R create(AttributeMap map, Set<String> phases, int index);
    }

    protected static <R extends ClickRule> R parse(JsonElement element, int index, String file, Factory<R> factory) {
        if (element == null) {
            return null;
        }
        try {
            JsonObject obj = element.getAsJsonObject();
            AttributeMap map = FACTORY.parse(element, file);
            if (map.isEmpty() && obj.size() > 0) {
                return null;
            }
            for (var key : List.of(ENTITY, BLOCK, MATCHNBT, ENTITYDATA, NOTENTITYDATA, ACTION_MOBNBT,
                    ACTION_SETENTITYDATA, ACTION_ATTRIBUTES, ACTION_SETBLOCK)) {
                if (obj.has(key.name()) && !map.has(key)) {
                    throw new IllegalArgumentException("Missing or invalid " + key.name());
                }
            }
            return factory.create(map, PhaseTools.getPhases(element), index);
        } catch (RuntimeException e) {
            ErrorHandler.error("Invalid rule " + (index + 1) + " in " + file + ": " + e.getMessage());
            return null;
        }
    }
}
