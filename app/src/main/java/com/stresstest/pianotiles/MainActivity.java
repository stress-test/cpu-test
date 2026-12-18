package com.stresstest.pianotiles;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private TextView status;
    private Switch enabled;
    private SeekBar threshold;
    private TextView thresholdValue;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("bot", MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(28, 34, 28, 28);
        root.setBackgroundColor(0xff0c1220);

        TextView title = new TextView(this);
        title.setText("PIANO TILES\nAUTO PLAYER");
        title.setTextColor(0xffffffff);
        title.setTextSize(27);
        title.setGravity(Gravity.CENTER);
        title.setLetterSpacing(0.04f);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView subtitle = new TextView(this);
        subtitle.setText("Nhận diện ô đen • Theo dõi chuyển động • Tự chạm 4 làn");
        subtitle.setTextColor(0xffaebbd2);
        subtitle.setTextSize(13);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, 12, 0, 28);
        root.addView(subtitle);

        Button access = new Button(this);
        access.setText("1. MỞ CÀI ĐẶT TRỢ NĂNG");
        access.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(access);

        enabled = new Switch(this);
        enabled.setText("2. BẬT TỰ ĐỘNG CHẠM");
        enabled.setTextColor(0xffffffff);
        enabled.setTextSize(17);
        enabled.setPadding(0, 26, 0, 18);
        enabled.setChecked(prefs.getBoolean("enabled", false));
        root.addView(enabled);
        enabled.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean("enabled", checked).apply());

        TextView label = new TextView(this);
        label.setText("Ngưỡng nhận diện ô đen");
        label.setTextColor(0xffffffff);
        label.setTextSize(15);
        label.setPadding(0, 20, 0, 4);
        root.addView(label);

        thresholdValue = new TextView(this);
        thresholdValue.setTextColor(0xff9eb5da);
        root.addView(thresholdValue);

        threshold = new SeekBar(this);
        threshold.setMax(47);
        threshold.setProgress(Math.max(0, Math.min(47,
                prefs.getInt("threshold", 58) - 35)));
        root.addView(threshold);
        updateThreshold(threshold.getProgress() + 35);
        threshold.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int value = progress + 35;
                prefs.edit().putInt("threshold", value).apply();
                updateThreshold(value);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });

        TextView note = new TextView(this);
        note.setText("Cách dùng: mở Piano Tiles 2 trước, vào màn chơi rồi bật tự động. Cấp quyền Trợ năng cho ứng dụng. Tắt bot khi thoát game.\n\nLưu ý: tốc độ và giao diện từng chế độ có thể ảnh hưởng độ chính xác.");
        note.setTextColor(0xffaebbd2);
        note.setTextSize(13);
        note.setPadding(0, 24, 0, 0);
        root.addView(note);

        status = new TextView(this);
        status.setText("Trạng thái: chờ cấp quyền Trợ năng");
        status.setTextColor(0xff70d6bd);
        status.setTextSize(14);
        status.setPadding(0, 20, 0, 0);
        root.addView(status);

        setContentView(root);
    }

    private void updateThreshold(int value) {
        if (thresholdValue != null) thresholdValue.setText(value + "% pixel tối cần có trong một hàng");
    }

    @Override protected void onResume() {
        super.onResume();
        if (status != null) {
            status.setText(enabled != null && enabled.isChecked()
                    ? "Trạng thái: đã bật tự động chạm"
                    : "Trạng thái: sẵn sàng");
        }
    }
}
