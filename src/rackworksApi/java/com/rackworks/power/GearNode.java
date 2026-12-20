package com.rackworks.power;

import com.rackworks.gear.Connector;

import java.util.List;

public interface GearNode {
    NodeKey key();

    String nodeName();

    String gearId();

    Placement placement();

    List<Connector> connectors();
}
