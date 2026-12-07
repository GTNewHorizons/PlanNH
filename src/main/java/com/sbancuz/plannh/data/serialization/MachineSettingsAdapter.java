package com.sbancuz.plannh.data.serialization;

import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.google.gson.reflect.TypeToken;
import com.sbancuz.plannh.data.setting.SettingDef;
import com.sbancuz.plannh.data.setting.Settings;

/** Serializes the exact typed settings map used by {@code MachineConfig}. */
public final class MachineSettingsAdapter
    implements JsonSerializer<Map<SettingDef<?>, Object>>, JsonDeserializer<Map<SettingDef<?>, Object>> {

    public static final Type SETTINGS_TYPE = new TypeToken<Map<SettingDef<?>, Object>>() {}.getType();

    @Override
    public JsonElement serialize(final Map<SettingDef<?>, Object> source, final Type type,
        final JsonSerializationContext context) {
        final Map<String, JsonElement> saved = new TreeMap<>();
        for (final Map.Entry<SettingDef<?>, Object> entry : source.entrySet()) {
            final SettingDef<?> def = entry.getKey();
            saved.put(def.getKey(), def.serialize(entry.getValue(), Object.class, context));
        }
        return context.serialize(saved);
    }

    @Override
    public Map<SettingDef<?>, Object> deserialize(final JsonElement json, final Type type,
        final JsonDeserializationContext context) {
        final Map<SettingDef<?>, Object> settings = new HashMap<>();
        for (final Map.Entry<String, JsonElement> entry : json.getAsJsonObject()
            .entrySet()) {
            final SettingDef<?> def = Settings.get(entry.getKey());
            if (def == null) continue;
            settings.put(def, def.deserialize(entry.getValue(), Object.class, context));
        }
        return settings;
    }
}
