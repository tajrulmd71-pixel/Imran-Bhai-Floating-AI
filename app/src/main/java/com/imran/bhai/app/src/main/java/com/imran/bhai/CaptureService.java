package com.imran.bhai;

import android.app.Service;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

public class CaptureService extends Service {

    private WindowManager wm;
    private TextView panel;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private TextRecognizer recognizer;

    private final AtomicBoolean busy = new AtomicBoolean(false);

    @Override
    public void onCreate() {
        super.onCreate();

        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    "floating",
                    "Floating AI",
                    NotificationManager.IMPORTANCE_LOW
            );

            getSystemService(NotificationManager.class)
                    .createNotificationChannel(channel);
        }

        Notification notification;

        if (Build.VERSION.SDK_INT >= 26) {
            notification = new Notification.Builder(this, "floating")
                    .setContentTitle("IMRAN BHAI")
                    .setContentText("Screen analysis running")
                    .setSmallIcon(android.R.drawable.ic_menu_view)
                    .build();
        } else {
            notification = new Notification.Builder(this)
                    .setContentTitle("IMRAN BHAI")
                    .setContentText("Screen analysis running")
                    .setSmallIcon(android.R.drawable.ic_menu_view)
                    .build();
        }

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                    1,
                    notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            );
        } else {
            startForeground(1, notification);
        }

        recognizer = TextRecognition.getClient(
                TextRecognizerOptions.DEFAULT_OPTIONS
        );
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {

        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        int resultCode = intent.getIntExtra("resultCode", 0);
        Intent data = intent.getParcelableExtra("data");

        if (data == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        try {
            MediaProjectionManager manager =
                    (MediaProjectionManager)
                    getSystemService(MEDIA_PROJECTION_SERVICE);

            projection = manager.getMediaProjection(resultCode, data);

            if (projection == null) {
                stopSelf();
                return START_NOT_STICKY;
            }

            projection.registerCallback(
                    new MediaProjection.Callback() {
                        @Override
                        public void onStop() {
                            stopSelf();
                        }
                    },
                    new Handler(Looper.getMainLooper())
            );

            showPanel();
            startCapture();

        } catch (Exception e) {
            stopSelf();
        }

        return START_NOT_STICKY;
    }

    private void showPanel() {

        wm = (WindowManager) getSystemService(WINDOW_SERVICE);

        panel = new TextView(this);
        panel.setText("স্ক্রিন পড়ছি...");
        panel.setTextColor(0xFFFFFFFF);
        panel.setTextSize(15);
        panel.setPadding(22, 18, 22, 18);
        panel.setBackgroundColor(0xEE171720);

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
        params.x = 20;
        params.y = 180;

        wm.addView(panel, params);
    }

    private void startCapture() {

        android.util.DisplayMetrics metrics =
                getResources().getDisplayMetrics();

        int width = metrics.widthPixels;
        int height = metrics.heightPixels;
        int density = metrics.densityDpi;

        reader = ImageReader.newInstance(
                width,
                height,
                PixelFormat.RGBA_8888,
                2
        );

        reader.setOnImageAvailableListener(source -> {

            Image image = source.acquireLatestImage();

            if (image == null) return;

            if (!busy.compareAndSet(false, true)) {
                image.close();
                return;
            }

            Bitmap bitmap = null;

            try {
                Image.Plane[] planes = image.getPlanes();

                ByteBuffer buffer = planes[0].getBuffer();

                int pixelStride = planes[0].getPixelStride();
                int rowStride = planes[0].getRowStride();

                int rowPadding =
                        rowStride - pixelStride * width;

                int bitmapWidth =
                        width + rowPadding / pixelStride;

                Bitmap fullBitmap = Bitmap.createBitmap(
                        bitmapWidth,
                        height,
                        Bitmap.Config.ARGB_8888
                );

                fullBitmap.copyPixelsFromBuffer(buffer);

                bitmap = Bitmap.createBitmap(
                        fullBitmap,
                        0,
                        0,
                        width,
                        height
                );

                if (bitmap != fullBitmap) {
                    fullBitmap.recycle();
                }

            } catch (Exception e) {
                image.close();
                busy.set(false);
                return;
            }

            image.close();

            Bitmap finalBitmap = bitmap;

            InputImage input =
                    InputImage.fromBitmap(finalBitmap, 0);

            recognizer.process(input)
                    .addOnSuccessListener(result -> {

                        int big = 0;
                        int small = 0;

                        for (char c : result.getText().toCharArray()) {
                            if (Character.isDigit(c)) {
                                int n = Character.digit(c, 10);

                                if (n >= 5) {
                                    big++;
                                } else {
                                    small++;
                                }
                            }
                        }

                        String guess;

                        if (big > small) {
                            guess = "SMALL হতে পারে";
                        } else if (small > big) {
                            guess = "BIG হতে পারে";
                        } else {
                            guess = "আরও ফল দরকার";
                        }

                        if (panel != null) {
                            panel.setText(
                                    "BIG: " + big +
                                    "\nSMALL: " + small +
                                    "\nঅনুমান: " + guess +
                                    "\nনিশ্চিত ফল নয়"
                            );
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (panel != null) {
                            panel.setText("স্ক্রিন বিশ্লেষণ করা যায়নি");
                        }
                    })
                    .addOnCompleteListener(task -> {

                        finalBitmap.recycle();
                        busy.set(false);
                    });

        }, new Handler(Looper.getMainLooper()));

        display = projection.createVirtualDisplay(
                "FloatingAI",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.getSurface(),
                null,
                null
        );
    }

    @Override
    public void onDestroy() {

        if (display != null) {
            display.release();
            display = null;
        }

        if (reader != null) {
            reader.close();
            reader = null;
        }

        if (projection != null) {
            projection.stop();
            projection = null;
        }

        if (recognizer != null) {
            recognizer.close();
            recognizer = null;
        }

        if (panel != null && wm != null) {
            wm.removeView(panel);
            panel = null;
        }

        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
