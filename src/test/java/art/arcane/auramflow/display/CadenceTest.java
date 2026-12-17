package art.arcane.auramflow.display;

import art.arcane.auramflow.FrameMeter;
import art.arcane.auramflow.Settings;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static art.arcane.auramflow.display.Cadence.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class CadenceTest {
    @Test void fasterNativeDoesNotCapOrDelayTheNextFill() {
        var clock = new Cadence();
        clock.configure(120);
        long start = 1_000_000_000L;
        for (int frame = 0; frame < 100; frame++) {
            clock.pair(4_000_000, Settings.Mode.INTERPOLATE, true, 0);
            assertEquals(REAL, clock.choose(start, true, 0));
            assertEquals(0, clock.interpolate(0));
            clock.presented(start, start + 100_000);
            assertEquals(start + clock.period(), clock.deadline());
            start += 4_000_000;
        }
        assertEquals(WAIT, clock.choose(clock.deadline() - 1, false, 0));
        assertEquals(FILL, clock.choose(clock.deadline(), false, clock.period()));
    }

    @ParameterizedTest @ValueSource(ints = {120, 360})
    void fillsEvenFromOneStillFrameAndAfterACut(int refresh) {
        var clock = new Cadence();
        clock.configure(refresh);
        long start = 1_000_000_000L;
        for (int frame = 0; frame < 20; frame++) {
            clock.pair(frame % 5 == 0 ? 0 : 50_000_000L, Settings.Mode.INTERPOLATE, true, 0);
            for (int slot = 0; slot < refresh / 20; slot++) {
                long age = clock.period() * slot;
                assertEquals(slot == 0 ? REAL : FILL, clock.choose(start + age, slot == 0, age));
                clock.presented(start + age, start + age + 200_000);
            }
            start = clock.deadline();
        }
    }

    @Test void layerMotionNeedsContinuousContentAndWrappedHeadings() {
        var map = new Layer.Pose(Layer.Type.MAP, 40, 40, 30, 1, 359, 0);
        assertTrue(new Layer.Pose(Layer.Type.MAP, 40, 40, 30, 1, 1, 0).compatible(map));
        assertFalse(new Layer.Pose(Layer.Type.MAP, 400, 40, 30, 1, 1, 0).compatible(map));
        assertFalse(new Layer.Pose(Layer.Type.MAP, 40, 40, 30, 1, 160, 0).compatible(map));
        assertFalse(map.compatible(map));
        var menu = new Layer.Pose(Layer.Type.MENU, 0, 0, 1, .75f, 0, 0);
        assertFalse(menu.compatible(map));
        var later = new Layer.Pose(Layer.Type.MENU, 0, 0, 1, .55f, 0, 0);
        assertTrue(later.compatible(menu));
        assertFalse(menu.compatible(later));
    }

    @Test void overloadReducesCostWithoutSuspendingGeneration() {
        var load = new LoadControl();
        load.observe(1, 8, 5, false);
        assertEquals(LoadControl.Tier.FULL, load.tier(2));
        load.observe(3, 8, 1, true);
        assertEquals(LoadControl.Tier.LIGHT, load.tier(4));
        for (int sample = 5; sample < 20; sample++) load.observe(sample, 8, 10, true);
        assertEquals(LoadControl.Tier.LIGHT, load.tier(100));
        assertEquals(LoadControl.Tier.FULL, load.tier(500_000_020));
    }

    @Test void onlyBlendMotionNotAlreadyPredicted() {
        var clock = new Cadence();
        clock.configure(120);
        clock.pair(50_000_000, Settings.Mode.AUTO, false, .6f);
        assertEquals(-.2f, clock.interpolate(0), .0001f);
        clock.blended(-.2f);
        assertEquals(0, clock.interpolate(clock.period()));
        clock.pair(50_000_000, Settings.Mode.INTERPOLATE, false, 1.05f);
        assertEquals(0, clock.interpolate(0));
        clock.pair(50_000_000, Settings.Mode.INTERPOLATE, false, 0);
        assertEquals(-.75f, clock.interpolate(0));
        assertEquals(0, clock.interpolate(Cadence.STALL));
        clock.pair(0, Settings.Mode.PREDICT, false, 0);
        assertEquals(0, clock.predict(clock.period()));
    }

    @Test void stationarySceneUsesTheWholePairEvenOnPerformance() {
        var clock = new Cadence();
        clock.configure(120);
        clock.pair(50_000_000, Settings.Mode.PREDICT, true, 0);
        for (int slot = 0; slot < 5; slot++) {
            float phase = clock.interpolate(slot * clock.period());
            assertEquals((slot - 5) / 6f, phase, .0001f);
            clock.blended(phase);
        }
        assertTrue(clock.interpolate(5 * clock.period()) > -1f / 6);
        assertEquals(0, clock.interpolate(Cadence.STALL));
    }

    @Test void shortStationaryGapDoesNotLeaveTheNextLongGapEmpty() {
        var clock = new Cadence();
        clock.configure(120);
        clock.pair(50_000_000, Settings.Mode.PREDICT, true, 0);
        for (int cycle = 0; cycle < 10; cycle++) {
            clock.pair(10_000_000, Settings.Mode.PREDICT, true, 0);
            float previous = -1;
            for (int slot = 0; slot < 11; slot++) {
                float phase = clock.interpolate(slot * clock.period());
                assertTrue(phase > previous && phase < 0);
                clock.blended(phase);
                previous = phase;
            }
            assertEquals(0, clock.interpolate(125_000_000));
            clock.pair(90_000_000, Settings.Mode.PREDICT, true, 0);
        }
        clock.pair(0, Settings.Mode.PREDICT, true, 0);
        assertEquals(0, clock.interpolate(0));
        clock.pair(50_000_000, Settings.Mode.PREDICT, false, 0);
        assertEquals(0, clock.interpolate(0));
    }

    @Test void interpolationReservesOneSlotForEveryRealArrival() {
        var clock = new Cadence();
        clock.configure(120);
        int count = 0;
        for (int frame = 0; frame < 80; frame++) {
            clock.pair(12_500_000, Settings.Mode.INTERPOLATE, false, 0);
            if (clock.interpolate(0) < 0) count++;
        }
        assertEquals(40, count);
    }

    @Test void yawTakesTheShortPathAndHistoryBreaksOnCuts() {
        assertEquals(2, View.delta(359, 1));
        assertEquals(-2, View.delta(1, 359));
        var projection = new Matrix4f().perspective(1.2f, 16f / 9f, 0.05f, 512);
        var before = new View(1, 1, 359, 0, 359, 0, 0, 0, 0, projection);
        var after = new View(16_000_001, 1, 1, 0, 1, 0, 0, 0, 0, projection);
        assertTrue(after.continuous(before));
        assertTrue(after.sourceFromTarget(before, 0.5f).transformProject(new org.joml.Vector3f()).x > 0);
        assertFalse(new View(2, 2, 1, 0, 1, 0, 0, 0, 0, projection).continuous(before));
        assertFalse(new View(2, 1, 1, 0, 1, 0, 30, 0, 0, projection).continuous(before));
        assertFalse(new View(2, 1, 90, 0, 90, 0, 0, 0, 0, projection).continuous(before));
    }

    @Test void idleCameraSwayKeepsSceneInterpolationButSlowPlayerTurnsDoNot() {
        var projection = new Matrix4f().perspective(1.2f, 1.6f, .05f, 512);
        var prior = new View(1, 1, -8, 12, -8, 12, 3.5, 125, -22.5, projection);
        var sway = new View(50_000_001, 1, -7.99f, 12.02f, -8, 12, 3.5, 125, -22.5, projection);
        assertTrue(sway.idleSway(prior, 1200));
        assertFalse(new View(2, 1, -7.99f, 12.02f, -7.99f, 12, 3.5, 125, -22.5, projection).idleSway(prior, 1200));
        assertFalse(new View(2, 1, -7.99f, 12.02f, -8, 12, 3.52, 125, -22.5, projection).idleSway(prior, 1200));
        assertFalse(new View(2, 1, -7.5f, 12, -8, 12, 3.5, 125, -22.5, projection).idleSway(prior, 1200));
    }

    @Test void widePlayerTurnsKeepMotionButCameraCutsBreakHistory() {
        var projection = new Matrix4f().perspective((float)Math.toRadians(110), 16f / 9f, .05f, 512);
        var before = new View(1, 1, 350, 0, 350, 0, 0, 0, 0, projection);
        var flick = new View(50_000_001, 1, 40, 35, 40, 35, 0, 0, 0, projection);
        assertTrue(flick.continuous(before));
        assertFalse(new View(50_000_001, 1, 40, 35, 350, 0, 0, 0, 0, projection).continuous(before));
        assertFalse(new View(50_000_001, 1, 40, 35, 40, 35, 4, 0, 0, projection).continuous(before));
        assertFalse(new View(50_000_001, 1, 40, 35, 40, 35, 0, 0, 0, new Matrix4f()).continuous(before));
        var blend = flick.fastTurn(before, -.5f, 1080, 96, 100);
        var first = flick.fastTurn(before, .25f, 1080, 96, 100);
        var third = flick.fastTurn(before, .75f, 1080, 96, 100);
        assertTrue(blend.yaw() < 0 && blend.pitch() < 0);
        assertTrue(first.yaw() > 0 && first.pitch() > 0);
        assertEquals(3 * first.yaw(), third.yaw(), .0001);
        assertTrue(Math.hypot(third.yaw(), third.pitch()) < 15);
    }

    @Test void lateMouseAimOnlyMovesItsOwnSnapshotAndRespectsClamps() {
        var projection = new Matrix4f().perspective(1.2f, 1.6f, .05f, 512);
        var frame = new View(1, 1, 359, 89, 359, 89, 0, 0, 0, projection);
        var next = new View(50_000_001, 1, 1, 90, 1, 90, 0, 0, 0, projection);
        var input = new View.Look(frame, 1, 90);
        assertNull(input.preview(next, .5f, 1080, 96, 100));
        assertNull(input.preview(frame, .5f, 1080, 96, 0));
        var preview = input.preview(frame, .2f, 1080, 96, 100);
        assertTrue(preview.yaw() > 0 && preview.yaw() < 2);
        assertEquals(new View.Turn(2, 1), input.preview(frame, 1.2f, 1080, 96, 100));
        assertEquals(1, input.preview(frame, 1, 1080, 96, 125).pitch());
        assertTrue(input.preview(frame, 1, 1080, 4, 100).yaw() < preview.yaw());
        assertTrue(new View.Look(frame, 330, 89).preview(frame, .2f, 1080, 96, 100).yaw() < 0);
        assertNull(next.fastTurn(frame, .5f, 1080, 96, 100));
    }

    @ParameterizedTest
    @ValueSource(ints = {15, 20, 25, 27, 30, 45, 50, 60, 80, 90, 120, 144, 240})
    void tracksSlotsWithFreshRealPriority(int rate) {
        var clock = new Cadence();
        clock.configure(120);
        int previous = -1, reals = 0, fills = 0;
        for (int slot = 0; slot < 1200; slot++) {
            long now = 1_000_000_000L + slot * clock.period();
            int source = slot * rate / 120;
            var action = clock.choose(now, source > previous, 0);
            assertEquals(source > previous ? REAL : FILL, action);
            if (action == REAL) reals++; else fills++;
            clock.presented(now, now + 500_000);
            previous = source;
        }
        assertEquals(10 * Math.min(rate, 120), reals);
        assertEquals(10 * Math.max(120 - rate, 0), fills);
    }

    @ParameterizedTest
    @ValueSource(ints = {120, 360})
    void fillsThroughRateChangesOnEveryPreset(int refresh) {
        int[] rates = {45, 54, 72, 90, 80, 63, 50, 27, 20, 15, 20, 45, 60};
        for (Settings.Mode mode : Settings.Mode.values()) {
            var clock = new Cadence();
            clock.configure(refresh);
            long arrival = 1_000_000_000L, lastReal = arrival, submitted = arrival;
            float prediction = 0;
            boolean held = false;
            int source = 0, reals = 0, fills = 0;
            for (int slot = 0; slot < refresh * 10; slot++) {
                long now = 1_000_000_000L + slot * clock.period();
                if (!held && now >= arrival) {
                    long gap = arrival - submitted;
                    clock.pair(gap == 0 ? 1_000_000_000L / rates[0] : gap, mode, false, prediction);
                    submitted = arrival;
                    arrival += 1_000_000_000L / rates[source++ % rates.length];
                    held = true;
                }
                assertEquals(held ? REAL : FILL, clock.choose(now, held, now - submitted));
                if (held) {
                    float phase = clock.interpolate(now - submitted);
                    if (phase < 0 && now < arrival) {
                        assertTrue(phase > -1);
                        clock.blended(phase);
                        fills++;
                    } else {
                        held = false;
                        lastReal = now;
                        prediction = 0;
                        reals++;
                    }
                } else {
                    float phase = clock.predict(now - lastReal);
                    assertTrue(phase > prediction && phase < 2);
                    prediction = phase;
                    fills++;
                }
                clock.presented(now, now + 500_000);
            }
            assertEquals(refresh * 10, reals + fills);
            assertEquals(source, reals + (held ? 1 : 0));
            assertTrue(reals > 350 && reals < 450);
        }
    }

    @Test void neverBurstsOrExtrapolatesThroughStalls() {
        var clock = new Cadence();
        clock.configure(120);
        long start = 4_000_000_000L;
        clock.presented(start, start);
        assertEquals(WAIT, clock.choose(start + 100_000, true, 0));
        assertEquals(FILL, clock.choose(start + 90_000_000, false, 90_000_000));
        assertEquals(IDLE, clock.choose(start + Cadence.STALL, false, Cadence.STALL));
        assertEquals(REAL, clock.choose(start + Cadence.STALL, true, Cadence.STALL));
        clock.presented(start + 90_000_000, start + 91_000_000);
        assertEquals(WAIT, clock.choose(start + 92_000_000, false, 2_000_000));
        assertEquals(FILL, clock.choose(clock.deadline(), false, 0));
        clock.configure(90);
        assertEquals(REAL, clock.choose(clock.deadline(), true, 0));
    }

    @Test void ignoresRepeatsAndExpiresOldSubmissions() {
        var meter = new FrameMeter();
        for (int frame = 0; frame < 5000; frame++) meter.swapped(frame * 10_000_000L, FrameMeter.Kind.REAL);
        meter.swapped(50_000_000_000L, FrameMeter.Kind.GENERATED);
        meter.swapped(50_001_000_000L, FrameMeter.Kind.REPEAT);
        var rates = meter.rates(50_001_000_000L, 1000);
        assertEquals(new FrameMeter.Rates(99, 1, 1), rates);
        assertEquals(100, rates.total());
        assertEquals(101, rates.swaps());
        assertEquals(0, meter.rates(51_001_000_000L, 1000).total());
    }
}
