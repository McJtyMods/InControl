package mcjty.incontrol.areas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class AreaPreview {

    public static final int RANGE = 64;
    private static final DustParticleOptions DUST = new DustParticleOptions(new Vector3f(0.1f, 1, 1), 1.5f);
    private static final Map<UUID, AreaPreview> ACTIVE = new HashMap<>();

    private final Area area;
    private final VoxelShape shape;
    private long ticksLeft;
    private BlockPos lastPosition;
    private List<Vec3> points;

    private AreaPreview(Area area, VoxelShape shape, int seconds) {
        this.area = area;
        this.shape = shape;
        ticksLeft = seconds * 20L;
    }

    public static boolean start(ServerPlayer player, Area area, int seconds) {
        VoxelShape shape = AreaOutline.shape(area);
        if (shape.isEmpty()) {
            return false;
        }
        ACTIVE.put(player.getUUID(), new AreaPreview(area, shape, seconds));
        return true;
    }

    public static void stop(ServerPlayer player) {
        ACTIVE.remove(player.getUUID());
    }

    public static void clear() {
        ACTIVE.clear();
    }

    public static void tick(MinecraftServer server) {
        if (!ACTIVE.isEmpty()) {
            ACTIVE.entrySet().removeIf(entry -> {
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                AreaPreview preview = entry.getValue();
                if (player == null || player.level().dimension() != preview.area.dimension()) {
                    return true;
                }
                if (preview.ticksLeft % 10 == 0) {
                    preview.draw(player);
                }
                return --preview.ticksLeft == 0;
            });
        }
    }

    private void draw(ServerPlayer player) {
        if (!player.blockPosition().equals(lastPosition)) {
            lastPosition = player.blockPosition();
            points = AreaOutline.points(shape, lastPosition);
        }
        for (Vec3 point : points) {
            player.serverLevel().sendParticles(player, DUST, true, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
    }
}
