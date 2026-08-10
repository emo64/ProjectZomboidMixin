package ink.szd.pz_optimize_framework.bootstrap;

import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.service.IGlobalPropertyService;
import org.spongepowered.asm.service.IPropertyKey;

import java.util.HashMap;
import java.util.Map;

public class PZGlobalPropertyService implements IGlobalPropertyService {

    private final Map<String, Object> properties = new HashMap<>();

    private record StringKey(String name) implements IPropertyKey {

        @NotNull
        @Override
        public String toString() {
            return this.name;
        }
    }

    @Override
    public IPropertyKey resolveKey(String name) {
        return new StringKey(name);
    }

    @SuppressWarnings("unchecked")
    @Override
    public <T> T getProperty(IPropertyKey key) {
        return (T) this.properties.get(key.toString());
    }

    @Override
    public void setProperty(IPropertyKey key, Object value) {
        this.properties.put(key.toString(), value);
    }

    @SuppressWarnings("unchecked")
    @Override
    public <T> T getProperty(IPropertyKey key, T defaultValue) {
        return (T) this.properties.getOrDefault(key.toString(), defaultValue);
    }

    @Override
    public String getPropertyString(IPropertyKey key, String defaultValue) {
        Object val = this.properties.get(key.toString());
        return val != null ? val.toString() : defaultValue;
    }
}
