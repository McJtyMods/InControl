package mcjty.incontrol.events;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

record EffectTarget(@Nullable ActionAudience audience, Location at) {

    enum Location {
        ORIGIN, ACTOR, RECIPIENT
    }

    @FunctionalInterface
    interface Effect {

        void send(ServerLevel level, Vec3 pos, @Nullable ServerPlayer recipient);
    }

    static EffectTarget parse(ActionOptions options) {
        ActionAudience audience = options.fields().has("to") ? ActionAudience.parse(options.string("to")) : null;
        Location at = audience == null ? Location.ORIGIN : Location.RECIPIENT;
        if (options.fields().has("at")) {
            at = switch (options.string("at")) {
                case "origin" -> Location.ORIGIN;
                case "actor" -> Location.ACTOR;
                case "recipient" -> Location.RECIPIENT;
                default -> throw new IllegalArgumentException("Expected origin, actor or recipient for " + options.action() + ".at");
            };
        }
        if (at == Location.RECIPIENT && audience == null) {
            throw new IllegalArgumentException(options.action() + " at recipient requires a 'to' audience");
        }
        return new EffectTarget(audience, at);
    }

    void deliver(ServerLevel level, BlockPos origin, @Nullable Entity actor, Effect effect) {
        if (at == Location.RECIPIENT && audience != null) {
            audience.forEach(level, actor, player -> effect.send(player.serverLevel(), player.position(), player));
            return;
        }
        ServerLevel world;
        Vec3 pos;
        if (at == Location.ACTOR) {
            // A player leaving an area may already be in another dimension.
            if (actor == null || !(actor.level() instanceof ServerLevel actorLevel)) {
                return;
            }
            world = actorLevel;
            pos = actor.position();
        } else {
            world = level;
            pos = Vec3.atCenterOf(origin);
        }
        if (audience == null) {
            effect.send(world, pos, null);
        } else {
            audience.forEach(level, actor, player -> {
                if (player.level() == world) {
                    effect.send(world, pos, player);
                }
            });
        }
    }
}
