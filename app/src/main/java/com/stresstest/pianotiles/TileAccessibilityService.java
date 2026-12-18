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
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

public class TileAccessibilityService extends AccessibilityService {
    private static final long INTERVAL = 70L;
    private static final long TAP_GAP = 95L;
    private static final float SCAN_TOP = 0.24f;
    private static final float SCAN_BOTTOM = 0.94f;
    private static final float TARGET = 0.855f;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Executor executor = command -> handler.post(command);
    private boolean busy;
    private boolean enabledBefore;
    private final long[] lastTap = new long[4];
    private final long[] previousTime = new long[4];
    private final float[] previousBottom = new float[4];
    private final float[] tappedBottom = new float[4];
    private final long[] tappedTime = new long[4];

    private final Runnable loop = new Runnable() {
        @Override public void run() {
            scan();
            handler.postDelayed(this, INTERVAL);
        }
    };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        handler.removeCallbacks(loop);
        getSharedPreferences("bot", MODE_PRIVATE).edit()
                .putBoolean("service_connected", true).apply();
        handler.post(loop);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { }

    @Override public void onDestroy() {
        handler.removeCallbacks(loop);
        getSharedPreferences("bot", MODE_PRIVATE).edit()
                .putBoolean("service_connected", false).apply();
        super.onDestroy();
    }

    private void reset() {
        for (int i = 0; i < 4; i++) {
            lastTap[i] = 0L;
            previousTime[i] = 0L;
            previousBottom[i] = -1f;
            tappedBottom[i] = -1f;
            tappedTime[i] = 0L;
        }
    }

    private void scan() {
        boolean enabled = getSharedPreferences("bot", MODE_PRIVATE)
                .getBoolean("enabled", false);
        if (!enabled) {
            if (enabledBefore) reset();
            enabledBefore = false;
            return;
        }
        if (!enabledBefore) { reset(); enabledBefore = true; }
        if (busy || Build.VERSION.SDK_INT < 30) return;

        busy = true;
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, executor, new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult result) {
                    Bitmap bitmap = null;
                    HardwareBuffer buffer = null;
                    try {
                        buffer = result.getHardwareBuffer();
                        bitmap = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                        if (bitmap != null && !bitmap.isRecycled()) analyze(bitmap);
                        getSharedPreferences("bot", MODE_PRIVATE).edit()
                                .putLong("last_screenshot", System.currentTimeMillis())
                                .putInt("screenshot_error", 0).apply();
                    } catch (Throwable error) {
                        recordError(2);
                    } finally {
                        if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
                        if (buffer != null) buffer.close();
                        busy = false;
                    }
                }

