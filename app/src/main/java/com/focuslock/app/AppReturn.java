package com.focuslock.app;

final class AppReturn {
    private static final long NOTICE_MS = 900;
    private String blockedPackage;
    private int blockedWindow = -1;
    private long returnAt;
    private boolean attempted;

    long remaining(String packageName, long now) {
        return remaining(packageName, -1, now, NOTICE_MS);
    }

    long remaining(String packageName, int window, long now, long notice) {
        if (!packageName.equals(blockedPackage) || blockedWindow != window) {
            blockedPackage = packageName;
            blockedWindow = window;
            returnAt = now + notice;
            attempted = false;
        }
        return attempted ? Long.MAX_VALUE : Math.max(0, returnAt - now);
    }

    void markAttempted() {
        attempted = true;
    }

    void reset() {
        blockedPackage = null;
        attempted = false;
    }
}
