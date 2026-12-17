package com.sbancuz.plannh.data.flowchart;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.sbancuz.plannh.data.flowchart.balancer.PortRef;

import lombok.Getter;

@Getter
public final class Knot extends GraphData {

    public static final String TYPE = "knot";

    private final List<PortRef> ports = new ArrayList<>();

    public Knot() {
        super(UUID.randomUUID());
    }

    public Knot(final Collection<PortRef> ports) {
        this();
        this.ports.addAll(ports);
    }

    @Override
    public String getType() {
        return TYPE;
    }

    @Override
    public boolean invalid() {
        return super.invalid() || ports == null || ports.contains(null);
    }
}
