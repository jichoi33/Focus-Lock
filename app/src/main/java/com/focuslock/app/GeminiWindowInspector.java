package com.focuslock.app;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Adapts Android window metadata to the independent Gemini transition rules. */
final class GeminiWindowInspector {
    private final AccessibilityService service;
    private final BlockRules.GeminiWindows geminiWindows;
    private final Set<String> googleEntryActivities = new HashSet<>();

    GeminiWindowInspector(AccessibilityService service, BlockRules.GeminiWindows windows) {
        this.service = service;
        geminiWindows = windows;
    }

    void readGoogleEntryActivities() {
        googleEntryActivities.clear();
        Intent app = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(BlockRules.GOOGLE);
        for (ResolveInfo entry : service.getPackageManager().queryIntentActivities(app, 0)) {
            googleEntryActivities.add(entry.activityInfo.name);
            if (entry.activityInfo.targetActivity != null) googleEntryActivities.add(entry.activityInfo.targetActivity);
        }
        googleEntryActivities.add(BlockRules.GOOGLE + ".SearchActivity");
    }

    void recordGoogleActivity(AccessibilityEvent event) {
        CharSequence name = event.getClassName();
        if (name == null) return;
        String activity = name.toString();
        if (BlockRules.GeminiWindows.geminiActivity(activity)) {
            geminiWindows.recordActivity(event.getWindowId(), activity, false, event.getEventTime());
            return;
        }
        if (googleEntryActivities.contains(activity)) {
            geminiWindows.recordActivity(event.getWindowId(), activity, true, event.getEventTime());
            return;
        }
        if (BlockRules.GeminiWindows.menuClass(activity)) {
            // On unlock a profile event can precede the Gemini base. Leave it unverified
            // until we can inspect its actual parent instead of classifying it as Search.
            geminiWindows.recordMenu(event.getWindowId(), activity, event.getEventTime());
            return;
        }
        if (activity.startsWith("android.") || !activity.contains(".")) return;
        try {
            service.getPackageManager().getActivityInfo(new ComponentName(BlockRules.GOOGLE, activity), 0);
            geminiWindows.recordActivity(event.getWindowId(), activity, false, event.getEventTime());
        } catch (PackageManager.NameNotFoundException ignored) {
            // A dialog or view event does not replace the activity associated with the window.
        }
    }

    boolean allowedGeminiSurface(AccessibilityNodeInfo root) {
        int windowId = root.getWindowId();
        String activity = String.valueOf(root.getClassName());
        if (googleEntryActivities.contains(activity)) {
            geminiWindows.recordActivity(windowId, activity, true, SystemClock.uptimeMillis());
            return false;
        }
        if (BlockRules.GeminiWindows.geminiActivity(activity)) {
            geminiWindows.recordActivity(windowId, activity, false, SystemClock.uptimeMillis());
            return true;
        }
        if (!geminiWindows.needsTitle(windowId)) return geminiWindows.allows(windowId, -1);
        AccessibilityWindowInfo window = root.getWindow();
        if (window == null) {
            return geminiWindows.recordHiddenMenu(windowId, activity, SystemClock.uptimeMillis());
        }
        try {
            if (geminiWindows.inspectTitle(windowId, window.getTitle())) return true;
            int parentId = -1;
            int anchorId = -1;
            AccessibilityWindowInfo parent = window.getParent();
            if (parent != null) {
                try {
                    parentId = parent.getId();
                    if (geminiWindows.recordAttached(windowId, parentId, activity)) return true;
                } finally {
                    parent.recycle();
                }
            }
            AccessibilityNodeInfo anchor = window.getAnchor();
            if (anchor != null) {
                try {
                    if (BlockRules.GOOGLE.equals(String.valueOf(anchor.getPackageName()))
                            || BlockRules.GEMINI.equals(String.valueOf(anchor.getPackageName()))) {
                        anchorId = anchor.getWindowId();
                        if (geminiWindows.recordAttached(windowId, anchorId, activity)) return true;
                    }
                } finally {
                    anchor.recycle();
                }
            }
            if (geminiWindows.recordMenu(windowId, activity, SystemClock.uptimeMillis())) return true;
            if (verifyVisibleMenu(window, activity, parentId, anchorId)) return true;
            return parentId < 0 && anchorId < 0
                    && geminiWindows.recordHiddenMenu(windowId, activity, SystemClock.uptimeMillis());
        } finally {
            window.recycle();
        }
    }

    private boolean verifyVisibleMenu(AccessibilityWindowInfo popup, String activity, int parent, int anchor) {
        Rect bounds = new Rect();
        popup.getBoundsInScreen(bounds);
        if (bounds.isEmpty()) return false;
        List<AccessibilityWindowInfo> visible = service.getWindows();
        try {
            for (AccessibilityWindowInfo base : visible) {
                if (base.getType() != AccessibilityWindowInfo.TYPE_APPLICATION
                        || base.getLayer() >= popup.getLayer()) continue;
                if (android.os.Build.VERSION.SDK_INT >= 30 && base.getDisplayId() != popup.getDisplayId()) continue;
                Rect baseBounds = new Rect();
                base.getBoundsInScreen(baseBounds);
                if (!Rect.intersects(bounds, baseBounds)) continue;
                // Windows are ordered top to bottom. Do not look past a different app
                // for a background Gemini window, even in split screen.
                boolean attached = base.getId() == parent || base.getId() == anchor;
                if (!attached && (parent >= 0 || anchor >= 0)) return false;
                if (!attached && geminiWindows.foregroundGeminiIs(base.getId())) {
                    return baseBounds.contains(bounds) && geminiWindows.recordOverlay(
                            popup.getId(), activity, base.getId(), SoftBlocker.obscures(popup, base));
                }
                if (!attached && !baseBounds.contains(bounds)) return false;
                AccessibilityNodeInfo owner = base.getRoot();
                if (owner == null) return false;
                try {
                    String ownerClass = String.valueOf(owner.getClassName());
                    if (!owner.isVisibleToUser() || googleEntryActivities.contains(ownerClass)) return false;
                    return geminiWindows.restoreMenu(popup.getId(), activity, base.getId(),
                            String.valueOf(owner.getPackageName()), ownerClass, attached);
                } finally {
                    owner.recycle();
                }
            }
        } finally {
            for (AccessibilityWindowInfo window : visible) window.recycle();
        }
        return false;
    }
}
