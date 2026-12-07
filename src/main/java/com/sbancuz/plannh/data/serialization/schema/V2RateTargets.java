package com.sbancuz.plannh.data.serialization.schema;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Move the output rates of each machine config into the object that Gson writes for {@code RateTarget}.
 *
 * <pre>
 *     version 1: "machineConfig": {"rates": {"0": 12.5}}
 *     version 2: "machineConfig": {"rates": {"rates": {"0": 12.5}}}
 * </pre>
 */
public final class V2RateTargets implements SchemaStep {

    @Override
    public void upgradeGraph(final JsonObject graph) {
        for (final JsonObject node : GraphTree.collectNodes(graph)) {
            final JsonElement rawConfig = node.get("machineConfig");
            if (rawConfig == null || !rawConfig.isJsonObject()) continue;
            final JsonObject machineConfig = rawConfig.getAsJsonObject();

            // a version 1 config without a rate target doesn't have "rates"
            final JsonElement rates = machineConfig.remove("rates");
            if (rates == null) continue;
            final JsonObject rateTarget = new JsonObject();
            rateTarget.add("rates", rates);
            machineConfig.add("rates", rateTarget);
        }
    }
}
