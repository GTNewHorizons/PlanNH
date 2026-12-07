package com.sbancuz.plannh.data.flowchart;

import java.util.UUID;

import net.minecraft.util.StatCollector;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public abstract class GraphData implements IValidated {

    protected final UUID id;
    protected int x;
    protected int y;
    protected String header;
    protected final String type = getType();
    private boolean summaryFiltered;

    protected GraphData(UUID id) {
        this.id = id;
        header = StatCollector.translateToLocal("plannh.gui.header." + getType());
    }

    public abstract String getType();

    @Override
    public boolean invalid() {
        return id == null || header == null || type == null;
    }
}
