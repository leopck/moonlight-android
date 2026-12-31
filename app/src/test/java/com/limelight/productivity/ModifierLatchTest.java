package com.limelight.productivity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ModifierLatchTest {
    @Test
    public void oneTapLatchesTwoLockAndThirdReleases() {
        ModifierLatch latch = new ModifierLatch();
        assertTrue(latch.tap(2));
        assertEquals(2, latch.getMask());
        assertEquals(2, latch.consumeOneShotModifiers());
        assertEquals(0, latch.getMask());

        assertTrue(latch.tap(2));
        assertTrue(latch.tap(2));
        assertTrue(latch.isLocked(2));
        assertEquals(0, latch.consumeOneShotModifiers());
        assertFalse(latch.tap(2));
        assertEquals(0, latch.getMask());
    }

    @Test
    public void releasingAllNeverLeavesAHeldModifier() {
        ModifierLatch latch = new ModifierLatch();
        latch.tap(1);
        latch.tap(4);
        latch.tap(4);
        assertEquals(5, latch.releaseAll());
        assertEquals(0, latch.getMask());
        assertEquals(0, latch.releaseAll());
    }
}
