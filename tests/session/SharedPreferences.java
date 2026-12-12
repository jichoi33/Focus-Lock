package android.content;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

// The subset used by session tests. Edits are invisible until apply().
public final class SharedPreferences {
    public int scans, reads;
    private final Map<String, Object> data = new HashMap<>();

    public interface OnSharedPreferenceChangeListener {}
    public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {}
    public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {}

    public Map<String, ?> getAll() { scans++; return new HashMap<>(data); }
    public boolean contains(String key) { return data.containsKey(key); }
    public boolean getBoolean(String key, boolean fallback) { return (boolean) data.getOrDefault(key, fallback); }
    public String getString(String key, String fallback) { return (String) data.getOrDefault(key, fallback); }
    public long getLong(String key, long fallback) { reads++; return (long) data.getOrDefault(key, fallback); }
    public int getInt(String key, int fallback) { return (int) data.getOrDefault(key, fallback); }
    @SuppressWarnings("unchecked")
    public Set<String> getStringSet(String key, Set<String> fallback) {
        return (Set<String>) data.getOrDefault(key, fallback);
    }

    public Editor edit() { return new Editor(); }
    public final class Editor {
        private final Map<String, Object> changes = new HashMap<>();
        public Editor putBoolean(String key, boolean value) { changes.put(key, value); return this; }
        public Editor putString(String key, String value) { changes.put(key, value); return this; }
        public Editor putLong(String key, long value) { changes.put(key, value); return this; }
        public Editor putInt(String key, int value) { changes.put(key, value); return this; }
        public Editor putStringSet(String key, Set<String> value) { changes.put(key, Set.copyOf(value)); return this; }
        public Editor remove(String key) { changes.put(key, null); return this; }
        public void apply() {
            changes.forEach((k, v) -> {
                if (v == null) data.remove(k);
                else data.put(k, v);
            });
        }
    }
}
