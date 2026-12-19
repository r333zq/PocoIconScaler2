package com.custom.pocoiconscaler;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

public class MainActivity extends Activity {

    private SharedPreferences prefs;
    private TextView valueText;
    private SeekBar seekBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Poco Icon Scaler");

        prefs = getSharedPreferences(ScaleProvider.PREFS_NAME, MODE_PRIVATE);
        int percent = ScaleProvider.clamp(
                prefs.getInt(ScaleProvider.KEY_SCALE_PERCENT, ScaleProvider.DEFAULT_PERCENT));

        int pad = dp(20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Размер иконок в POCO Launcher");
        title.setTextSize(18);
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        valueText = new TextView(this);
        valueText.setTextSize(36);
        valueText.setGravity(Gravity.CENTER);
        valueText.setPadding(0, dp(24), 0, dp(8));
        root.addView(valueText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // SeekBar всегда начинается с 0, поэтому храним смещение: значение = 80 + progress
        seekBar = new SeekBar(this);
        seekBar.setMax(ScaleProvider.MAX_PERCENT - ScaleProvider.MIN_PERCENT);
        seekBar.setProgress(percent - ScaleProvider.MIN_PERCENT);
        root.addView(seekBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button reset = new Button(this);
        reset.setText("Сбросить (1.00x)");
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        resetParams.gravity = Gravity.CENTER_HORIZONTAL;
        resetParams.topMargin = dp(16);
        root.addView(reset, resetParams);

        TextView hint = new TextView(this);
        hint.setText("1.00x — стоковый размер.\n\n"
                + "После изменения принудительно остановите лаунчер: "
                + "Настройки → Приложения → POCO Launcher → Остановить.\n\n"
                + "Модуль должен быть включён в LSPosed, а в области действия "
                + "отмечен POCO Launcher.");
        hint.setTextSize(14);
        hint.setPadding(0, dp(32), 0, 0);
        root.addView(hint, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        showValue(percent);

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                int p = ScaleProvider.MIN_PERCENT + progress;
                showValue(p);
                if (fromUser) {
                    save(p);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });

        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                seekBar.setProgress(ScaleProvider.DEFAULT_PERCENT - ScaleProvider.MIN_PERCENT);
                save(ScaleProvider.DEFAULT_PERCENT);
            }
        });

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    private void showValue(int percent) {
        valueText.setText(String.format(Locale.US, "%.2fx", percent / 100f));
    }

    private void save(int percent) {
        prefs.edit().putInt(ScaleProvider.KEY_SCALE_PERCENT, percent).apply();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
