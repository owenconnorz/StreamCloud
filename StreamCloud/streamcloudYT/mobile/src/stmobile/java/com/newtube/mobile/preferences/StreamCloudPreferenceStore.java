package com.newtube.mobile.preferences;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Migrates a named preference file and mirrors writes for older app versions. */
public final class StreamCloudPreferenceStore {
    private static final String MIGRATION_COMPLETE = "_streamcloud_legacy_migration_complete";
    private static final Object MIGRATION_LOCK = new Object();

    private StreamCloudPreferenceStore() {
    }

    public interface EditorChange {
        void apply(SharedPreferences.Editor editor);
    }

    public static SharedPreferences get(Context context, String currentName, String legacyName) {
        Context app = context.getApplicationContext();
        synchronized (MIGRATION_LOCK) {
            SharedPreferences current = app.getSharedPreferences(currentName, Context.MODE_PRIVATE);
            if (!current.getBoolean(MIGRATION_COMPLETE, false)) {
                SharedPreferences legacy = app.getSharedPreferences(legacyName, Context.MODE_PRIVATE);
                SharedPreferences.Editor editor = current.edit();
                for (java.util.Map.Entry<String, ?> entry : legacy.getAll().entrySet()) {
                    if (!current.contains(entry.getKey())) {
                        copy(editor, entry.getKey(), entry.getValue());
                    }
                }
                editor.putBoolean(MIGRATION_COMPLETE, true).apply();
            }
            return current;
        }
    }

    public static SharedPreferences shared(Context context, String currentName, String legacyName) {
        Context app = context.getApplicationContext();
        return new MirroredPreferences(
                get(app, currentName, legacyName),
                app.getSharedPreferences(legacyName, Context.MODE_PRIVATE));
    }

    public static void edit(Context context, String currentName, String legacyName,
                            EditorChange change) {
        Context app = context.getApplicationContext();
        MirroredEditor editor = new MirroredEditor(
                get(app, currentName, legacyName).edit(),
                app.getSharedPreferences(legacyName, Context.MODE_PRIVATE).edit());
        change.apply(editor);
        editor.apply();
    }

    private static void copy(SharedPreferences.Editor editor, String key, Object value) {
        if (value instanceof String) {
            editor.putString(key, (String) value);
        } else if (value instanceof Boolean) {
            editor.putBoolean(key, (Boolean) value);
        } else if (value instanceof Integer) {
            editor.putInt(key, (Integer) value);
        } else if (value instanceof Long) {
            editor.putLong(key, (Long) value);
        } else if (value instanceof Float) {
            editor.putFloat(key, (Float) value);
        } else if (value instanceof Set<?>) {
            Set<String> strings = new HashSet<>();
            for (Object item : (Set<?>) value) {
                if (item instanceof String) strings.add((String) item);
            }
            editor.putStringSet(key, strings);
        }
    }

    private static final class MirroredEditor implements SharedPreferences.Editor {
        private final SharedPreferences.Editor current;
        private final SharedPreferences.Editor legacy;

        MirroredEditor(SharedPreferences.Editor current, SharedPreferences.Editor legacy) {
            this.current = current;
            this.legacy = legacy;
        }

        @Override
        public SharedPreferences.Editor putString(String key, String value) {
            current.putString(key, value);
            legacy.putString(key, value);
            return this;
        }

        @Override
        public SharedPreferences.Editor putStringSet(String key, Set<String> values) {
            current.putStringSet(key, values);
            legacy.putStringSet(key, values);
            return this;
        }

        @Override
        public SharedPreferences.Editor putInt(String key, int value) {
            current.putInt(key, value);
            legacy.putInt(key, value);
            return this;
        }

        @Override
        public SharedPreferences.Editor putLong(String key, long value) {
            current.putLong(key, value);
            legacy.putLong(key, value);
            return this;
        }

        @Override
        public SharedPreferences.Editor putFloat(String key, float value) {
            current.putFloat(key, value);
            legacy.putFloat(key, value);
            return this;
        }

        @Override
        public SharedPreferences.Editor putBoolean(String key, boolean value) {
            current.putBoolean(key, value);
            legacy.putBoolean(key, value);
            return this;
        }

        @Override
        public SharedPreferences.Editor remove(String key) {
            current.remove(key);
            legacy.remove(key);
            return this;
        }

        @Override
        public SharedPreferences.Editor clear() {
            current.clear();
            legacy.clear();
            return this;
        }

        @Override
        public boolean commit() {
            boolean currentSaved = current.commit();
            boolean legacySaved = legacy.commit();
            return currentSaved && legacySaved;
        }

        @Override
        public void apply() {
            current.apply();
            legacy.apply();
        }
    }

    private static final class MirroredPreferences implements SharedPreferences {
        private final SharedPreferences current;
        private final SharedPreferences legacy;

        MirroredPreferences(SharedPreferences current, SharedPreferences legacy) {
            this.current = current;
            this.legacy = legacy;
        }

        @Override
        public Map<String, ?> getAll() {
            return current.getAll();
        }

        @Override
        public String getString(String key, String defValue) {
            return current.getString(key, defValue);
        }

        @Override
        public Set<String> getStringSet(String key, Set<String> defValues) {
            return current.getStringSet(key, defValues);
        }

        @Override
        public int getInt(String key, int defValue) {
            return current.getInt(key, defValue);
        }

        @Override
        public long getLong(String key, long defValue) {
            return current.getLong(key, defValue);
        }

        @Override
        public float getFloat(String key, float defValue) {
            return current.getFloat(key, defValue);
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            return current.getBoolean(key, defValue);
        }

        @Override
        public boolean contains(String key) {
            return current.contains(key);
        }

        @Override
        public SharedPreferences.Editor edit() {
            return new MirroredEditor(current.edit(), legacy.edit());
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(
                SharedPreferences.OnSharedPreferenceChangeListener listener) {
            current.registerOnSharedPreferenceChangeListener(listener);
        }

        @Override
        public void unregisterOnSharedPreferenceChangeListener(
                SharedPreferences.OnSharedPreferenceChangeListener listener) {
            current.unregisterOnSharedPreferenceChangeListener(listener);
        }
    }
}
