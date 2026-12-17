package mcjty.incontrol.rules;

import mcjty.incontrol.InControl;
import mcjty.incontrol.tools.varia.Tools;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent.SpawnPlacementCheck.Result;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class ClickEvents {

    // Leave room for adjacent packets to cross a tick boundary. Vanilla
    // waits four client ticks before starting the next use.
    private static final int FOLLOW_UP_TICKS = 2;
    private final Map<Player, RightClick> rightClicks = new WeakHashMap<>();
    private final Map<Player, BlockPos> deniedMining = new WeakHashMap<>();

    @SubscribeEvent
    public void onLeftClickEvent(LeftClickBlock event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        Player player = event.getEntity();
        BlockPos pos = event.getPos();
        BlockPos denied = deniedMining.remove(player);
        if (event.getAction() != LeftClickBlock.Action.START) {
            // The start may have changed the block or consumed the last item.
            if (pos.equals(denied)) {
                denyMining(event);
            }
            return;
        }
        if (!player.canInteractWithBlock(pos, 1.0)) {
            return;
        }
        Result result = apply(RulesManager.getFilteredLeftClickRules(event.getLevel()), ClickContext.block(event));
        if (result == Result.FAIL) {
            deniedMining.put(player, pos.immutable());
            denyMining(event);
        } else if (result != null) {
            event.setUseBlock(result == Result.SUCCEED ? TriState.TRUE : TriState.DEFAULT);
        }
    }

    private static void denyMining(LeftClickBlock event) {
        event.setCanceled(true);
        if (event.getEntity() instanceof ServerPlayer player && player.connection != null) {
            player.connection.send(new ClientboundBlockUpdatePacket(event.getLevel(), event.getPos()));
        }
    }

    @SubscribeEvent
    public void onAttack(AttackEntityEvent event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide() && !player.isSpectator()) {
            ClickContext click = ClickContext.entity(player, InteractionHand.MAIN_HAND, event.getTarget());
            if (apply(RulesManager.getFilteredLeftClickRules(player.level()), click) == Result.FAIL) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public void onRightClickEvent(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        Result result = rightClick(ClickContext.block(event), false);
        if (result == Result.FAIL) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
        } else if (result != null) {
            event.setUseBlock(result == Result.SUCCEED ? TriState.TRUE : TriState.DEFAULT);
        }
    }

    @SubscribeEvent
    public void onInteractAt(PlayerInteractEvent.EntityInteractSpecific event) {
        Player player = event.getEntity();
        if (!event.getLevel().isClientSide() && !player.isSpectator()
                && rightClick(ClickContext.entity(player, event.getHand(), event.getTarget()), true) == Result.FAIL) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
        }
    }

    @SubscribeEvent
    public void onInteract(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        if (!event.getLevel().isClientSide() && !player.isSpectator()
                && rightClick(ClickContext.entity(player, event.getHand(), event.getTarget()), false) == Result.FAIL) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
        }
    }

    @SubscribeEvent
    public void onItemUse(PlayerInteractEvent.RightClickItem event) {
        if (!event.getLevel().isClientSide() && denyItemUse(event.getEntity(), event.getHand())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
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
    private Result rightClick(ClickContext click, boolean specific) {
        List<RightClickRule> rules = RulesManager.getFilteredRightClickRules(click.getWorld());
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
        return result;
    }

    private boolean denyItemUse(Player player, InteractionHand hand) {
        RightClick last = rightClicks.get(player);
        return last != null && last.recent(player) && last.hand == hand && last.result == Result.FAIL;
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
