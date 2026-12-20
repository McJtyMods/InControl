package mcjty.incontrol.areas;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AreaOutlineTest {

    private static final BlockPos CENTER = new BlockPos(-64, 72, -5);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void outlineMatchesTheBlocksUsedByAreaRulesIncludingIntegerRounding() {
        for (Area.Type type : Area.Type.values()) {
            Area area = new Area(Level.OVERWORLD, "test", type, CENTER, 6, 2, 4);
            List<AABB> boxes = AreaOutline.shape(area).toAabbs();
            for (BlockPos pos : BlockPos.betweenClosed(CENTER.offset(-10, -5, -8), CENTER.offset(10, 5, 8))) {
                Vec3 middle = Vec3.atCenterOf(pos);
                boolean inside = boxes.stream().anyMatch(box -> box.contains(middle));
                assertEquals(area.isInArea(pos.getX(), pos.getY(), pos.getZ()), inside, () -> type + " at " + middle);
            }
        }
    }

    @Test
    void zeroWidthBoxIncludesOneColumnButZeroRadiusCurvesAreEmpty() {
        Area column = new Area(Level.OVERWORLD, "column", Area.Type.BOX, CENTER, 0, 2, 0);
        assertEquals(new AABB(-64, 70, -5, -63, 75, -4), AreaOutline.shape(column).bounds());
        for (Area.Type type : List.of(Area.Type.SPHERE, Area.Type.CYLINDER)) {
            assertTrue(AreaOutline.shape(new Area(Level.OVERWORLD, "empty", type, CENTER, 0, 2, 4)).isEmpty());
        }
    }

    @Test
    void largeAreasShowNearbyCrossingsWithoutSamplingDistantEdges() {
        Area area = new Area(Level.OVERWORLD, "large", Area.Type.BOX, BlockPos.ZERO, 1000000, 200, 1000000);
        var shape = AreaOutline.shape(area);
        assertTrue(AreaOutline.points(shape, BlockPos.ZERO).isEmpty());
        BlockPos viewer = new BlockPos(1000000, 64, 0);
        List<Vec3> points = AreaOutline.points(shape, viewer);
        assertFalse(points.isEmpty());
        assertTrue(points.size() <= AreaOutline.MAX_PARTICLES);
        for (Vec3 point : points) {
            assertEquals(1000001, point.x);
            assertEquals(64.5, point.y);
            assertTrue(point.distanceTo(Vec3.atCenterOf(viewer)) <= AreaPreview.RANGE);
        }
    }

    @Test
    void particleLimitKeepsBothEndsOfALargeOutlineVisible() {
        Area area = new Area(Level.OVERWORLD, "wide", Area.Type.BOX, CENTER, 28, 28, 28);
        List<Vec3> points = AreaOutline.points(AreaOutline.shape(area), CENTER);
        assertTrue(points.size() <= AreaOutline.MAX_PARTICLES);
        assertTrue(points.stream().anyMatch(point -> point.y == 44));
        assertTrue(points.stream().anyMatch(point -> point.y == 101));
    }
}
