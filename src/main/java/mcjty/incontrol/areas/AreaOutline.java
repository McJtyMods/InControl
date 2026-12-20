package mcjty.incontrol.areas;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

import static mcjty.incontrol.areas.AreaPreview.RANGE;

class AreaOutline {

    static final int MAX_PARTICLES = 256;

    static VoxelShape shape(Area area) {
        BlockPos center = area.center();
        if (!area.isInArea(center.getX(), center.getY(), center.getZ())) {
            return Shapes.empty();
        }
        if (area.type() == Area.Type.BOX) {
            return box(center, area.dimx(), area.dimy(), area.dimz());
        }

        // Area divides the squared distances as integers before adding them. Each axis
        // contributes zero below r, and at most one axis can contribute one (below sqrt(2)*r).
        double x = Math.abs((double) area.dimx());
        double y = Math.abs((double) area.dimy());
        double z = Math.abs((double) area.dimz());
        double innerY = area.type() == Area.Type.CYLINDER ? y : y - 1;
        VoxelShape horizontal = Shapes.or(
                box(center, outerRadius(x), innerY, z - 1),
                box(center, x - 1, innerY, outerRadius(z)));
        return area.type() == Area.Type.CYLINDER ? horizontal
                : Shapes.or(horizontal, box(center, x - 1, outerRadius(y), z - 1));
    }

    private static double outerRadius(double radius) {
        return Math.ceil(Math.sqrt(2) * radius) - 1;
    }

    private static VoxelShape box(BlockPos center, double x, double y, double z) {
        // Both extreme blocks are inside. Draw their outside faces.
        return Shapes.box(-x, -y, -z, x + 1, y + 1, z + 1).move(center.getX(), center.getY(), center.getZ());
    }

    static List<Vec3> points(VoxelShape shape, BlockPos position) {
        Vec3 viewer = Vec3.atCenterOf(position);
        List<Edge> edges = new ArrayList<>();
        Shapes.DoubleLineConsumer collect = (x1, y1, z1, x2, y2, z2) ->
                addNearby(edges, viewer, new Vec3(x1, y1, z1), new Vec3(x2, y2, z2));
        shape.forAllEdges(collect);

        // Keep the crossing visible even if the top and bottom are buried or out of range.
        AABB bounds = shape.bounds();
        if (viewer.y > bounds.minY && viewer.y < bounds.maxY) {
            VoxelShape below = Shapes.box(bounds.minX, bounds.minY, bounds.minZ, bounds.maxX, viewer.y, bounds.maxZ);
            Shapes.joinUnoptimized(shape, below, BooleanOp.AND).forAllEdges((x1, y1, z1, x2, y2, z2) -> {
                if (y1 == viewer.y && y2 == viewer.y) {
                    collect.consume(x1, y1, z1, x2, y2, z2);
                }
            });
        }

        // Reserve one point per visible edge, then distribute the rest by length.
        double total = edges.stream().mapToDouble(Edge::length).sum();
        List<Vec3> points = new ArrayList<>();
        for (Edge edge : edges) {
            int budget = 1 + (int) ((MAX_PARTICLES - edges.size()) * edge.length() / total);
            int count = Math.min(budget, (int) Math.ceil(edge.length() * 2));
            for (int i = 0; i < count; i++) {
                points.add(edge.start.lerp(edge.end, (i + 0.5) / count));
            }
        }
        return points;
    }

    private static void addNearby(List<Edge> edges, Vec3 viewer, Vec3 start, Vec3 end) {
        // Clip the line to the viewing sphere before sampling, even for world-sized areas.
        Vec3 axis = end.subtract(start).normalize();
        double along = viewer.subtract(start).dot(axis);
        Vec3 nearest = start.add(axis.scale(along));
        double remaining = RANGE * RANGE - nearest.distanceToSqr(viewer);
        if (remaining <= 0) {
            return;
        }
        double reach = Math.sqrt(remaining);
        double from = Math.max(0, along - reach);
        double to = Math.min(start.distanceTo(end), along + reach);
        if (from < to) {
            edges.add(new Edge(start.add(axis.scale(from)), start.add(axis.scale(to))));
        }
    }

    private record Edge(Vec3 start, Vec3 end) {

        double length() {
            return start.distanceTo(end);
        }
    }
}
