package com.limelight.productivity;

public final class ModifierLatch {
    private static final int OFF = 0;
    private static final int LATCHED = 1;
    private static final int LOCKED = 2;

    private final int[] states = new int[Integer.SIZE];

    public boolean tap(int modifier) {
        int index = checkedIndex(modifier);
        switch (states[index]) {
            case OFF:
                states[index] = LATCHED;
                return true;
            case LATCHED:
                states[index] = LOCKED;
                return true;
            case LOCKED:
            default:
                states[index] = OFF;
                return false;
        }
    }

    public boolean isLocked(int modifier) {
        return states[checkedIndex(modifier)] == LOCKED;
    }

    public int getMask() {
        int mask = 0;
        for (int index = 0; index < states.length; index++) {
            if (states[index] != OFF) {
                mask |= 1 << index;
            }
        }
        return mask;
    }

    public int consumeOneShotModifiers() {
        int released = 0;
        for (int index = 0; index < states.length; index++) {
            if (states[index] == LATCHED) {
                states[index] = OFF;
                released |= 1 << index;
            }
        }
        return released;
    }

    public int releaseAll() {
        int released = getMask();
        java.util.Arrays.fill(states, OFF);
        return released;
    }

    private static int checkedIndex(int modifier) {
        if (modifier <= 0 || (modifier & (modifier - 1)) != 0) {
            throw new IllegalArgumentException("Modifier must be one bit");
        }
        return Integer.numberOfTrailingZeros(modifier);
    }
}
