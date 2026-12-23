package com.imran.bhai;

import android.app.*;
import android.content.*;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.*;

public class MainActivity extends Activity {

    private static final int REQUEST_CAPTURE = 100;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(1);
        layout.setPadding(30, 50, 30, 30);
        layout.setBackgroundColor(0xFF101020);

        TextView title = new TextView(this);
        title.setText("ɪᴍʀꫝɴ ʙʜꫝɪ\nFLOATING AI");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(27);
        layout.addView(title);

        Button start = new Button(this);
        start.setText("START FLOATING AI");
        layout.addView(start);

        start.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) {
                Intent i = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
                );
                startActivity(i);
            } else {
                MediaProjectionManager m =
                    (MediaProjectionManager)
                    getSystemService(MEDIA_PROJECTION_SERVICE);

                startActivityForResult(
                    m.createScreenCaptureIntent(),
                    REQUEST_CAPTURE
                );
            }
        });

        setContentView(layout);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);

        if (request == REQUEST_CAPTURE && result == RESULT_OK) {
            Intent service = new Intent(this, CaptureService.class);
            service.putExtra("resultCode", result);
            service.putExtra("data", data);
            startForegroundService(service);
        }
    }
}
