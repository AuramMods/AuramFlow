package art.arcane.auramflow.display;

import art.arcane.auramflow.Settings;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HandMotionTest {
    private final Settings settings = new Settings();

    @Test void accelerationNeedsContinuousSamplesAtComparableIntervals() {
        assertEquals(1.5f, HandMotion.ratio(21, 21, 20, 30));
        assertEquals(0, HandMotion.ratio(20, 21, 20, 30));
        assertEquals(0, HandMotion.ratio(21, 21, 0, 5));
        assertEquals(0, HandMotion.ratio(21, 21, 10, 45));
        assertEquals(0, HandMotion.ratio(21, 21, 45, 10));
    }

    private Snapshot frame(int id, int main, int off) {
        var frame = new Snapshot();
        frame.settings = settings;
        frame.id = id;
        frame.surface = id;
        frame.hands = new Snapshot.Hands(main, off);
        frame.view = new View(id * 50_000_000L, 1, 0, 0, 0, 0, 0, 0, 0, new Matrix4f());
        return frame;
    }

    @Test void bareHandAndSingleItemCanCrossCenterWhileDualWieldSeparatesSides() {
        assertEquals(1, frame(2,0,0).handGroups(frame(1,0,0)));
        assertEquals(1, frame(2,4,0).handGroups(frame(1,4,0)));
        assertEquals(2, frame(2,4,5).handGroups(frame(1,4,5)));
    }

    @Test void changingEquipmentAndHiddenHandsDoNotReuseTheOldPose() {
        var prior = frame(1,4,5);
        assertEquals(0, frame(2,6,5).handGroups(prior));
        assertEquals(0, frame(2,4,0).handGroups(prior));
        prior.hands = null;
        assertEquals(0, frame(2,4,5).handGroups(prior));
    }

    @Test void motionNeedsTwoConsecutiveCompatibleShaderMasksAndAnEnabledSwitch() {
        var prior = frame(1,4,0);
        var current = frame(2,4,0);
        assertEquals(0, current.handGroups(null));
        assertEquals(0, frame(3,4,0).handGroups(prior));
        prior.surface = 0;
        assertEquals(0, current.handGroups(prior));
        prior.surface = 1;
        prior.pipeline = 7;
        assertEquals(0, current.handGroups(prior));
        prior.pipeline = 0;
        settings.hands = false;
        assertEquals(0, current.handGroups(prior));
    }
}
