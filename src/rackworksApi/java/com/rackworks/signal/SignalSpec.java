package com.rackworks.signal;

import java.util.List;

public final class SignalSpec {
    public enum Kind {
        OTHER
    }

    public SignalSpec(String id, Kind kind, List<SignalPort> ports, List<int[]> netGroups, int range, double trim) {
    }
}
