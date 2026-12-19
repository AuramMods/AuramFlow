package art.arcane.auramflow.display;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PostSourceTest {
    private static final String CLEAN = "auramPresentationV1 auramInputCleanV1 auramGradeV1\n";

    @Test void optInRequiresBothSides() {
        assertNull(PostSource.resolve(() -> "source", ""));
        assertNull(PostSource.resolve(() -> "", CLEAN));
        assertNull(PostSource.resolve(() -> null, CLEAN));
        var legacy = PostSource.resolve(() -> "source", "auramPresentationV1");
        assertFalse(legacy.clean());
        assertEquals("source", legacy.fragment());
        assertEquals(1f, legacy.scale());
    }

    @Test void followsBlissPixelCentersNotRoundHalfUp() {
        for (String scale : new String[]{"0.50", ".60", "0.75", "0.85", "1.0"}) {
            var source = PostSource.resolve(() -> "source", CLEAN + "const float auramRenderScale = " + scale + ";");
            assertEquals(Float.parseFloat(scale), source.scale());
            assertEquals(source.scale() <= .75f ? 8 : 6, source.motionStep(1279, 719, 6));
            assertEquals(12, source.motionStep(3840, 2160, 12));
            assertTrue(source.fragment().startsWith("#define FLOW_GRADE"));
            for (int width : new int[]{1, 7, 10, 719, 1279, 1708, 3840}) {
                int centers = 0;
                while (centers + .5f < width * Float.parseFloat(scale)) centers++;
                assertEquals(Math.max(1, centers), source.extent(width));
            }
        }
        for (String invalid : new String[]{"", "SCALE_FACTOR", "0.0", "1.5", "-1.0"})
            assertEquals(1f, PostSource.resolve(() -> "fragment", CLEAN + "const float auramRenderScale=" + invalid + ";").scale());
    }
}
