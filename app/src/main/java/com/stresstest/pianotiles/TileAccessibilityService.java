package com.stresstest.pianotiles;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback;
import android.accessibilityservice.GestureDescription;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Path;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * On-device four-lane tile detector.
 *
 * It scans the whole playable vertical region, groups dark horizontal rows into
 * tile candidates, estimates downward velocity between screenshots and taps
 * shortly before a candidate reaches the lower target line.
 */
public class TileAccessibilityService extends AccessibilityService {
    private static final long SCAN_INTERVAL_MS = 75L;
    private static final long MIN_TAP_INTERVAL_MS = 90L;
    private static final float PLAY_TOP = 0.28f;
    private static final float PLAY_BOTTOM = 0.91f;
    private static final float TARGET_Y = 0.855f;
    private static final float MIN_TILE_HEIGHT = 0.028f;
    private static final float MAX_TILE_HEIGHT = 0.24f;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Executor mainExecutor = command -> handler.post(command);
    private boolean screenshotBusy;
    private boolean wasEnabled;
    private final long[] lastTapAt = new long[4];
    private final float[] previousBottom = new float[4];
    private final long[] previousAt = new long[4];
    private final float[] lastTappedBottom = new float[4];
    private final long[] lastTappedAt = new long[4];

    private final Runnable scanLoop = new Runnable() {
        @Override public void run() {
            scan();
            handler.postDelayed(this, SCAN_INTERVAL_MS);
        }
    };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        handler.removeCallbacks(scanLoop);
        handler.post(scanLoop);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { }

    @Override public void onDestroy() {
        handler.removeCallbacks(scanLoop);
        super.onDestroy();
    }

    private boolean isEnabled() {
        return getSharedPreferences("bot", MODE_PRIVATE).getBoolean("enabled", false);
    }

    private void resetTracking() {
        for (int i = 0; i < 4; i++) {
            previousBottom[i] = -1f;
            previousAt[i] = 0L;
            lastTappedBottom[i] = -1f;
            lastTappedAt[i] = 0L;
            lastTapAt[i] = 0L;
        }
    }

    private void scan() {
        boolean enabled = isEnabled();
        if (!enabled) {
            if (wasEnabled) resetTracking();
            wasEnabled = false;
            return;
        }
        if (!wasEnabled) {
            resetTracking();
            wasEnabled = true;
        }
        if (screenshotBusy || Build.VERSION.SDK_INT < 30) return;

        screenshotBusy = true;
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult result) {
                    Bitmap bitmap = null;
                    HardwareBuffer buffer = null;
                    try {
                        buffer = result.getHardwareBuffer();
                        bitmap = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                        if (bitmap != null && !bitmap.isRecycled()) detectTiles(bitmap);
                    } catch (Throwable ignored) {
                        // Some devices/ROMs can reject screenshots temporarily.
                    } finally {
                        if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
                        if (buffer != null) buffer.close();
                        screenshotBusy = false;
                    }
                }

