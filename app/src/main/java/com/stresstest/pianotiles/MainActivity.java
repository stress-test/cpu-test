package com.stresstest.pianotiles;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.*;

public class MainActivity extends Activity {
    SharedPreferences prefs;
    TextView status;
    Switch enabled;
    SeekBar threshold;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs=getSharedPreferences("bot",0);
        LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setPadding(28,36,28,28);
        root.setBackgroundColor(0xff101522);
        TextView title=new TextView(this); title.setText("PIANO TILES  AUTO PLAYER"); title.setTextColor(-1); title.setTextSize(23); title.setGravity(Gravity.CENTER); root.addView(title);
        TextView sub=new TextView(this); sub.setText("AI Vision • 4 làn • xử lý trực tiếp trên máy"); sub.setTextColor(0xffaab6ce); sub.setGravity(Gravity.CENTER); sub.setPadding(0,12,0,24); root.addView(sub);
        Button access=new Button(this); access.setText("MỞ CÀI ĐẶT TRỢ NĂNG"); access.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))); root.addView(access);
        enabled=new Switch(this); enabled.setText("BẬT TỰ ĐỘNG CHẠM"); enabled.setTextColor(-1); enabled.setTextSize(18); enabled.setPadding(0,28,0,20); enabled.setChecked(prefs.getBoolean("enabled",false)); root.addView(enabled);
        enabled.setOnCheckedChangeListener((v,c)->prefs.edit().putBoolean("enabled",c).apply());
        TextView label=new TextView(this); label.setText("Độ nhạy nhận diện"); label.setTextColor(-1); label.setPadding(0,18,0,4); root.addView(label);
        threshold=new SeekBar(this); threshold.setMax(180); threshold.setProgress(prefs.getInt("threshold",90)); root.addView(threshold);
        threshold.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean u){prefs.edit().putInt("threshold",p).apply();} public void onStartTrackingTouch(SeekBar s){} public void onStopTrackingTouch(SeekBar s){}});
        status=new TextView(this); status.setText("Lưu ý: chỉ bật khi game đang mở. Hiệu quả phụ thuộc giao diện và tốc độ game."); status.setTextColor(0xffaab6ce); status.setPadding(0,24,0,0); root.addView(status);
        setContentView(root);
    }
}
