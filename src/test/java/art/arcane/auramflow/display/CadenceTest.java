package art.arcane.auramflow.display;

import art.arcane.auramflow.FrameMeter;
import art.arcane.auramflow.Settings;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Random;

import static art.arcane.auramflow.display.Cadence.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class CadenceTest {
    @ParameterizedTest @ValueSource(ints = {120, 240, 360})
    void blockingSwapFillsEveryRefreshBetweenCappedRenders(int hz) {
        var clock = new Cadence();
        clock.configure(hz);
        long period = clock.period();
        long origin = 1_000_000_000L;
        long returned = origin;
        int slots = hz / 60;
        long gap = slots * period;
        var trajectory = new Trajectory(50);
        var jitter = new Random(62);
        long lastPose = 0;
        int generated = 0;
        long render = -1;
        for (int frame = 0; frame < hz * 2; frame++) {
            long start = Math.max(returned, clock.wake()) + 80_000 + jitter.nextInt(500_001);
            long source = (start - origin) / gap;
            long submitted = origin + source * gap;
            boolean fresh = source != render;
            clock.pair(gap);
            assertEquals(fresh ? REAL : FILL, clock.choose(start, fresh, start - submitted));
            long target = clock.target(start, fresh);
            var pose = trajectory.evaluate(view(submitted, source), view(submitted - gap, source - 1),
                    target, submitted, period, false);
            long work = fresh ? 950_000 : 600_000;
            long swap = Math.max(start + 130_000, clock.submitAt(target));
            long eligible = Math.max(start + work, swap) + 350_000;
            long end = origin + (eligible - origin + period - 1) / period * period + jitter.nextInt(500_001);
            clock.completed(target, start, swap, end, work, true);
            if (frame >= hz) {
                assertEquals(period, end - returned, 500_000);
                if (!fresh && pose.rotated()) generated++;
                assertTrue(end - pose.time() <= gap + period + 500_000);
                assertEquals(period, pose.time() - lastPose, period / 4);
            }
            returned = end;
            render = source;
            lastPose = pose.time();
        }
        assertEquals(hz - 60, generated);
    }

    @Test void intermittentSwapWaitsDoNotProduceCatchupBurstsOrUncapFastSwaps() {
        var clock = new Cadence();
        clock.configure(240);
        long period = clock.period();
        long origin = 1_000_000_000L;
        long returned = origin;
        long priorSwap = origin - period;
        for (int slot = 0; slot < 240; slot++) {
            long start = Math.max(returned, clock.wake());
            long target = clock.target(start, false);
            long swap = Math.max(start + 150_000, clock.submitAt(target));
            if (slot > 0) assertTrue(swap >= returned + period / 3);
            long blocked = slot < 120 && slot % 2 == 0 ? period : 100_000;
            returned = swap + blocked;
            clock.completed(target, start, swap, returned, 600_000, true);
            assertTrue(swap >= priorSwap + period * 2 / 3);
            assertTrue(clock.lead() <= period);
            assertTrue(clock.deadline() >= returned + period / 2);
            if (slot > 130) assertEquals(target, swap);
            priorSwap = swap;
        }
        assertEquals(240 * period, clock.deadline() - origin, period);
    }

    @Test void disablingVsyncRestoresSoftwarePacingEvenIfSwapStillBlocks() {
        var clock = new Cadence();
        clock.configure(240);
        long origin = 1_000_000_000L;
        long period = clock.period();
        clock.completed(origin, origin, origin, origin + period, 600_000, true);
        long target = clock.deadline();
        long swap = clock.submitAt(target);
        assertTrue(swap < target);
        clock.completed(target, clock.wake(), swap, swap + period, 600_000, false);
        assertEquals(clock.deadline(), clock.submitAt(clock.deadline()));
        assertTrue(clock.lead() > 0 && clock.lead() <= 600_000);
    }

    @Test void nativeBypassIgnoresLearnedSwapLead() {
        var clock = new Cadence();
        clock.configure(240);
        long start = 1_000_000_000L;
        long returned = start + clock.period();
        clock.completed(start, start, start, returned, 800_000, true);
        clock.pair(clock.period() / 2);
        assertEquals(WAIT, clock.choose(returned, false, 0));
        assertEquals(REAL, clock.choose(returned, true, 0));
        assertEquals(returned, clock.submitAt(clock.target(returned, true)));
    }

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
        assertTrue(clock.submitAt(clock.deadline()) < clock.deadline());
        assertTrue(clock.deadline() >= now + 3 * period + period / 2);
        assertEquals(IDLE, clock.choose(now + Cadence.STALL, false, Cadence.STALL));
        assertEquals(REAL, clock.choose(now + Cadence.STALL, true, Cadence.STALL));
        clock.configure(hz + 1);
        assertEquals(0, clock.lead());
        assertEquals(clock.deadline(), clock.submitAt(clock.deadline()));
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
    void steadyRotationStaysBetweenReadySourcesAcrossJitterAndWrap(int refresh) {
        long period = Math.round(1e9 / refresh);
        for (float rate : new float[]{.01f, 1f, -1f}) {
            var path = new Trajectory(150);
            long start = 1_000_000_000L;
            View prior = view(start - 50_000_000L, 176 - rate * 50);
            View current = view(start, 176);
            long next = start + 50_000_000L;
            float last = prior.yaw();
            for (int slot = 0; slot < refresh; slot++) {
                long now = start + slot * period;
                if (now >= next && path.finished(current, now)) {
                    prior = current;
                    current = view(next, (176 + (next - start) / 1e6f * rate) % 360);
                    next += slot % 4 == 1 ? 56_000_000 : 47_000_000;
                }
                var pose = path.evaluate(current, prior, now, current.time(), period, false);
                float yaw = current.yaw() + pose.turn().yaw();
                assertTrue(pose.phase() >= -1 && pose.phase() <= 0);
                assertTrue(pose.time() >= prior.time() && pose.time() <= current.time());
                float step = View.delta(last, yaw) * Math.signum(rate);
                assertTrue(step >= -.001f && step <= Math.abs(rate) * period / 1e6f + .001f);
                assertEquals(0, View.delta(176 + (pose.time() - start) / 1e6f * rate, yaw), .001f);
                last = yaw;
            }
        }
    }

    @ParameterizedTest @ValueSource(ints = {720, 960, 1440, 2160})
    void landmarkCrossesRealPairBoundaryWithoutTravelClamp(int height) {
        var path = new Trajectory(50);
        var before = view(950_000_000, -50);
        var first = view(1_000_000_000, 0);
        var second = view(1_050_000_000, 50);
        long period = 8_333_333;
        double focal = height * .5 * first.projection().m11();
        for (int slot = 0; slot < 12; slot++) {
            long deadline = first.time() + Math.round(slot * 1e9 / 120);
            if (slot == 6) assertTrue(path.finished(first, deadline));
            var source = slot < 6 ? first : second;
            var motion = path.evaluate(source, slot < 6 ? before : first, deadline, source.time(), period, false);
            double sourceEdge = Math.tan(Math.toRadians(-source.yaw())) * first.projection().m00();
            var target = source.sourceFromTarget(motion.turn()).invert()
                    .transformProject(new org.joml.Vector3f((float)sourceEdge, 0, 0));
            double expected = focal * Math.tan(Math.toRadians(50 - (deadline - first.time()) / 1e6));
            assertEquals(expected, target.x * height * 8 / 9, .005);
        }
    }

    @Test void yawTakesTheShortPathAndHistoryBreaksOnCuts() {
        assertEquals(2, View.delta(359, 1));
        assertEquals(-2, View.delta(1, 359));
        var projection = new Matrix4f().perspective(1.2f, 16f / 9f, 0.05f, 512);
        var before = new View(1, 1, 359, 0, 359, 0, 0, 0, 0, projection);
        var after = new View(16_000_001, 1, 1, 0, 1, 0, 0, 0, 0, projection);
        assertTrue(after.continuous(before));
        assertTrue(before.fromView(after).transformProject(new org.joml.Vector3f()).x > 0);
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
        var first = flick.turn(before, -.25f);
        var third = flick.turn(before, -.75f);
        assertTrue(blend.yaw() < 0 && blend.pitch() < 0);
        assertTrue(first.yaw() < 0 && first.pitch() < 0);
        assertEquals(3 * first.yaw(), third.yaw(), .0001);
        assertEquals(-37.5f, third.yaw());
    }

    @ParameterizedTest @ValueSource(ints = {120, 360})
    void flickAndReversalNeverRunAheadOrSnapBack(int refresh) {
        var path = new Trajectory(50);
        long period = Math.round(1e9 / refresh);
        var prior = view(1_000_000_000L, 175);
        path.evaluate(prior, prior, prior.time(), prior.time(), period, true);
        for (float rate : new float[]{0, 50, -50, -1, -.1f, 0}) {
            var current = new View(prior.time() + 50_000_000, 1, View.delta(0, prior.yaw() + rate),
                    prior.pitch() + rate, prior.aimYaw() + rate, prior.aimPitch() + rate, 0, 0, 0, prior.projection());
            for (int slot = 1; slot <= refresh / 20; slot++) {
                long deadline = prior.time() + Math.round(slot * 1e9 / refresh);
                var sample = path.evaluate(current, prior, deadline, prior.time(), period, rate == 0);
                float expected = rate * slot * 20 / refresh;
                assertEquals(expected, View.delta(prior.yaw(), current.yaw() + sample.turn().yaw()), .001);
                assertEquals(expected, current.pitch() + sample.turn().pitch() - prior.pitch(), .001);
                assertEquals(rate != 0, sample.rotated());
            }
            prior = current;
        }
    }

    @Test void stalledFlickPlaysAcrossTheUsualIntervalWithoutAJumpWhenRenderingResumes() {
        var path = new Trajectory(50);
        long period = 10_000_000;
        var before = view(950_000_000, -8);
        var first = view(1_000_000_000, -8);
        var flick = view(1_150_000_000, 4);
        var next = view(1_200_000_000, 4);
        for (long now = first.time(); now < flick.time(); now += period) {
            path.evaluate(first, before, now, first.time(), period, true);
        }
        for (int slot = 1; slot <= 5; slot++) {
            long deadline = flick.time() + (slot - 1) * period;
            var pose = path.evaluate(flick, first, deadline, flick.time(), period, false);
            assertEquals(-8 + slot * 2.4, flick.yaw() + pose.turn().yaw(), .001);
        }
        assertTrue(path.finished(flick, next.time()));
        var pose = path.evaluate(next, flick, next.time(), next.time(), period, true);
        assertEquals(flick.time() + period, pose.time());
    }

    @ParameterizedTest @ValueSource(ints = {0, 15, 33, 50, 100})
    void slowFramesFinishWithinTheSubmittedBudgetEvenAfterQueueDelay(int limit) {
        var prior = view(1_000_000_000, 0);
        var current = view(prior.time() + 66_666_667, 60);
        long submitted = current.time() + 61_000_000;
        for (int waiting : new int[]{0, 13, 51}) {
            var path = new Trajectory(limit);
            long previous = prior.time();
            for (int slot = 0; slot < 15; slot++) {
                long age = waiting * 1_000_000L + Math.round(slot * 1e9 / 120);
                var sample = path.evaluate(current, prior, submitted + age, submitted, 8_333_333, false);
                assertTrue(sample.time() >= previous && sample.time() <= current.time());
                if (age >= limit * 1_000_000L) assertEquals(0, sample.phase());
                if (limit == 50) assertEquals(Math.min(60, 60 * age / 50e6), current.yaw() + sample.turn().yaw(), .001);
                previous = sample.time();
            }
        }
    }

    @Test void newRenderDoesNotWaitBehindAnUnfinishedTurnBeyondItsBudget() {
        var current = new Snapshot();
        var next = new Snapshot();
        current.settings = next.settings = new Settings();
        current.id = 1;
        next.id = 2;
        current.view = view(1_000_000_000, 40);
        current.submitted = current.view.time() + 50_000_000L;
        next.view = view(current.view.time() + 30_000_000L, 60);
        next.submitted = current.submitted + 10_000_000L;
        var path = new Trajectory(current.settings.maxLatencyMs);
        path.evaluate(current.view, view(950_000_000, 0), current.submitted, current.submitted, 8_000_000, false);
        assertFalse(path.takeNext(current, next, next.submitted, 8_000_000));
        long deadline = next.submitted + 20_000_000;
        assertTrue(path.takeNext(current, next, deadline, 8_000_000));
        var first = path.evaluate(next.view, current.view, deadline, next.submitted, 8_000_000, false);
        assertEquals(current.view.time(), first.time());
        assertEquals(0, path.evaluate(next.view, current.view, deadline + 30_000_000, next.submitted, 8_000_000, false).phase());
        next.settings = new Settings(true, 0, true);
        assertTrue(path.takeNext(current, next, next.submitted, 8_000_000));
    }

    @ParameterizedTest @ValueSource(ints = {120, 240, 360})
    void aDroppedSourceDoesNotLockPresentationToEveryOtherRender(int refresh) {
        long period = Math.round(1e9 / refresh);
        long gap = 21_000_000;
        var path = new Trajectory(50);
        var settings = new Settings();
        var frames = new Snapshot[24];
        for (int index = 0; index < frames.length; index++) {
            var frame = frames[index] = new Snapshot();
            frame.settings = settings;
            frame.id = index;
            frame.view = view(1_000_000_000L + index * gap, index * 2);
            frame.submitted = frame.view.time() + 5_000_000;
        }
        var previous = frames[0];
        var current = frames[2];
        long last = previous.view.time();
        for (long deadline = current.submitted; deadline < frames[frames.length - 1].submitted; deadline += period) {
            var ready = frames[(int)((deadline - frames[0].submitted) / gap)];
            if (ready != current && path.takeNext(current, ready, deadline, period)) {
                previous = current;
                current = ready;
                assertEquals(previous.id + 1, current.id);
            }
            var pose = path.evaluate(current.view, previous.view, deadline, current.submitted, period, false);
            assertTrue(pose.time() >= last && pose.time() <= current.view.time());
            assertTrue(pose.time() - last <= period * 1.5 + 1);
            last = pose.time();
        }
        assertTrue(current.id >= frames.length - 3);
    }

    @Test void lateSourceHoldsTheEndpointWithoutTurningPastIt() {
        var path = new Trajectory(50);
        var prior = view(1_000_000_000, 0);
        var current = view(1_050_000_000, 50);
        long ready = current.time() + 12_000_000;
        for (int slot = 0; slot < 18; slot++) {
            var sample = path.evaluate(current, prior, ready + slot * 10_000_000L, ready, 10_000_000, false);
            assertEquals(Math.min(slot * 10, 50), current.yaw() + sample.turn().yaw(), .001);
            assertEquals(slot > 0 && slot <= 5, sample.rotated());
        }
        var cut = view(1_400_000_000, -75);
        assertFalse(cut.continuous(current));
        assertEquals(0, path.evaluate(cut, cut, cut.time(), cut.time(), 10_000_000, false).phase());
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

    @Test void worldAndCameraShareOneClockAndNativeFramesBypassIt() {
        var first = view(1_000_000_000, 0);
        var second = view(1_050_000_000, 12);
        for (boolean stationary : new boolean[]{true, false}) {
            var timeline = new Trajectory(50);
            var result = timeline.evaluate(second, first, second.time() + 25_000_000, second.time(), 8_000_000, stationary);
            assertEquals(-.5f, result.phase());
            assertEquals(stationary ? 0 : -6, result.turn().yaw());
            var nativeView = view(second.time() + 5_000_000, 20);
            assertEquals(0, timeline.evaluate(nativeView, second, nativeView.time(), nativeView.time(), 8_000_000, false).phase());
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

    @Test void disablingGenerationClearsOnlyTheSyntheticPartOfTheRate() {
        var meter = new FrameMeter();
        long now = System.nanoTime();
        meter.presented(now - 2, FrameMeter.Kind.REAL, 7, 0, 0, 0);
        meter.presented(now - 1, FrameMeter.Kind.GENERATED, 7, 0, 0, -.5f);
        assertEquals("2 FPS (1r+1g)", meter.rates(now).label());
        meter.load("OFF", 0);
        assertEquals("1 FPS (1r+0g)", meter.rates(now).label());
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
