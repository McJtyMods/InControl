package mcjty.incontrol.rules;

import mcjty.incontrol.InControl;
import mcjty.incontrol.tools.varia.Tools;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;
import net.minecraftforge.eventbus.api.Event.Result;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class ClickEvents {

    // Leave room for adjacent packets to cross a tick boundary. Vanilla
    // waits four client ticks before starting the next use.
    private static final int FOLLOW_UP_TICKS = 2;
    private static final Method LEFT_ACTION = findLeftAction();
    private final Map<Player, Mining> mining = new WeakHashMap<>();
    private final Map<Player, RightClick> rightClicks = new WeakHashMap<>();

    private record Mining(BlockPos pos, boolean denied) {
    }

    @SubscribeEvent
    public void onLeftClickEvent(LeftClickBlock event) {
        if (event.getLevel().isClientSide) {
            return;
        }
        List<LeftClickRule> rules = RulesManager.getFilteredLeftClickRules(event.getLevel());
        Player player = event.getEntity();
        BlockPos pos = event.getPos();
        if (rules.isEmpty() || !player.canReach(pos, 1.5)) {
            return;
        }

        Mining previous = mining.remove(player);
        boolean sameBlock = previous != null && previous.pos.equals(pos);
        if (LEFT_ACTION == null ? sameBlock : !isStart(event)) {
            // A denied start must also deny its stop/abort, even if the
            // original rule no longer matches the block or the held stack.
            if (sameBlock && previous.denied) {
                denyMining(event);
            }
            return;
        }

        // Old Forge sends indistinguishable start and stop/abort events.
        // Creative and instant mining have no follow-up packet.
        boolean paired = LEFT_ACTION == null && expectsStop(event);
        Result result = apply(rules, ClickContext.block(event));
        if (paired || (LEFT_ACTION != null && result == Result.DENY)) {
            mining.put(player, new Mining(pos.immutable(), result == Result.DENY));
        }
        if (result == Result.DENY) {
            denyMining(event);
        } else if (result != null) {
            event.setUseBlock(result);
        }
    }

    private static void denyMining(LeftClickBlock event) {
        event.setCanceled(true);
        if (event.getEntity() instanceof ServerPlayer player && player.connection != null) {
            player.connection.send(new ClientboundBlockUpdatePacket(event.getLevel(), event.getPos()));
        }
    }

    private static boolean expectsStop(LeftClickBlock event) {
        BlockState state = event.getLevel().getBlockState(event.getPos());
        return !event.getEntity().isCreative() && !state.isAir()
                && state.getDestroyProgress(event.getEntity(), event.getLevel(), event.getPos()) < 1;
    }

    // Later 1.20.1 Forge builds expose the packet action. Keep the 47.1.3
    // build and runtime working as well.
    @Nullable
    private static Method findLeftAction() {
        try {
            return LeftClickBlock.class.getMethod("getAction");
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    private static boolean isStart(LeftClickBlock event) {
        try {
            return "START".equals(((Enum<?>) LEFT_ACTION.invoke(event)).name());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @SubscribeEvent
    public void onAttack(AttackEntityEvent event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide && !player.isSpectator()) {
            ClickContext click = ClickContext.entity(player, InteractionHand.MAIN_HAND, event.getTarget());
            if (apply(RulesManager.getFilteredLeftClickRules(player.level()), click) == Result.DENY) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public void onRightClickEvent(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide) {
            Result result = rightClick(event, ClickContext.block(event), false);
            if (result != null) {
                event.setUseBlock(result);
            }
        }
    }

    @SubscribeEvent
    public void onInteractAt(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!event.getLevel().isClientSide && !event.getEntity().isSpectator()) {
            rightClick(event, ClickContext.entity(event.getEntity(), event.getHand(), event.getTarget()), true);
        }
    }

    @SubscribeEvent
    public void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!event.getLevel().isClientSide && !event.getEntity().isSpectator()) {
            rightClick(event, ClickContext.entity(event.getEntity(), event.getHand(), event.getTarget()), false);
        }
    }

    // A client can send interact-at, interact, item use and then an off-hand
    // attempt for one press. The server must also deny already queued fallbacks
    // after the first packet consumed the last material or changed the target.
    record RightClick(Object target, InteractionHand hand, boolean specific, long tick, @Nullable Result result) {

        boolean isFollowUp(Object nextTarget, InteractionHand nextHand, boolean nextSpecific) {
            if (!target.equals(nextTarget)) {
                return false;
            }
            if (hand == nextHand) {
                return specific && !nextSpecific;
            }
            return hand == InteractionHand.MAIN_HAND && result != null;
        }

        boolean recent(Player player) {
            return player.level().getGameTime() - tick <= FOLLOW_UP_TICKS;
        }
    }

    @Nullable
    private Result rightClick(PlayerInteractEvent event, ClickContext click, boolean specific) {
        List<RightClickRule> rules = RulesManager.getFilteredRightClickRules(event.getLevel());
        if (rules.isEmpty()) {
            return null;
        }
        Player player = click.player();
        Object target = click.target() == null ? click.pos() : click.target().getId();
        RightClick last = rightClicks.get(player);
        Result result;
        if (last != null && last.recent(player) && last.isFollowUp(target, click.hand(), specific)) {
            result = last.result;
        } else {
            result = apply(rules, click);
        }
        rightClicks.put(player, new RightClick(target, click.hand(), specific, player.level().getGameTime(), result));
        if (result == Result.DENY) {
            denyUse(event);
        }
        return result;
    }

    @SubscribeEvent
    public void onItemUse(PlayerInteractEvent.RightClickItem event) {
        if (event.getLevel().isClientSide) {
            return;
        }
        RightClick last = rightClicks.get(event.getEntity());
        if (last != null && last.recent(event.getEntity()) && last.hand == event.getHand() && last.result == Result.DENY) {
            denyUse(event);
        }
    }

    private static void denyUse(PlayerInteractEvent event) {
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
    }

    @Nullable
    private static Result apply(List<? extends ClickRule> rules, ClickContext click) {
        for (ClickRule rule : rules) {
            if (rule.match(click)) {
                if (SpawnDebug.current() != null) {
                    InControl.setup.getLogger().info("Rule {}: {} entity: {} y: {} biome: {}", rule.getRuleNumber(), rule.getResult(),
                            ClickContext.QUERY.getEntity(click).getName(), click.pos().getY(), Tools.getBiomeId(click.getWorld().getBiome(click.pos())));
                }
                rule.action(click);
                return rule.getResult();
            }
        }
        return null;
    }
}
