package com.scrollfree.app;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.ArrayDeque;
import java.util.List;

/**
 * Watches Instagram and YouTube. When the Reels / Shorts player is on screen:
 *  - outside the schedule (if one is set)  -> do nothing
 *  - daily allowance left                  -> let you watch, count the time
 *  - no allowance left                     -> press "Back" for you
 *
 * Detection has two layers:
 *  1. Known view IDs of the Reels / Shorts players (fast, language independent).
 *  2. Fallback: the "Reels" / "Shorts" bottom tab is the selected tab.
 */
public class BlockerService extends AccessibilityService {

    private static final String INSTAGRAM = "com.instagram.android";
    private static final String YOUTUBE = "com.google.android.youtube";

    /** View IDs used by Instagram's Reels player (several app versions). */
    private static final String[] INSTAGRAM_REEL_IDS = {
            "clips_viewer_view_pager",
            "clips_viewer_container",
            "clips_video_container",
            "root_clips_layout",
    };

    /** View IDs used by YouTube's Shorts player (several app versions). */
    private static final String[] YOUTUBE_SHORTS_IDS = {
            "reel_recycler",
            "reel_player_page_container",
            "reel_watch_player",
            "reel_time_bar",
            "shorts_container",
    };

    /** Bottom-tab ID that, when selected, means you're in Reels. */
    private static final String INSTAGRAM_REELS_TAB_ID = "clips_tab";

    private static final long CHECK_INTERVAL_MS = 250;
    private static final long COOLDOWN_AFTER_BLOCK_MS = 1200;
    private static final long TICK_MS = 1000;
    private static final long MAX_TICK_CREDIT_MS = 2000;
    private static final long ENTER_TOAST_GAP_MS = 60_000;
    private static final int MAX_NODES_SCANNED = 400;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastCheck = 0;
    private long lastBlock = 0;
    private boolean checkPending = false;
    private String pendingPackage = null;

    // Allowance timer state
    private boolean ticking = false;
    private long lastTick = 0;
    private long lastEnterToast = -ENTER_TOAST_GAP_MS;
    private boolean warnedOneMinute = false;

    private final Runnable delayedCheck = new Runnable() {
        @Override public void run() {
            checkPending = false;
            if (pendingPackage != null) check(pendingPackage);
        }
    };

