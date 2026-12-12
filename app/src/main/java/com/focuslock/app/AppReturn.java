package com.focuslock.app;

/** One automatic retry, only while the original blocked window remains in front. */
final class AppReturn {
    static final long NOTICE_MS = 900;
    private static final long RETRY_MS = 1200;
    private String blockedPackage;
    private int blockedWindow = -1;
    private long returnAt;
    private int attempts;

    long remaining(String packageName, int window, long now, long notice) {
        if (!packageName.equals(blockedPackage) || blockedWindow != window) {
            blockedPackage = packageName;
            blockedWindow = window;
            returnAt = now + notice;
            attempts = 0;
        }
        return attempts >= 2 ? Long.MAX_VALUE : Math.max(0, returnAt - now);
    }

    void markAttempted(long now) {
        attempts++;
        returnAt = now + RETRY_MS;
    }

    void reset() {
        blockedPackage = null;
        attempts = 0;
    }
}
