package com.rackworks.signal;

import com.rackworks.power.GearNode;
import com.rackworks.power.PortLinks;

public interface SignalNode extends GearNode {
    SignalSpec signalSpec();

    PortLinks signalLinks();

    void signalLinksChanged();

    default boolean powered() {
        throw new AssertionError("signature only");
    }
}
