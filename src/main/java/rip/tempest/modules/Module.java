package rip.tempest.modules;

import rip.tempest.Tempest;
import rip.tempest.api.config.Serializable;
import rip.tempest.api.notifications.NotificationManager;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.MultiModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.utils.misc.Manager;
import rip.tempest.utils.render.Translate;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Minecraft;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Module extends Manager<Property<?>> implements Toggleable, Serializable {
    private final Map<String, String> renamedSettings = new LinkedHashMap<>();

    protected final void renamedSetting(String now, String before) {
        renamedSettings.put(now, before);
    }

    private final Map<String, Map<String, String>> renamedValues = new LinkedHashMap<>();

    protected final void renamedValue(String setting, String before, String now) {
        renamedValues.computeIfAbsent(setting, k -> new LinkedHashMap<>()).put(before.toLowerCase(), now);
    }

    private final String label = getClass().getAnnotation(ModuleInfo.class).label();
    private final String description = getClass().getAnnotation(ModuleInfo.class).description();
    private final ModuleCategory category = getClass().getAnnotation(ModuleInfo.class).category();
    private int key = getClass().getAnnotation(ModuleInfo.class).key();
    private boolean enabled;
    private boolean hidden;
    @Getter
    @Setter
    private String suffix;
    private final Translate translate = new Translate(0.0, 0.0);

    public void resetPropertyValues() {
        for (Property<?> property : getElements())
            property.callFirstTime();
    }

    public Translate getTranslate() {
        return translate;
    }

    private static final java.util.Map<String, String> OLD_LABELS = java.util.Map.of(
            "DMGParticle", "Damage Particles",
            "InvMove", "Inventory Movement",
            "HUD", "Watermark",
            "Streamer Mode", "Nick Hider",
            "Smooth Camera", "Gimbal Camera");

    public com.google.gson.JsonObject savedEntry(com.google.gson.JsonObject modules) {
        if (modules.has(label)) return modules.getAsJsonObject(label);
        String old = OLD_LABELS.get(label);
        return old != null && modules.has(old) ? modules.getAsJsonObject(old) : null;
    }

    public ModuleCategory getCategory() {
        return category;
    }

    public void reflectProperties() {
        for (final Field field : getClass().getDeclaredFields()) {
            final Class<?> type = field.getType();

            if (Property.class.isAssignableFrom(type)) {
                if (!field.isAccessible()) {
                    field.setAccessible(true);
                }
                try {
                    elements.add((Property<?>) field.get(this));
                } catch (IllegalAccessException ignored) {
                }
            }
        }
    }

    public boolean isHidden() {
        return hidden;
    }

    public void setHidden(boolean hidden) {
        this.hidden = hidden;
    }

    public String getDescription() {
        return description;
    }

    public String getLabel() {
        return label;
    }

    public int getKey() {
        return key;
    }

    public void setKey(int key) {
        this.key = key;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (enabled && rip.tempest.replay.ReplayViewer.blocks(this)) return;
        if (this.enabled != enabled) {
            this.enabled = enabled;

            if (enabled) {
                onEnable();
                Tempest.INSTANCE.getEventBus().subscribe(this);
            } else {
                Tempest.INSTANCE.getEventBus().unsubscribe(this);
                onDisable();
            }
        }
    }

    public boolean isVisible() {
        return enabled && !hidden;
    }

    @Override
    public void toggle() {
        boolean was = enabled;
        setEnabled(!enabled);
        if (enabled != was) rip.tempest.modules.impl.visuals.SigmaSounds.toggled(enabled);
        if (Minecraft.getMinecraft().thePlayer != null) {
            NotificationManager.postToggle(this.getLabel(), enabled);
        }
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
    }

    @Override
    public JsonObject save() {
        return save(true);
    }

    public JsonObject save(boolean saveKey) {
        JsonObject object = new JsonObject();
        object.addProperty("toggled", isEnabled());
        if (saveKey) {
            object.addProperty("key", getKey());
        }
        object.addProperty("hidden", isHidden());
        List<Property<?>> properties = getElements();
        if (!properties.isEmpty()) {
            JsonObject propertiesObject = new JsonObject();

            for (Property<?> property : properties) {
                if (property instanceof NumberProperty) {
                    propertiesObject.addProperty(property.getLabel(), ((NumberProperty) property).getValue());
                } else if (property instanceof ModeProperty) {
                    ModeProperty<?> ModeProperty = (ModeProperty<?>) property;
                    propertiesObject.add(property.getLabel(), new JsonPrimitive(ModeProperty.getValue().name()));
                } else if (property instanceof MultiModeProperty) {
                    MultiModeProperty<?> multiSelect = (MultiModeProperty<?>) property;
                    final JsonArray array = new JsonArray();
                    for (Enum<?> e : multiSelect.getValues()) {
                        array.add(new JsonPrimitive(e.name()));
                    }
                    propertiesObject.add(property.getLabel(), array);
                } else if (property.getType() == Boolean.class) {
                    propertiesObject.addProperty(property.getLabel(), (Boolean) property.getValue());
                } else if (property.getType() == Integer.class) {
                    propertiesObject.addProperty(property.getLabel(), Integer.toHexString((Integer) property.getValue()));
                } else if (property.getType() == String.class) {
                    propertiesObject.addProperty(property.getLabel(), (String) property.getValue());
                }
            }

            object.add("Properties", propertiesObject);
        }
        return object;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void load(JsonObject object) {
        load(object, false);
    }

    public void load(JsonObject object, boolean loadKey) {
        if (object.has("toggled"))
            setEnabled(object.get("toggled").getAsBoolean());

        if (loadKey && object.has("key"))
            setKey(object.get("key").getAsInt());

        if (object.has("hidden"))
            setHidden(object.get("hidden").getAsBoolean());

        if (object.has("Properties") && !getElements().isEmpty()) {
            JsonObject propertiesObject = object.getAsJsonObject("Properties");

            for (Map.Entry<String, String> renamed : renamedSettings.entrySet()) {
                if (!propertiesObject.has(renamed.getKey()) && propertiesObject.has(renamed.getValue())) {
                    propertiesObject.add(renamed.getKey(), propertiesObject.get(renamed.getValue()));
                }
            }
            for (Map.Entry<String, Map<String, String>> renamed : renamedValues.entrySet()) {
                if (!propertiesObject.has(renamed.getKey()) || !propertiesObject.get(renamed.getKey()).isJsonPrimitive()) continue;
                String now = renamed.getValue().get(propertiesObject.get(renamed.getKey()).getAsString().toLowerCase());
                if (now != null) propertiesObject.addProperty(renamed.getKey(), now);
            }
            for (Property<?> property : getElements()) {
                if (propertiesObject.has(property.getLabel())) {
                    try {
                        if (property instanceof NumberProperty) {
                            ((NumberProperty) property).setValue(propertiesObject.get(property.getLabel()).getAsDouble());
                        } else if (property instanceof ModeProperty) {
                            findEnumValue(property, propertiesObject);
                        } else if (property instanceof MultiModeProperty) {
                        } else if (property.getValue() instanceof Boolean) {
                            ((Property<Boolean>) property).setValue(propertiesObject.get(property.getLabel()).getAsBoolean());
                        } else if (property.getValue() instanceof Integer) {
                            ((Property<Integer>) property).setValue((int) Long.parseLong(propertiesObject.get(property.getLabel()).getAsString(), 16));
                        } else if (property.getValue() instanceof String) {
                            ((Property<String>) property).setValue(propertiesObject.get(property.getLabel()).getAsString());
                        }
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }

    private static <T extends Enum<T>> void findEnumValue(Property<?> property, JsonObject propertiesObject) {
        ModeProperty<T> ModeProperty = (ModeProperty<T>) property;
        String value = propertiesObject.getAsJsonPrimitive(property.getLabel()).getAsString();
        for (T possibleValue : ModeProperty.getValues()) {
            if (possibleValue.name().equalsIgnoreCase(value)
                    || possibleValue.toString().equalsIgnoreCase(value)) {
                ModeProperty.setValue(possibleValue);
                break;
            }
        }
    }
}
