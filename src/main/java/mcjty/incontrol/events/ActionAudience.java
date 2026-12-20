package mcjty.incontrol.events;

import mcjty.incontrol.areas.Area;
import mcjty.incontrol.areas.AreaSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.function.Consumer;

@FunctionalInterface
interface ActionAudience {

    ActionAudience ACTOR = (level, actor, send) -> {
        if (actor instanceof ServerPlayer player) {
            send.accept(player);
        }
    };

    void forEach(ServerLevel level, @Nullable Entity actor, Consumer<ServerPlayer> send);

    static ActionAudience parse(String to) {
        return switch (to) {
            case "actor" -> ACTOR;
            case "all" -> (level, actor, send) -> level.getServer().getPlayerList().getPlayers().forEach(send);
            case "dimension" -> (level, actor, send) -> level.players().forEach(send);
            default -> {
                if (!to.startsWith("area:")) {
                    throw new IllegalArgumentException("Unknown audience '" + to + "'. Expected actor, all, dimension or area:<name>");
                }
                Area area = AreaSystem.getArea(to.substring("area:".length()));
                if (area == null) {
                    throw new IllegalArgumentException("Unknown area in audience '" + to + "'. Check areas.json");
                }
                yield (level, actor, send) -> {
                    ServerLevel world = level.getServer().getLevel(area.dimension());
                    if (world != null) {
                        for (ServerPlayer player : world.players()) {
                            BlockPos pos = player.blockPosition();
                            if (area.isInArea(pos.getX(), pos.getY(), pos.getZ())) {
                                send.accept(player);
                            }
                        }
                    }
                };
            }
        };
    }
}
