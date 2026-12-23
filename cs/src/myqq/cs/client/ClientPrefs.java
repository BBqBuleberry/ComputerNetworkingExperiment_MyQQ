package myqq.cs.client;

import java.util.prefs.Preferences;

/** Remembers non-sensitive connection fields only; passwords are never stored. */
final class ClientPrefs {
    private static final Preferences NODE = Preferences.userNodeForPackage(ClientPrefs.class);

    private ClientPrefs() {
    }

    static String get(String key, String fallback) {
        try {
            return NODE.get(key, fallback);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    static int getInt(String key, int fallback) {
        try {
            return NODE.getInt(key, fallback);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    static void put(String key, String value) {
        try {
            if (value == null) {
                NODE.remove(key);
            } else {
                NODE.put(key, value);
            }
        } catch (RuntimeException ignored) {
            // Preferences are optional convenience only.
        }
    }

    static void putInt(String key, int value) {
        try {
            NODE.putInt(key, value);
        } catch (RuntimeException ignored) {
            // Preferences are optional convenience only.
        }
    }
}
