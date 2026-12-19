package art.arcane.auramflow.display;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PlayerShadowTest {
    @Test void projectsReceiversAtDifferentHeightsOntoTheSameCaster() {
        var light = new Matrix4f().lookAt(-3, 4, 2, 0, 0, 0, 0, 1, 0);
        var shadow = PlayerShadow.capture(light, 23_000_000.25, 80, -7.25, 1.8f);
        var view = new View(0, 1, 45, 65, 45, 65, shadow.east() + .05, 81.62, shadow.south(),
                new Matrix4f().perspective((float)Math.toRadians(85), 16f / 9, .05f, 512));
        var projection = shadow.receiverToFeet(view);
        for (float drop : new float[]{1.8f, 2.8f}) {
            var clip = view.projectOffset(drop * .75f - .05f, .18f - drop, drop * -.5f);
            var point = projection.transformPosition(new Vector3f(clip.x, clip.y, clip.w));
            assertEquals(1.35f, point.x, .0001f);
            assertEquals(-.9f, point.z, .0001f);
        }
    }

    @Test void ignoresMissingOrHorizontalLight() {
        assertNull(PlayerShadow.capture(null, 0, 0, 0, 1.8f));
        assertNull(PlayerShadow.capture(new Matrix4f(), 0, 0, 0, 1.8f));
    }
}
