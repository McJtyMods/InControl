package mcjty.incontrol.rules;

import mcjty.incontrol.InControl;
import mcjty.incontrol.platform.RuleEvents.MobSpawnEvent.SpawnPlacementCheck.Result;
import mcjty.incontrol.platform.RuleEvents.PlayerInteractEvent;
import mcjty.incontrol.platform.RuleEvents.TriState;
import mcjty.incontrol.tools.varia.Tools;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class ClickEvents {

    // Leave room for adjacent packets to cross a tick boundary. Vanilla
    // waits four client ticks before starting the next use.
    private static final int FOLLOW_UP_TICKS = 2;
    private final Map<Player, RightClick> rightClicks = new WeakHashMap<>();

    public void register() {
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
            if (level.isClientSide() || player.isSpectator() || !player.canInteractWithBlock(pos, 1.0)) {
                return InteractionResult.PASS;
            }
            ClickContext click = new ClickContext(player, InteractionHand.MAIN_HAND, pos, null);
            return apply(RulesManager.getFilteredLeftClickRules(level), click) == Result.FAIL ? InteractionResult.FAIL : InteractionResult.PASS;
        });
        AttackEntityCallback.EVENT.register((player, level, hand, target, hit) -> {
            if (level.isClientSide() || player.isSpectator()) {
                return InteractionResult.PASS;
            }
            ClickContext click = ClickContext.entity(player, InteractionHand.MAIN_HAND, target);
            return apply(RulesManager.getFilteredLeftClickRules(level), click) == Result.FAIL ? InteractionResult.FAIL : InteractionResult.PASS;
        });
        UseEntityCallback.EVENT.register((player, level, hand, target, hit) -> {
            if (level.isClientSide() || player.isSpectator()) {
                return InteractionResult.PASS;
            }
            Result result = rightClick(ClickContext.entity(player, hand, target), hit != null);
            return result == Result.FAIL ? InteractionResult.CONSUME : InteractionResult.PASS;
        });
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (!level.isClientSide() && denyItemUse(player, hand)) {
                return InteractionResultHolder.consume(player.getItemInHand(hand));
            }
            return InteractionResultHolder.pass(player.getItemInHand(hand));
        });
    }

    public void onRightClickEvent(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        Result result = rightClick(ClickContext.block(event), false);
        if (result == Result.FAIL) {
            event.setCanceled(true);
            event.setUseBlock(TriState.FALSE);
        } else if (result != null) {
            event.setUseBlock(result == Result.SUCCEED ? TriState.TRUE : TriState.DEFAULT);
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
