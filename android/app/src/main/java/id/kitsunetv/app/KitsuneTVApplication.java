package id.kitsunetv.app;

import android.content.SharedPreferences;

import com.chaquo.python.android.PyApplication;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class KitsuneTVApplication extends PyApplication {
    private static final String LEGACY_PLAYER_PREFS = "tatap_player_prefs";
    private static final String LEGACY_HISTORY_PREFS = "tatap_history";

    @Override
    public void onCreate() {
        super.onCreate();
        migratePreferences(LEGACY_PLAYER_PREFS, "kitsunetv_player_prefs");
        migratePreferences(LEGACY_HISTORY_PREFS, "kitsunetv_history");
    }

    private void migratePreferences(String oldName, String newName) {
        if (sharedPrefsFile(newName).exists()) return;

        java.io.File oldFile = sharedPrefsFile(oldName);
        if (!oldFile.exists()) return;

        SharedPreferences oldPrefs = getSharedPreferences(oldName, MODE_PRIVATE);
        SharedPreferences newPrefs = getSharedPreferences(newName, MODE_PRIVATE);
        SharedPreferences.Editor editor = newPrefs.edit();
        for (Map.Entry<String, ?> entry : oldPrefs.getAll().entrySet()) {
            Object value = entry.getValue();
            String key = entry.getKey();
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
                    if (!(item instanceof String)) return;
                    strings.add((String) item);
                }
                editor.putStringSet(key, strings);
            } else {
                return;
            }
        }

        if (editor.commit()) deleteSharedPreferences(oldName);
    }

    // Context#getSharedPreferencesPath is hidden API; SharedPreferences live in <dataDir>/shared_prefs.
    private java.io.File sharedPrefsFile(String name) {
        return new java.io.File(new java.io.File(getApplicationInfo().dataDir, "shared_prefs"), name + ".xml");
    }
}
