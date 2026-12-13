package com.focuslock.app;

import java.io.File;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The caller holds the updater's cache lock, including while removing stale partials. */
final class UpdateCache {
    static final Pattern VERSION = Pattern.compile("[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}");
    private static final Pattern APK = Pattern.compile("Focus-Lock-(" + VERSION + ")\\.apk");
    private UpdateCache() {}

    static boolean newer(String candidate, String installed) {
        if (!VERSION.matcher(candidate).matches() || !VERSION.matcher(installed).matches()) return false;
        String[] a = candidate.split("\\."), b = installed.split("\\.");
        for (int i = 0; i < 3; i++) {
            int diff = Integer.compare(Integer.parseInt(a[i]), Integer.parseInt(b[i]));
            if (diff != 0) return diff > 0;
        }
        return false;
    }

    static void prune(File directory, String installed) {
        if (!VERSION.matcher(installed).matches()) return;
        File[] entries = directory.listFiles();
        if (entries == null) return;
        for (File entry : entries) {
            if (!entry.isFile()) continue;
            String name = entry.getName();
            Matcher apk = APK.matcher(name);
            if ((apk.matches() && !newer(apk.group(1), installed)) ||
                    (name.startsWith("release-") && name.endsWith(".apk"))) {
                // Best effort. MainActivity retries on every launch.
                entry.delete();
            }
        }
    }
}
