package mcjty.incontrol.rules;

import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import mcjty.incontrol.InControl;
import mcjty.incontrol.tools.typed.AttributeMap;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.commands.data.BlockDataAccessor;
import net.minecraft.server.commands.data.DataAccessor;
import net.minecraft.server.commands.data.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

import static mcjty.incontrol.rules.support.RuleKeys.*;

final class ClickData {

    private final CompoundTag required;
    private final CompoundTag excluded;
    private final CompoundTag progress;
    private final CompoundTag matchNbt;
    private final CompoundTag nbt;
    private final boolean replacing;
    private final Map<Holder<Attribute>, Double> attributes = new HashMap<>();

    ClickData(AttributeMap map) {
        required = parseTag(map.consumeAndFetch(ENTITYDATA));
        excluded = parseTag(map.consumeAndFetch(NOTENTITYDATA));
        progress = parseTag(map.consumeAndFetch(ACTION_SETENTITYDATA));
        matchNbt = parseTag(map.consumeAndFetch(MATCHNBT));
        nbt = parseTag(map.consumeAndFetch(ACTION_MOBNBT));
        replacing = map.has(ACTION_SETBLOCK);
        map.consume(ACTION_ATTRIBUTES, json -> JsonParser.parseString(json).getAsJsonObject().entrySet().forEach(entry -> {
            Holder<Attribute> attribute = BuiltInRegistries.ATTRIBUTE.getHolder(ResourceLocation.parse(entry.getKey())).orElse(null);
            double value = entry.getValue().getAsDouble();
            if (attribute == null || !Double.isFinite(value)) {
                throw new IllegalArgumentException("Invalid attribute or value for '" + entry.getKey() + "'");
            }
            attributes.put(attribute, value);
        }));
    }

    @Nullable
    private static CompoundTag parseTag(@Nullable String value) {
        if (value == null) {
            return null;
        }
        try {
            return TagParser.parseTag(value);
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException("Invalid NBT: " + e.getMessage(), e);
        }
    }

    boolean hasConditions() {
        return required != null || excluded != null || matchNbt != null || nbt != null || !attributes.isEmpty();
    }

    boolean hasActions() {
        return progress != null || nbt != null || !attributes.isEmpty();
    }

    boolean matches(ClickContext click) {
        if (required != null || excluded != null) {
            CompoundTag data = click.target().getAttachedOrGet(InControl.CLICK_DATA, CompoundTag::new);
            if (!matchesData(data)) {
                return false;
            }
        }
        if (!attributes.isEmpty()) {
            if (!(click.target() instanceof LivingEntity living) || !attributes.keySet().stream().allMatch(living.getAttributes()::hasAttribute)) {
                return false;
            }
        }
        if (nbt != null) {
            if (click.target() instanceof Player) {
                return false;
            }
            if (click.target() == null && !replacing && click.getWorld().getBlockEntity(click.pos()) == null) {
                return false;
            }
        }
        if (matchNbt != null) {
            if (click.target() != null) {
                return NbtUtils.compareNbt(matchNbt, new EntityDataAccessor(click.target()).getData(), true);
            }
            BlockEntity block = click.getWorld().getBlockEntity(click.pos());
            return block != null && NbtUtils.compareNbt(matchNbt, new BlockDataAccessor(block, click.pos()).getData(), true);
        }
        return true;
    }

    boolean matchesData(CompoundTag data) {
        return (required == null || NbtUtils.compareNbt(required, data, true))
                && (excluded == null || !NbtUtils.compareNbt(excluded, data, true));
    }

    @Nullable
    private static DataAccessor accessor(ClickContext click) {
        if (click.target() != null) {
            return new EntityDataAccessor(click.target());
        }
        BlockEntity block = click.getWorld().getBlockEntity(click.pos());
        return block == null ? null : new BlockDataAccessor(block, click.pos());
    }

    void apply(ClickContext click) {
        // Health NBT is clamped to max_health when loaded.
        if (click.target() instanceof LivingEntity living) {
            attributes.forEach((attribute, value) -> living.getAttribute(attribute).setBaseValue(value));
        }
        if (nbt != null) {
            mergeNbt(click);
        }
        if (progress != null) {
            CompoundTag data = click.target().getAttachedOrGet(InControl.CLICK_DATA, CompoundTag::new);
            click.target().setAttached(InControl.CLICK_DATA, updatedData(data));
        }
    }

    private void mergeNbt(ClickContext click) {
        DataAccessor accessor = accessor(click);
        if (accessor == null) {
            return;
        }
        try {
            // Same merge, UUID preservation and block update as /data merge.
            accessor.setData(accessor.getData().merge(nbt));
        } catch (CommandSyntaxException e) {
            InControl.setup.getLogger().error("Cannot update NBT at {}", click.pos(), e);
        }
    }

    CompoundTag updatedData(CompoundTag data) {
        return data.copy().merge(progress);
    }
}