                @Override public void onFailure(int errorCode) {
                    screenshotBusy = false;
                }
            });
        } catch (Throwable ignored) {
            screenshotBusy = false;
        }
    }

    private static final class Tile {
        final int top;
        final int bottom;
        Tile(int top, int bottom) { this.top = top; this.bottom = bottom; }
    }

    private void detectTiles(Bitmap bitmap) {
        final int width = bitmap.getWidth();
        final int height = bitmap.getHeight();
        if (width < 200 || height < 400) return;

        int minDarkPercent = getSharedPreferences("bot", MODE_PRIVATE).getInt("threshold", 58);
        minDarkPercent = Math.max(35, Math.min(82, minDarkPercent));
        int yStart = (int)(height * PLAY_TOP);
        int yEnd = (int)(height * PLAY_BOTTOM);
        int minHeight = Math.max(8, (int)(height * MIN_TILE_HEIGHT));
        int maxHeight = (int)(height * MAX_TILE_HEIGHT);
        int target = (int)(height * TARGET_Y);
        long now = android.os.SystemClock.uptimeMillis();

        // Work in four independent lanes. Avoid lane borders and sample a modest
        // number of x positions so the detector remains light on the phone CPU.
        for (int lane = 0; lane < 4; lane++) {
            int laneLeft = (int)(width * lane / 4f);
            int laneRight = (int)(width * (lane + 1) / 4f);
            int x1 = laneLeft + (int)((laneRight - laneLeft) * 0.18f);
            int x2 = laneRight - (int)((laneRight - laneLeft) * 0.18f);
            int samples = 15;
            boolean[] darkRows = new boolean[yEnd - yStart];

            for (int y = yStart; y < yEnd; y++) {
                int dark = 0;
                for (int s = 0; s < samples; s++) {
                    int x = x1 + (x2 - x1) * s / (samples - 1);
                    int color = bitmap.getPixel(x, y);
                    int luminance = (Color.red(color) * 299
                            + Color.green(color) * 587
                            + Color.blue(color) * 114) / 1000;
                    if (luminance < 72) dark++;
                }
                darkRows[y - yStart] = dark * 100 >= minDarkPercent * samples;
            }

            // Bridge tiny anti-aliasing gaps before extracting vertical runs.
            for (int i = 1; i < darkRows.length - 1; i++) {
                if (darkRows[i - 1] && darkRows[i + 1]) darkRows[i] = true;
            }

            List<Tile> tiles = new ArrayList<>();
            int i = 0;
            while (i < darkRows.length) {
                if (!darkRows[i]) { i++; continue; }
                int start = i;
                while (i < darkRows.length && darkRows[i]) i++;
                int end = i - 1;
                int runHeight = end - start + 1;
                if (runHeight >= minHeight && runHeight <= maxHeight) {
                    tiles.add(new Tile(yStart + start, yStart + end));
                }
            }

            // Choose the lowest plausible tile in this lane. A tile is only
            // tapped once; a fresh tile is recognized after the old one moves on.
            Tile selected = null;
            for (Tile tile : tiles) {
                if (tile.bottom <= target + height * 0.075f
                        && (selected == null || tile.bottom > selected.bottom)) {
                    selected = tile;
                }
            }

            if (selected == null) {
                if (previousAt[lane] != 0L && now - previousAt[lane] > 500L) {
                    previousBottom[lane] = -1f;
                    previousAt[lane] = 0L;
                }
                continue;
            }

            float bottom = selected.bottom;
            float velocity = 0f;
            if (previousBottom[lane] >= 0f && now > previousAt[lane]) {
                float dt = now - previousAt[lane];
                float delta = bottom - previousBottom[lane];
                if (delta > 0f && dt > 0f) velocity = delta / dt;
            }
            previousBottom[lane] = bottom;
            previousAt[lane] = now;

            float distance = target - bottom;
            boolean nearTarget = distance >= -height * 0.018f
                    && distance <= height * 0.045f;
            boolean predictedSoon = velocity > 0.05f
                    && distance > height * 0.012f
                    && distance / velocity <= 105f;
            boolean passedTarget = distance < -height * 0.018f;

            boolean sameTileAlreadyTapped = lastTappedBottom[lane] >= 0f
                    && Math.abs(bottom - lastTappedBottom[lane]) < height * 0.19f
                    && now - lastTappedAt[lane] < 850L;

            if ((nearTarget || predictedSoon) && !passedTarget
                    && !sameTileAlreadyTapped
                    && now - lastTapAt[lane] >= MIN_TAP_INTERVAL_MS) {
                int tapX = (laneLeft + laneRight) / 2;
                int tapY = Math.min(height - 2, Math.max(1, target));
                tap(tapX, tapY);
                lastTapAt[lane] = now;
                lastTappedBottom[lane] = bottom;
                lastTappedAt[lane] = now;
            }

            if (passedTarget && now - lastTappedAt[lane] > 250L) {
                lastTappedBottom[lane] = -1f;
                lastTappedAt[lane] = 0L;
            }
        }
    }

    private void tap(int x, int y) {
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, 28);
        dispatchGesture(new GestureDescription.Builder().addStroke(stroke).build(),
                null, null);
    }
}
