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
    @ParameterizedTest @ValueSource(ints = {120, 144, 165, 240, 360})
    void unfinishedOffersDoNotDelayFillsOrAccumulateCatchupWork(int hz) {
        var clock = new Cadence();
        clock.configure(hz);
        long period = clock.period();
        long now = 1_000_000_000L;
        for (int slot = 0; slot < 90; slot++) {
            boolean ready = slot % 6 == 0;
            assertEquals(ready ? REAL : FILL, clock.choose(now, ready, slot % 6 * period));
            clock.completed(now, now - clock.lead(), now, now + 1, period / 3, false);
            now += period;
            assertEquals(now, clock.deadline());
            assertTrue(clock.lead() > 0 && clock.lead() <= period / 3);
            assertEquals(WAIT, clock.choose(clock.wake() - 1, true, 0));
        }
        assertEquals(0, clock.misses());
        clock.completed(now, now, now, now + 3 * period, period, true);
        assertEquals(3, clock.misses());
        assertTrue(clock.pacedSwap());
        assertTrue(clock.deadline() >= now + 3 * period + period / 2);
        assertEquals(IDLE, clock.choose(now + Cadence.STALL, false, Cadence.STALL));
        assertEquals(REAL, clock.choose(now + Cadence.STALL, true, Cadence.STALL));
        clock.configure(hz + 1);
        assertEquals(0, clock.lead());
        assertFalse(clock.pacedSwap());
    }

    @Test void persistentPressureBacksOffThenRecovers() {
        var load = new LoadControl();
        for (long now : new long[]{1, 2, 500_000_003, 500_000_004}) load.observe(now, 10, 9, false);
        assertEquals(LoadControl.Tier.LIGHT, load.tier(1_200_000_000));
        assertEquals("gpu", load.reason(1_200_000_000));
        for (int step = 1; step < 20; step++) load.observe(1_300_000_000 + step, 10, 1, false);
        assertEquals(LoadControl.Tier.FULL, load.tier(1_600_000_000));
    }

    @Test void fasterNativeDoesNotCapOrDelayTheNextFill() {
        var clock = new Cadence();
        clock.configure(120);
        long start = 1_000_000_000L;
        for (int frame = 0; frame < 100; frame++) {
            clock.pair(4_000_000);
            assertEquals(REAL, clock.choose(start, true, 0));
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
            clock.pair(frame % 5 == 0 ? 0 : 50_000_000L);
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

    private static View view(long time, float yaw) {
        return new View(time, 1, yaw, 0, yaw, 0, 0, 0, 0,
                new Matrix4f().perspective((float)Math.toRadians(110), 16f / 9f, .05f, 512));
    }

    @ParameterizedTest @ValueSource(ints = {120, 144, 165, 240, 360})
    void steadyRotationTracksTimeAcrossJitterSkippedSourcesAndWrap(int refresh) {
        long period = Math.round(1e9 / refresh);
        for (float rate : new float[]{.01f, 1f, -1f}) {
            var path = new Trajectory();
            long start = 1_000_000_000L;
            View prior = view(start - 50_000_000L, 176 - rate * 50);
            View current = view(start, 176);
            long next = start + 50_000_000L;
            path.pair(current, prior, start, period, Settings.Mode.AUTO);
            float last = 0;
            for (int slot = 0; slot < refresh; slot++) {
                long now = start + slot * period;
                if (now >= next) {
                    prior = current;
                    current = view(next, (176 + (next - start) / 1e6f * rate) % 360);
                    next += slot % 4 == 1 ? 56_000_000 : 47_000_000;
                    path.pair(current, prior, current.time(), period, Settings.Mode.AUTO);
                }
                var pose = path.evaluate(current, prior, now, 100, null, false);
                float yaw = current.yaw() + pose.applied().yaw();
                if (slot != 0) assertEquals(rate * period / 1e6f, View.delta(last, yaw), .001f);
                last = yaw;
            }
        }
    }

    @ParameterizedTest @ValueSource(ints = {720, 960, 1440, 2160})
    void landmarkCrossesPredictionToInterpolationWithoutTravelClamp(int height) {
        var path = new Trajectory();
        var before = view(950_000_000, -50);
        var first = view(1_000_000_000, 0);
        var second = view(1_050_000_000, 50);
        long period = 8_333_333;
        path.pair(first, before, first.time(), period, Settings.Mode.AUTO);
        double focal = height * .5 * first.projection().m11();
        for (int slot = 0; slot < 10; slot++) {
            if (slot == 6) path.pair(second, first, second.time(), period, Settings.Mode.AUTO);
            var source = slot < 6 ? first : second;
            var motion = path.evaluate(source, slot < 6 ? before : first, first.time() + slot * period, 100, null, false);
            double sourceEdge = Math.tan(Math.toRadians(30 - source.yaw())) * first.projection().m00();
            var target = source.sourceFromTarget(motion.applied()).invert()
                    .transformProject(new org.joml.Vector3f((float)sourceEdge, 0, 0));
            double expected = focal * Math.tan(Math.toRadians(30 - (slot - 1) * period / 1e6));
            assertEquals(expected, target.x * height * 8 / 9, .005);
        }
    }

    @Test void boundedPredictionAndTrueReversal() {
        var path = new Trajectory();
        var first = view(1_000_000_000L, 0);
        var second = view(first.time() + 50_000_000, 50);
        var third = view(second.time() + 50_000_000, 40);
        path.pair(second, first, second.time(), 8_333_333, Settings.Mode.PREDICT);
        var prediction = path.evaluate(second, first, second.time() + 42_000_000, 100, null, false);
        assertEquals(42, prediction.applied().yaw(), .001);
        path.pair(third, second, third.time(), 8_333_333, Settings.Mode.AUTO);
        var reverse = path.evaluate(third, second, third.time(), 100, null, false);
        assertTrue(third.yaw() + reverse.applied().yaw() < 92);
        assertTrue(path.evaluate(third, second, third.time() + 190_000_000, 100, null, false).phase() < 1.5);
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
        var blend = flick.turn(before, -.5f);
        var first = flick.turn(before, .25f);
        var third = flick.turn(before, .75f);
        assertTrue(blend.yaw() < 0 && blend.pitch() < 0);
        assertTrue(first.yaw() > 0 && first.pitch() > 0);
        assertEquals(3 * first.yaw(), third.yaw(), .0001);
        assertEquals(37.5f, third.yaw());
    }

    @ParameterizedTest @ValueSource(ints = {1, 4, 16})
    void mouseBatchesKeepMovingAcrossAllSixRefreshes(int events) {
        var path = new Trajectory();
        long start = 1_000_000_000L, gap = 50_000_000L, period = 8_333_333L;
        View before = view(start - gap, 338);
        View.Look look = null;
        float previous = 0;
        for (int frame = 0; frame < 5; frame++) {
            long now = start + frame * gap;
            View current = view(now, (350 + frame * 12) % 360);
            for (int event = 1; event <= events; event++) {
                float yaw = (before.yaw() + 12f * event / events) % 360;
                look = View.Look.processed(before, now - (events - event + 1) * 100_000L, yaw, 0, look);
            }
            path.pair(current, before, now, period, Settings.Mode.AUTO);
            for (int slot = 0; slot < 6; slot++) {
                long deadline = now + period * slot;
                var preview = look.preview(current, before, deadline, 100);
                var pose = path.evaluate(current, before, deadline, 100, preview, false);
                float yaw = current.yaw() + pose.applied().yaw();
                if (frame > 1 || frame == 1 && slot > 0) assertEquals(2, View.delta(previous, yaw), .005f);
                previous = yaw;
            }
            before = current;
        }
    }

    @ParameterizedTest @ValueSource(ints = {120, 360})
    void firstSlowRenderDoesNotPinLaterTurnsToThePreviousFrame(int refresh) {
        long period = Math.round(1e9 / refresh);
        long gap = 50_000_000L, render = 20_000_000L;
        var path = new Trajectory();
        View before = view(1_000_000_000L, 0);
        path.pair(before, null, before.time() + 135_000_000L, period, Settings.Mode.AUTO);
        path.evaluate(before, before, before.time() + 136_000_000L, 100, null, true);
        float previous = 0;
        for (int frame = 0; frame < 10; frame++) {
            View current = view(before.time() + (frame == 0 ? 150_000_000L : gap), before.yaw() + (frame == 0 ? 18 : 6));
            long submitted = current.time() + render;
            path.pair(current, before, submitted, period, Settings.Mode.AUTO);
            for (int slot = 0; slot < refresh / 20; slot++) {
                long deadline = submitted + period * slot;
                var motion = path.evaluate(current, before, deadline, 100, null, false);
                assertEquals(deadline - render - period, motion.time());
                float yaw = current.yaw() + motion.applied().yaw();
                if (slot > 0 || frame > 0) assertEquals(120 * period / 1e9f, View.delta(previous, yaw), .001f);
                previous = yaw;
            }
            before = current;
        }
    }

    @Test void slowingAnAnalogTurnDoesNotKeepAccumulatingOvershoot() {
        var path = new Trajectory();
        long start = 1_000_000_000L, gap = 50_000_000L, period = 8_333_333L;
        View before = view(start - gap, 12);
        float yaw = 0;
        for (int frame = 0; frame < 4; frame++) {
            View current = view(start + gap * frame, 24 + frame);
            path.pair(current, before, current.time(), period, Settings.Mode.AUTO);
            for (int slot = 0; slot < 6; slot++) {
                var pose = path.evaluate(current, before, current.time() + period * slot, 100, null, false);
                yaw = current.yaw() + pose.applied().yaw();
            }
            if (frame == 0) assertEquals(32, yaw, .01);
            else assertEquals(current.yaw() + 2f / 3, yaw, .15);
            before = current;
        }
    }

    @Test void latestProcessedAimSurvivesGpuLagWithoutRepeatingOnHandoff() {
        var older = view(5_000_000, 356);
        var frame = view(25_000_000, 359);
        var input = View.Look.processed(frame, 30_000_000, 1, 89, null);
        var next = new View(50_000_001, 1, 1, 89, 1, 89, 0, 0, 0, frame.projection());
        assertEquals(5, input.preview(older, older, 36_000_000, 100).yaw());
        assertEquals(new View.Turn(2, 89), input.preview(frame, older, 40_000_000, 100));
        assertEquals(90, input.preview(frame, older, 40_000_000, 125).pitch());
        assertEquals(new View.Turn(0, 0), input.preview(next, frame, 60_000_000, 100));
        assertNull(input.preview(frame, older, 40_000_000, 0));
        assertNull(input.preview(frame, older, 240_000_000, 100));
        assertNull(input.preview(view(50_000_001, 20), frame, 70_000_000, 100));
        assertEquals(2, input.preview(frame, older, 225_000_000, 100).yaw());
        assertNull(input.preview(view(225_000_001, 1), frame, 226_000_000, 100));
        var reverse = View.Look.processed(frame, 45_000_000, 350, 0, input);
        assertTrue(reverse.preview(frame, older, 46_000_000, 100).yaw() < -9);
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

    @Test void timingModeControlsWorldDelayNotStationarity() {
        for (var mode : Settings.Mode.values()) {
            var timeline = new Trajectory();
            var first = view(1_000_000_000, 0);
            var second = view(1_050_000_000, 0);
            timeline.pair(second, first, second.time(), 8_000_000, mode);
            var result = timeline.evaluate(second, first, second.time(), 100, null, false);
            assertEquals(switch (mode) {
                case PREDICT -> 0f;
                case AUTO -> -.16f;
                case INTERPOLATE -> -1f;
            }, result.phase(), .00001);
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

    @Test void aReprojectedNewRenderIsNotAnExtraFrame() {
        var meter = new FrameMeter();
        for (int slot = 0; slot < 120; slot++) {
            meter.presented(slot * 1_000_000_000L / 120, FrameMeter.Kind.GENERATED, slot / 2, 0, 0, .5f);
        }
        assertEquals("120 FPS (60r+60g)", meter.rates(999_999_999L).label());
        assertEquals("119 FPS (59r+60g)", meter.rates(1_000_000_000L).label());
    }

    @Test void aQuietSceneStillCountsNewSourcesButNotHolds() {
        var meter = new FrameMeter();
        for (int slot = 0; slot < 120; slot++) {
            meter.presented(slot * 1_000_000_000L / 120, FrameMeter.Kind.REPEAT, slot / 6, 0, 0, 0);
        }
        assertEquals("20 FPS (20r+0g)", meter.rates(999_999_999L).label());
        meter.produce();
        meter.drop();
        meter.failure();
        meter.presented(1_000_000_000L, FrameMeter.Kind.REAL, 21, 0, 0, 0);
        assertEquals("20 FPS (20r+0g)", meter.rates(1_000_000_000L).label());
    }

    @Test void ignoresRepeatsAndExpiresOldSubmissions() {
        var meter = new FrameMeter();
        for (int frame = 0; frame < 5000; frame++) meter.presented(frame * 10_000_000L, FrameMeter.Kind.REAL, frame, 0, 0, 0);
        meter.presented(50_000_000_000L, FrameMeter.Kind.GENERATED, 4999, 0, 0, .5f);
        meter.presented(50_001_000_000L, FrameMeter.Kind.REPEAT, 4999, 0, 0, .5f);
        assertEquals("100 FPS (99r+1g)", meter.rates(50_001_000_000L).label());
        assertEquals(0, meter.rates(51_001_000_000L).total());
    }
}
