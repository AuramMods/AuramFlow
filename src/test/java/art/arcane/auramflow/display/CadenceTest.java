package art.arcane.auramflow.display;

import art.arcane.auramflow.FrameMeter;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static art.arcane.auramflow.display.Cadence.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class CadenceTest {
    @Test void completedSwapsRevealBacklogEvenWhenPickupIsFast() {
        var load = new LoadControl();
        for (int sample = 0; sample < 20; sample++) {
            assertFalse(load.overloaded(16, 8, 13));
            assertFalse(load.overloaded(26, 8, 22));
            assertFalse(load.overloaded(32, 16, 13));
        }
        assertFalse(load.overloaded(42, 8, 13));
        for (int sample = 0; sample < 3; sample++) assertFalse(load.overloaded(8, 8, 13));
        assertFalse(load.overloaded(31, 8, 13));
        assertFalse(load.overloaded(22, 8, 13));
        assertTrue(load.overloaded(19, 8, 13));
    }

    @Test void cappedNativeRateCanExitAssistanceWithoutReenteringOnSmallFluctuations() {
        assertTrue(Cadence.nativeEnough(119.5, 120, true));
        assertTrue(Cadence.nativeEnough(59.8, 60, true));
        assertTrue(Cadence.nativeEnough(115, 120, false));
        assertFalse(Cadence.nativeEnough(115, 120, true));
        assertFalse(Cadence.nativeEnough(80, 120, false));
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

    @Test void repeatedOverrunsReduceWorkThenRecoverThroughAProbe() {
        var load = new LoadControl();
        load.observe(1, false, 1, 600);
        assertEquals(LoadControl.Tier.LIGHT, load.tier(2));
        load.observe(3, false, 2, 600);
        load.observe(4, true, 2, 600);
        assertEquals(LoadControl.Tier.REST, load.tier(100));
        assertEquals(LoadControl.Tier.LIGHT, load.tier(700));
        assertEquals(LoadControl.Tier.FULL, load.tier(910));
    }

    @Test void delayedSamplesFollowTheActualPairAndExpire() {
        var clock = new Cadence();
        clock.configure(125);
        clock.pair(20_000_000);
        assertEquals(-0.65f, clock.interpolate(22_000_000, 0, 20_000_000, 17_000_000, 25_000_000), .0001f);
        assertEquals(-0.25f, clock.interpolate(30_000_000, 0, 20_000_000, 17_000_000, 25_000_000));
        assertEquals(0, clock.interpolate(40_000_000, 0, 20_000_000, 17_000_000, 25_000_000));
        assertEquals(0, clock.interpolate(80_000_000, 0, 80_000_000, 15_000_000, 25_000_000));
        assertEquals(0, clock.interpolate(15_000_000, 20_000_000, 20_000_000, 15_000_000, 25_000_000));
        assertEquals(0, clock.interpolate(19_000_000, 0, 12_000_000, 16_000_000, 25_000_000));
    }

    @Test void interpolationReservesOneSlotForEveryRealArrival() {
        var clock = new Cadence();
        clock.configure(120);
        int count = 0;
        for (long now = 12_500_000; now <= 1_000_000_000; now += 12_500_000) {
            clock.pair(12_500_000);
            if (clock.interpolate(now, now - 12_500_000, now, 16_000_000, 25_000_000) < 0) {
                clock.presented(now, now, false);
                count++;
            }
        }
        assertEquals(40, count);
    }

    @Test void yawTakesTheShortPathAndHistoryBreaksOnCuts() {
        assertEquals(2, View.delta(359, 1));
        assertEquals(-2, View.delta(1, 359));
        var projection = new Matrix4f().perspective(1.2f, 16f / 9f, 0.05f, 512);
        var before = new View(1, 1, 359, 0, 0, 0, 0, projection);
        var after = new View(16_000_001, 1, 1, 0, 0, 0, 0, projection);
        assertTrue(after.turning(before));
        assertTrue(after.sourceFromTarget(before, 0.5f).transformProject(new org.joml.Vector3f()).x > 0);
        assertFalse(new View(2, 2, 1, 0, 0, 0, 0, projection).continuous(before));
        assertFalse(new View(2, 1, 1, 0, 30, 0, 0, projection).continuous(before));
        assertFalse(new View(2, 1, 90, 0, 0, 0, 0, projection).continuous(before));
    }

    @ParameterizedTest
    @ValueSource(ints = {50, 60, 80, 120, 144, 240})
    void tracksSlotsWithFreshRealPriority(int rate) {
        var clock = new Cadence();
        clock.configure(120);
        int previous = -1, reals = 0, fills = 0, longest = 0;
        for (int slot = 0; slot < 1200; slot++) {
            long now = 1_000_000_000L + slot * clock.period();
            int source = slot * rate / 120;
            var action = clock.choose(now, source > previous, true, 0, 25_000_000, 2);
            assertEquals(source > previous ? REAL : FILL, action);
            if (action == REAL) reals++; else fills++;
            clock.presented(now, now + 500_000, action == REAL);
            longest = Math.max(longest, clock.streak());
            previous = source;
        }
        assertEquals(10 * Math.min(rate, 120), reals);
        assertEquals(10 * Math.max(120 - rate, 0), fills);
        assertEquals(rate < 60 ? 2 : rate < 120 ? 1 : 0, longest);
    }

    @Test void neverBurstsOrExtrapolatesThroughStalls() {
        var clock = new Cadence();
        clock.configure(120);
        long start = 4_000_000_000L;
        clock.presented(start, start, true);
        assertEquals(WAIT, clock.choose(start + 100_000, true, true, 0, 20_000_000, 2));
        assertEquals(IDLE, clock.choose(start + 90_000_000, false, true, 90_000_000, 20_000_000, 2));
        assertEquals(REAL, clock.choose(start + 90_000_000, true, true, 90_000_000, 20_000_000, 2));
        clock.presented(start + 90_000_000, start + 91_000_000, true);
        assertEquals(WAIT, clock.choose(start + 92_000_000, false, true, 2_000_000, 20_000_000, 2));
        assertEquals(IDLE, clock.choose(clock.deadline(), false, false, 0, 20_000_000, 2));
        clock.presented(clock.deadline(), clock.deadline(), false);
        assertEquals(IDLE, clock.choose(clock.deadline(), false, true, 0, 20_000_000, 1));
        clock.configure(90);
        assertEquals(REAL, clock.choose(clock.deadline(), true, false, 0, 0, 0));
    }

    @Test void ignoresRepeatsAndExpiresOldSubmissions() {
        var meter = new FrameMeter();
        for (int frame = 0; frame < 5000; frame++) meter.swapped(frame * 10_000_000L, FrameMeter.Kind.REAL);
        meter.swapped(50_000_000_000L, FrameMeter.Kind.GENERATED);
        meter.swapped(50_001_000_000L, FrameMeter.Kind.REPEAT);
        var rates = meter.rates(50_001_000_000L, 1000);
        assertEquals(new FrameMeter.Rates(99, 1, 1), rates);
        assertEquals(100, rates.total());
        assertEquals(0, meter.rates(51_001_000_000L, 1000).total());
    }
}
