package com.limelight.productivity;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public final class RecoveryAddressPolicy {
    public <T> List<T> inRecoveryOrder(T lastWorking, T manual, T local, T remote, T ipv6) {
        LinkedHashSet<T> ordered = new LinkedHashSet<>();
        add(ordered, lastWorking);
        add(ordered, manual);
        add(ordered, local);
        add(ordered, remote);
        add(ordered, ipv6);
        return new ArrayList<>(ordered);
    }

    private static <T> void add(LinkedHashSet<T> ordered, T candidate) {
        if (candidate != null) {
            ordered.add(candidate);
        }
    }
}