    /** Runs every second while you're watching Reels/Shorts on your allowance. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!ticking) return;
            long now = SystemClock.uptimeMillis();
            long elapsed = Math.min(now - lastTick, MAX_TICK_CREDIT_MS);
            lastTick = now;

            String pkg = currentShortFormPackage();
            if (pkg == null || !Prefs.blockingActiveNow(BlockerService.this) || !screenOn()) {
                stopTicking();
                return;
            }

            long before = Prefs.remainingTodayMs(BlockerService.this);
            Prefs.addUsage(BlockerService.this, elapsed);
            long remaining = Prefs.remainingTodayMs(BlockerService.this);

            if (remaining <= 0) {
                stopTicking();
                block(getString(R.string.toast_time_up, label(pkg)));
                return;
            }
            if (!warnedOneMinute && before > 60_000 && remaining <= 60_000) {
                warnedOneMinute = true;
                toast(getString(R.string.toast_one_minute, label(pkg)));
            }
            handler.postDelayed(this, TICK_MS);
        }
    };

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        if (!Prefs.isEnabled(this)) return;

        String pkg = event.getPackageName().toString();
        if (!INSTAGRAM.equals(pkg) && !YOUTUBE.equals(pkg)) return;

        long now = SystemClock.uptimeMillis();
        if (now - lastBlock < COOLDOWN_AFTER_BLOCK_MS) return;

        // Throttle: at most one scan every CHECK_INTERVAL_MS, but always run a
        // trailing scan so the final screen state is never missed.
        pendingPackage = pkg;
        if (now - lastCheck >= CHECK_INTERVAL_MS) {
            check(pkg);
        } else if (!checkPending) {
            checkPending = true;
            handler.postDelayed(delayedCheck, CHECK_INTERVAL_MS);
        }
    }

    private void check(String pkg) {
        lastCheck = SystemClock.uptimeMillis();
        if (!Prefs.blockingActiveNow(this)) {
            stopTicking();
            return;
        }

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null) return;
        if (!pkg.equals(root.getPackageName().toString())) return;

        if (!isShortForm(root, pkg)) {
            stopTicking();
            return;
        }

        long remaining = Prefs.remainingTodayMs(this);
        if (remaining > 0) {
            startTicking(pkg, remaining);
        } else {
            block(getString(R.string.toast_blocked, label(pkg)));
        }
    }

    // ---- allowance timer -----------------------------------------------------

    private void startTicking(String pkg, long remaining) {
        if (ticking) return;
        ticking = true;
        lastTick = SystemClock.uptimeMillis();
        warnedOneMinute = remaining <= 60_000;
        if (lastTick - lastEnterToast >= ENTER_TOAST_GAP_MS) {
            lastEnterToast = lastTick;
            toast(getString(R.string.toast_left, formatRemaining(remaining), label(pkg)));
        }
        handler.postDelayed(tick, TICK_MS);
    }

    private void stopTicking() {
        if (!ticking) return;
        ticking = false;
        handler.removeCallbacks(tick);
    }

    private String formatRemaining(long ms) {
        long min = (ms + 59_999) / 60_000;
        return min <= 1 ? getString(R.string.less_than_minute) : getString(R.string.n_minutes, min);
    }

    // ---- detection -----------------------------------------------------------

    /** Package name if Reels/Shorts is on screen right now, else null. */
    private String currentShortFormPackage() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null) return null;
        String pkg = root.getPackageName().toString();
        if (!INSTAGRAM.equals(pkg) && !YOUTUBE.equals(pkg)) return null;
        return isShortForm(root, pkg) ? pkg : null;
    }

    private boolean isShortForm(AccessibilityNodeInfo root, String pkg) {
        return INSTAGRAM.equals(pkg) ? isInstagramReels(root) : isYouTubeShorts(root);
    }

    private boolean isInstagramReels(AccessibilityNodeInfo root) {
        if (hasAnyVisibleId(root, INSTAGRAM, INSTAGRAM_REEL_IDS)) return true;
        List<AccessibilityNodeInfo> tabs =
                root.findAccessibilityNodeInfosByViewId(INSTAGRAM + ":id/" + INSTAGRAM_REELS_TAB_ID);
        if (tabs != null) {
            for (AccessibilityNodeInfo t : tabs) {
                if (t != null && t.isSelected()) return true;
            }
        }
        return hasSelectedTabNamed(root, "Reels");
    }

    private boolean isYouTubeShorts(AccessibilityNodeInfo root) {
        if (hasAnyVisibleId(root, YOUTUBE, YOUTUBE_SHORTS_IDS)) return true;
        return hasSelectedTabNamed(root, "Shorts");
    }

    private static boolean hasAnyVisibleId(AccessibilityNodeInfo root, String pkg, String[] ids) {
        for (String id : ids) {
            List<AccessibilityNodeInfo> found = root.findAccessibilityNodeInfosByViewId(pkg + ":id/" + id);
            if (found == null) continue;
            for (AccessibilityNodeInfo n : found) {
                if (n != null && n.isVisibleToUser()) return true;
            }
        }
        return false;
    }

    /** Breadth-first scan for a selected node whose label is exactly {@code name}. */
    private static boolean hasSelectedTabNamed(AccessibilityNodeInfo root, String name) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        int scanned = 0;
        while (!queue.isEmpty() && scanned++ < MAX_NODES_SCANNED) {
            AccessibilityNodeInfo n = queue.poll();
            if (n == null) continue;
            if (n.isSelected() && (matches(n.getContentDescription(), name) || matches(n.getText(), name))) {
                return true;
            }
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo child = n.getChild(i);
                if (child != null) queue.add(child);
            }
        }
        return false;
    }

    private static boolean matches(CharSequence cs, String name) {
        if (cs == null) return false;
        String s = cs.toString().trim();
        return s.equalsIgnoreCase(name) || s.toLowerCase().startsWith(name.toLowerCase() + ",");
    }

    // ---- actions -------------------------------------------------------------

    private static String label(String pkg) {
        return INSTAGRAM.equals(pkg) ? "Reels" : "Shorts";
    }

    private boolean screenOn() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm == null || pm.isInteractive();
    }

    private void block(String message) {
        lastBlock = SystemClock.uptimeMillis();
        performGlobalAction(GLOBAL_ACTION_BACK);
        Prefs.recordBlock(this);
        toast(message);
    }

    private void toast(String message) {
        handler.post(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show());
    }

    @Override
    public void onInterrupt() {
        handler.removeCallbacks(delayedCheck);
        checkPending = false;
        stopTicking();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
