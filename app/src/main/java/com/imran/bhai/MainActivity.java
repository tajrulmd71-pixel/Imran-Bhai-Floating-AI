package com.imran.bhai;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.*;

public class MainActivity extends Activity {

    LinearLayout layout;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(22, 35, 22, 22);
        layout.setBackgroundColor(Color.rgb(5, 10, 27));

        TextView title = new TextView(this);
        title.setText("ɪᴍʀꫝɴ ʙʜꫝɪ");
        title.setTextColor(Color.CYAN);
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        title.setTypeface(null, Typeface.BOLD);
        layout.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("ARTIFICIAL INTELLIGENCE PANEL");
        subtitle.setTextColor(Color.WHITE);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, 10, 0, 25);
        layout.addView(subtitle);

        addInfo("SERVER STATUS", "CONNECTED");
        addInfo("AI ENGINE", "READY");
        addInfo("HISTORY READER", "WAITING FOR DATA");

        TextView target = new TextView(this);
        target.setText("AI ANALYSIS");
        target.setTextColor(Color.CYAN);
        target.setTextSize(23);
        target.setGravity(Gravity.CENTER);
        target.setPadding(0, 35, 0, 20);
        layout.addView(target);

        TextView result = new TextView(this);
        result.setText("WAITING FOR HISTORY");
        result.setTextColor(Color.YELLOW);
        result.setTextSize(20);
        result.setGravity(Gravity.CENTER);
        layout.addView(result);

        Button analyze = new Button(this);
        analyze.setText("START ANALYSIS");
        layout.addView(analyze);

        analyze.setOnClickListener(v ->
            result.setText("NO HISTORY DATA AVAILABLE")
        );

        Button hide = new Button(this);
        hide.setText("CLOSE APP");
        layout.addView(hide);
        hide.setOnClickListener(v -> finish());

        setContentView(layout);
    }

    private void addInfo(String name, String value) {
        TextView item = new TextView(this);
        item.setText(name + "  :  " + value);
        item.setTextColor(Color.WHITE);
        item.setTextSize(16);
        item.setPadding(8, 15, 8, 15);
        layout.addView(item);
    }
}
