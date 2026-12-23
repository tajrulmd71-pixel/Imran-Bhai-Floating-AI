package com.imran.bhai;

import android.app.*;
import android.content.*;
import android.graphics.PixelFormat;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.util.concurrent.atomic.AtomicBoolean;

public class CaptureService extends Service {

    private WindowManager wm;
    private TextView panel;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private final AtomicBoolean busy = new AtomicBoolean(false);

    @Override
    public void onCreate() {
        super.onCreate();

        NotificationChannel channel = new NotificationChannel(
            "floating", "Floating AI", NotificationManager.IMPORTANCE_LOW
        );

        getSystemService(NotificationManager.class)
            .createNotificationChannel(channel);

        Notification notification = new Notification.Builder(this, "floating")
            .setContentTitle("ɪᴍʀꫝɴ ʙʜꫝɪ")
            .setContentText("Screen analysis running")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build();

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(1, notification);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        int result = intent.getIntExtra("resultCode", 0);
        Intent data = intent.getParcelableExtra("data");

        MediaProjectionManager manager =
            (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);

        projection = manager.getMediaProjection(result, data);

        projection.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                stopSelf();
            }
        }, new Handler(Looper.getMainLooper()));

        showPanel();
        startCapture();

        return START_NOT_STICKY;
    }

    private void showPanel() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);

        panel = new TextView(this);
        panel.setText("ɪᴍʀꫝɴ ʙʜꫝɪ\\nস্ক্রিন পড়ছি...");
        panel.setTextColor(0xffffffff);
        panel.setTextSize(15);
        panel.setPadding(22, 18, 22, 18);
        panel.setBackgroundColor(0xee17172e);

        int type = Build.VERSION.SDK_INT >= 26
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;

        WindowManager.LayoutParams params =
            new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            );

        params.gravity = Gravity.TOP | Gravity.RIGHT;
        params.y = 180;
        wm.addView(panel, params);
    }

    private void startCapture() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();

        reader = ImageReader.newInstance(
            dm.widthPixels, dm.heightPixels,
            PixelFormat.RGBA_8888, 2
        );

        reader.setOnImageAvailableListener(r -> {
            Image image = r.acquireLatestImage();

            if (image == null) return;

            if (!busy.compareAndSet(false, true)) {
                image.close();
                return;
            }

            InputImage input = InputImage.fromMediaImage(image, 0);

            TextRecognizer recognizer =
                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

            recognizer.process(input)
                .addOnSuccessListener(result -> {
                    int big = 0, small = 0;

                    for (char c : result.getText().toCharArray()) {
                        if (Character.isDigit(c)) {
                            int n = Character.digit(c, 10);
                            if (n >= 5) big++;
                            else small++;
                        }
                    }

                    String guess = big > small ? "SMALL হতে পারে"
                        : small > big ? "BIG হতে পারে"
                        : "আরও ফল দরকার";

                    panel.setText(
                        "ɪᴍʀꫝɴ ʙʜꫝɪ\\n" +
                        "BIG: " + big + " | SMALL: " + small +
                        "\\nপরের অনুমান: " + guess +
                        "\\nএটি নিশ্চিত ফল নয়"
                    );
                })
                .addOnCompleteListener(task -> {
                    image.close();
                    busy.set(false);
                });

        }, new Handler(Looper.getMainLooper()));

        display = projection.createVirtualDisplay(
            "FloatingAI",
            dm.widthPixels,
            dm.heightPixels,
            dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.getSurface(),
            null,
            null
        );
    }

    @Override
    public void onDestroy() {
        if (display != null) display.release();
        if (reader != null) reader.close();
        if (projection != null) projection.stop();
        if (panel != null && wm != null) wm.removeView(panel);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
