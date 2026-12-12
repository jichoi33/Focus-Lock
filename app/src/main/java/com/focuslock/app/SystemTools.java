package com.focuslock.app;

import java.util.Set;
import java.util.function.Predicate;

/** Only verified system installations of these specific tools qualify in Allowlist. */
final class SystemTools {
    private SystemTools() {}

    static void addVerified(Set<String> packages, Predicate<String> systemApp) {
        for (String id : new String[] {
                "com.samsung.accessibility", "com.samsung.android.setting.multisound",
                "com.samsung.android.lool", "com.samsung.android.sm", "com.samsung.android.sm_cn",
                "com.samsung.android.app.smartcapture", "com.samsung.android.clipboarduiservice",
                "com.samsung.android.app.clipboardedge", "com.samsung.android.biometrics.app.setting",
                "com.android.intentresolver", "com.google.android.intentresolver"
        }) {
            if (systemApp.test(id)) packages.add(id);
        }
    }
}
