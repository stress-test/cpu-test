package com.stresstest.pianotiles;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.hardware.HardwareBuffer;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import java.util.concurrent.Executor;

public class TileAccessibilityService extends AccessibilityService {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean busy=false;
    private long[] lastTap=new long[4];
    private final Executor executor=command->handler.post(command);
    private final Runnable loop=new Runnable(){@Override public void run(){ scan(); handler.postDelayed(this,55); }};
    @Override protected void onServiceConnected(){ super.onServiceConnected(); handler.post(loop); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){}
    @Override public void onInterrupt(){}
    @Override public void onDestroy(){handler.removeCallbacks(loop);super.onDestroy();}

    private void scan(){
        if(busy || !getSharedPreferences("bot",0).getBoolean("enabled",false)) return;
        if(android.os.Build.VERSION.SDK_INT<30) return;
        busy=true;
        takeScreenshot(Display.DEFAULT_DISPLAY,executor,new TakeScreenshotCallback(){
            @Override public void onSuccess(AccessibilityService.ScreenshotResult result){
                Bitmap bmp=null;
                try {
                    HardwareBuffer buffer=result.getHardwareBuffer();
                    bmp=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                    buffer.close();
                    if(bmp!=null) detectAndTap(bmp);
                } catch(Exception ignored){} finally {
                    if(bmp!=null) bmp.recycle();
                    busy=false;
                }
            }
            @Override public void onFailure(int errorCode){busy=false;}
        });
    }

    private void detectAndTap(Bitmap b){
        int w=b.getWidth(), h=b.getHeight();
        int y=(int)(h*0.79f);
        int threshold=getSharedPreferences("bot",0).getInt("threshold",90);
        long now=System.currentTimeMillis();
        for(int lane=0;lane<4;lane++){
            int x=(int)(w*(lane+0.5f)/4f);
            int dark=0, samples=0;
            for(int dy=-5;dy<=5;dy+=2) for(int dx=-7;dx<=7;dx+=3){
                int px=Math.max(0,Math.min(w-1,x+dx)), py=Math.max(0,Math.min(h-1,y+dy));
                int c=b.getPixel(px,py);
                int lum=(Color.red(c)*299+Color.green(c)*587+Color.blue(c)*114)/1000;
                if(lum<65) dark++;
                samples++;
            }
            boolean candidate=dark*100/samples >= Math.max(15,Math.min(95,threshold));
            if(candidate && now-lastTap[lane]>145){
                lastTap[lane]=now;
                tap(x,y);
            }
        }
    }
    private void tap(int x,int y){
        Path p=new Path(); p.moveTo(x,y);
        GestureDescription.StrokeDescription s=new GestureDescription.StrokeDescription(p,0,35);
        dispatchGesture(new GestureDescription.Builder().addStroke(s).build(),null,null);
    }
}