                @Override public void onFailure(int errorCode) {
                    recordError(errorCode);
                    busy = false;
                }
            });
        } catch (Throwable error) {
            recordError(-1);
            busy = false;
        }
    }

    private void recordError(int code) {
        getSharedPreferences("bot", MODE_PRIVATE).edit()
                .putInt("screenshot_error", code).apply();
    }

    private static final class Tile {
        final int bottom;
        Tile(int bottom) { this.bottom = bottom; }
    }

    private void analyze(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (width < 200 || height < 400) return;

        int sensitivity = getSharedPreferences("bot", MODE_PRIVATE)
                .getInt("threshold", 42);
        sensitivity = Math.max(30, Math.min(78, sensitivity));
        int y0 = (int)(height * SCAN_TOP);
        int y1 = (int)(height * SCAN_BOTTOM);
        int minRun = Math.max(10, (int)(height * 0.025f));
        int maxRun = (int)(height * 0.25f);
        int target = (int)(height * TARGET);
        long now = SystemClock.uptimeMillis();
        int taps = 0;

        for (int lane = 0; lane < 4; lane++) {
            int left = (int)(width * lane / 4f);
            int right = (int)(width * (lane + 1) / 4f);
            int x0 = left + (int)((right-left) * 0.12f);
            int x1 = right - (int)((right-left) * 0.12f);
            int samples = 19;
            boolean[] row = new boolean[y1-y0];

            for (int y=y0; y<y1; y++) {
                int dark=0;
                for (int s=0; s<samples; s++) {
                    int x=x0+(x1-x0)*s/(samples-1);
                    int c=bitmap.getPixel(x,y);
                    int lum=(Color.red(c)*299+Color.green(c)*587+Color.blue(c)*114)/1000;
                    if (lum < 82) dark++;
                }
                row[y-y0] = dark*100 >= sensitivity*samples;
            }

            // Fill one- and two-row breaks caused by borders and anti-aliasing.
            for (int k=1; k<row.length-2; k++) {
                if (row[k-1] && (row[k+1] || row[k+2])) row[k]=true;
            }

            Tile best=null;
            int k=0;
            while (k<row.length) {
                if (!row[k]) { k++; continue; }
                int start=k;
                while (k<row.length && row[k]) k++;
                int run=k-start;
                if (run>=minRun && run<=maxRun) {
                    int bottom=y0+k-1;
                    if (bottom<=target+(int)(height*0.065f)
                            && (best==null || bottom>best.bottom)) best=new Tile(bottom);
                }
            }

            if (best==null) {
                if (now-previousTime[lane]>600L) {
                    previousBottom[lane]=-1f;
                    previousTime[lane]=0L;
                }
                if (now-tappedTime[lane]>1000L) tappedBottom[lane]=-1f;
                continue;
            }

            float bottom=best.bottom;
            float velocity=0f;
            if (previousBottom[lane]>=0f && now>previousTime[lane]) {
                float dt=now-previousTime[lane];
                float dy=bottom-previousBottom[lane];
                if (dy>0f) velocity=dy/dt;
            }
            previousBottom[lane]=bottom;
            previousTime[lane]=now;

            float distance=target-bottom;
            boolean atLine=distance>=-height*0.025f && distance<=height*0.035f;
            boolean approaching=velocity>0.04f && distance>height*0.008f
                    && distance/velocity<=85f;
            boolean sameTile=tappedBottom[lane]>=0f
                    && Math.abs(bottom-tappedBottom[lane])<height*0.17f
                    && now-tappedTime[lane]<900L;

            if ((atLine || approaching) && !sameTile
                    && now-lastTap[lane]>=TAP_GAP) {
                tapAt(bitmap, (left+right)/2, target);
                lastTap[lane]=now;
                tappedBottom[lane]=bottom;
                tappedTime[lane]=now;
                taps++;
            }
        }

        if (taps>0) {
            getSharedPreferences("bot", MODE_PRIVATE).edit()
                    .putLong("last_tap", System.currentTimeMillis())
                    .putInt("tap_count", getSharedPreferences("bot", MODE_PRIVATE)
                            .getInt("tap_count",0)+taps).apply();
        }
    }

    private void tapAt(Bitmap bitmap, int bitmapX, int bitmapY) {
        // Screenshot buffers and accessibility gestures can use different
        // pixel dimensions on high-density / scaled displays. Map coordinates.
        DisplayMetrics metrics = new DisplayMetrics();
        try {
            WindowManager wm=(WindowManager)getSystemService(WINDOW_SERVICE);
            Display display=wm.getDefaultDisplay();
            display.getRealMetrics(metrics);
        } catch (Throwable ignored) {
            metrics.widthPixels=bitmap.getWidth();
            metrics.heightPixels=bitmap.getHeight();
        }
        float sx=metrics.widthPixels/(float)bitmap.getWidth();
        float sy=metrics.heightPixels/(float)bitmap.getHeight();
        int x=Math.max(1,Math.min(metrics.widthPixels-2,Math.round(bitmapX*sx)));
        int y=Math.max(1,Math.min(metrics.heightPixels-2,Math.round(bitmapY*sy)));

        Path path=new Path();
        path.moveTo(x,y);
        GestureDescription.StrokeDescription stroke=
                new GestureDescription.StrokeDescription(path,0,32);
        GestureDescription gesture=new GestureDescription.Builder()
                .addStroke(stroke).build();
        dispatchGesture(gesture,new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) {
                getSharedPreferences("bot", MODE_PRIVATE).edit()
                        .putLong("last_gesture_ok",System.currentTimeMillis()).apply();
            }
            @Override public void onCancelled(GestureDescription g) {
                getSharedPreferences("bot", MODE_PRIVATE).edit()
                        .putLong("last_gesture_cancelled",System.currentTimeMillis()).apply();
            }
        },null);
    }
}
