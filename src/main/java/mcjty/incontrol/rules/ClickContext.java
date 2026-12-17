package mcjty.incontrol.rules;

import mcjty.incontrol.tools.rules.IEventQuery;
import mcjty.incontrol.tools.rules.RuleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;

public record ClickContext(Player player, InteractionHand hand, BlockPos pos, @Nullable Entity target)
        implements RuleBase.EventGetter {

    public static ClickContext block(PlayerInteractEvent event) {
        return new ClickContext(event.getEntity(), event.getHand(), event.getPos(), null);
    }

    public static ClickContext entity(Player player, InteractionHand hand, Entity target) {
        return new ClickContext(player, hand, target.blockPosition(), target);
    }

    public ItemStack stack() {
        return player.getItemInHand(hand);
    }

    @Override
    public LivingEntity getEntityLiving() {
        // Block actions have always affected the clicking player.
        return target == null ? player : target instanceof LivingEntity living ? living : null;
    }

    @Override
    public Player getPlayer() {
        return player;
    }

    @Override
    public Level getWorld() {
        return player.level();
    }

    @Override
    public BlockPos getPosition() {
        return pos;
    }

    static final IEventQuery<ClickContext> QUERY = new IEventQuery<>() {
        @Override
        public Level getWorld(ClickContext click) {
            return click.getWorld();
        }

        @Override
        public BlockPos getPos(ClickContext click) {
            return click.pos;
        }

        @Override
        public BlockPos getValidBlockPos(ClickContext click) {
            return click.pos;
        }

        @Override
        public int getY(ClickContext click) {
            return click.pos.getY();
        }

        @Override
        public Entity getEntity(ClickContext click) {
            return click.target == null ? click.player : click.target;
        }

        @Override
        public DamageSource getSource(ClickContext click) {
            return null;
        }

        @Override
        public Entity getAttacker(ClickContext click) {
            return null;
        }

        @Override
        public Player getPlayer(ClickContext click) {
            return click.player;
        }

        @Override
        public ItemStack getItem(ClickContext click) {
            return click.stack();
        }
    };
}
