package com.imran.bhai;

import android.app.Service;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.View;
import android.widget.TextView;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CaptureService extends Service {

    private static final String CHANNEL_ID = "imran_bhai_channel";

    private WindowManager windowManager;
    private TextView panel;

    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;

    private HandlerThread handlerThread;
    private Handler handler;

    private TextRecognizer recognizer;

    private boolean processing = false;

    private final LinkedHashMap<String, String> history =
            new LinkedHashMap<>();

    private final Pattern rowPattern = Pattern.compile(
            "(\\d{15,20})\\s*([0-9])\\s*(BIG|SMALL)",
            Pattern.CASE_INSENSITIVE
    );

    @Override
    public void onCreate() {
        super.onCreate();

        createNotification();

        handlerThread = new HandlerThread("HistoryReader");
        handlerThread.start();
        handler = new Handler(handlerThread.getLooper());

        recognizer = TextRecognition.getClient(
                TextRecognizerOptions.DEFAULT_OPTIONS
        );

        createFloatingPanel();
    }

    private void createNotification() {
        NotificationManager nm =
                (NotificationManager) getSystemService(
                        NOTIFICATION_SERVICE
                );

        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel =
                    new NotificationChannel(
                            CHANNEL_ID,
                            "Imran Bhai AI",
                            NotificationManager.IMPORTANCE_LOW
                    );

            nm.createNotificationChannel(channel);
        }

        Notification notification;

        if (Build.VERSION.SDK_INT >= 26) {
            notification = new Notification.Builder(
                    this, CHANNEL_ID
            )
                    .setContentTitle("ɪᴍʀꫝɴ ʙʜꫝɪ")
                    .setContentText("History reader running")
                    .setSmallIcon(android.R.drawable.ic_menu_view)
                    .build();
        } else {
            notification = new Notification.Builder(this)
                    .setContentTitle("ɪᴍʀꫝɴ ʙʜꫝɪ")
                    .setContentText("History reader running")
                    .setSmallIcon(android.R.drawable.ic_menu_view)
                    .build();
        }

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                    1,
                    notification,
                    android.content.pm.ServiceInfo
                            .FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            );
        } else {
            startForeground(1, notification);
        }
    }

    private void createFloatingPanel() {
        windowManager =
                (WindowManager) getSystemService(WINDOW_SERVICE);

        panel = new TextView(this);

        panel.setText(
                "ɪᴍʀꫝɴ ʙʜꫝɪ\n" +
                "History Reader Starting..."
        );

        panel.setTextColor(0xFFFFFFFF);
        panel.setTextSize(14);
        panel.setPadding(20, 18, 20, 18);
        panel.setBackgroundColor(0xEE101030);

        int overlayType;

        if (Build.VERSION.SDK_INT >= 26) {
            overlayType =
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            overlayType =
                    WindowManager.LayoutParams.TYPE_PHONE;
        }

        WindowManager.LayoutParams params =
                new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        overlayType,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                        PixelFormat.TRANSLUCENT
                );

        params.gravity = Gravity.TOP | Gravity.RIGHT;
        params.x = 10;
        params.y = 150;

        try {
            windowManager.addView(panel, params);
        } catch (Exception e) {
            stopSelf();
        }
    }

    @Override
    public int onStartCommand(
            Intent intent,
            int flags,
            int startId
    ) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        int resultCode = intent.getIntExtra(
                "resultCode", 0
        );

        Intent data = intent.getParcelableExtra("data");

        if (data == null) {
            updatePanel("Screen permission missing");
            stopSelf();
            return START_NOT_STICKY;
        }

        try {
            MediaProjectionManager manager =
                    (MediaProjectionManager) getSystemService(
                            MEDIA_PROJECTION_SERVICE
                    );

            projection = manager.getMediaProjection(
                    resultCode, data
            );

            if (projection == null) {
                updatePanel("Screen capture failed");
                stopSelf();
                return START_NOT_STICKY;
            }

            startScreenReader();

        } catch (Exception e) {
            updatePanel("Error: " + e.getMessage());
            stopSelf();
        }

        return START_NOT_STICKY;
    }

    private void startScreenReader() {
        DisplayMetrics metrics = new DisplayMetrics();

        windowManager.getDefaultDisplay().getRealMetrics(metrics);

        int width = metrics.widthPixels;
        int height = metrics.heightPixels;
        int density = metrics.densityDpi;

        imageReader = ImageReader.newInstance(
                width,
                height,
                PixelFormat.RGBA_8888,
                2
        );

        projection.registerCallback(
                new MediaProjection.Callback() {
                    @Override
                    public void onStop() {
                        stopSelf();
                    }
                },
                handler
        );

        virtualDisplay = projection.createVirtualDisplay(
                "ImranBhaiScreen",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader.getSurface(),
                null,
                handler
        );

        imageReader.setOnImageAvailableListener(
                reader -> readScreen(reader),
                handler
        );

        updatePanel(
                "ɪᴍʀꫝɴ ʙʜꫝɪ\n" +
                "Waiting for Hazy Go Win History..."
        );
    }

    private void readScreen(ImageReader reader) {
        if (processing) return;

        Image image = null;
        Bitmap bitmap = null;

        try {
            image = reader.acquireLatestImage();

            if (image == null) return;

            Image.Plane plane = image.getPlanes()[0];

            ByteBuffer buffer = plane.getBuffer();

            int pixelStride = plane.getPixelStride();
            int rowStride = plane.getRowStride();

            int rowPadding =
                    rowStride - pixelStride * image.getWidth();

            int bitmapWidth =
                    image.getWidth() + rowPadding / pixelStride;

            bitmap = Bitmap.createBitmap(
                    bitmapWidth,
                    image.getHeight(),
                    Bitmap.Config.ARGB_8888
            );

            bitmap.copyPixelsFromBuffer(buffer);

            Bitmap cropped = Bitmap.createBitmap(
                    bitmap,
                    0,
                    0,
                    image.getWidth(),
                    image.getHeight()
            );

            if (cropped != bitmap) {
                bitmap.recycle();
                bitmap = cropped;
            }

            image.close();
            image = null;

            processing = true;

            InputImage input = InputImage.fromBitmap(
                    bitmap, 0
            );

            Bitmap finalBitmap = bitmap;

            recognizer.process(input)
                    .addOnSuccessListener(result -> {
                        processHistory(result);
                    })
                    .addOnFailureListener(error -> {
                        updatePanel("Reading error. Retrying...");
                    })
                    .addOnCompleteListener(task -> {
                        processing = false;
                        finalBitmap.recycle();
                    });

        } catch (Exception e) {
            processing = false;

            if (image != null) {
                image.close();
            }

            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
        }
    }

    private void processHistory(Text result) {

        String text = result.getText();

        if (text == null || text.isEmpty()) {
            return;
        }

        String normalized = text
                .toUpperCase(Locale.US)
                .replaceAll("[^A-Z0-9\\s]", " ");

        Matcher matcher = rowPattern.matcher(normalized);

        boolean found = false;

        while (matcher.find()) {

            String period = matcher.group(1);
            String number = matcher.group(2);
            String size = matcher.group(3);

            if (period == null ||
                    number == null ||
                    size == null) {
                continue;
            }

            int value;

            try {
                value = Integer.parseInt(number);
            } catch (Exception e) {
                continue;
            }

            if (value < 0 || value > 9) {
                continue;
            }

            String correctSize =
                    value >= 5 ? "BIG" : "SMALL";

            if (!correctSize.equals(size)) {
                continue;
            }

            history.put(period, correctSize);
            found = true;
        }

        while (history.size() > 50) {
            String firstKey =
                    history.keySet().iterator().next();

            history.remove(firstKey);
        }

        if (found) {
            showAnalysis();
        }
    }

    private void showAnalysis() {

        int big = 0;
        int small = 0;

        int count = 0;

        for (String value : history.values()) {

            if (count >= 10) break;

            if ("BIG".equals(value)) {
                big++;
            } else {
                small++;
            }

            count++;
        }

        if (count == 0) return;

        int bigPercent = big * 100 / count;
        int smallPercent = small * 100 / count;

        String estimate;

        if (bigPercent > smallPercent) {
            estimate = "BIG";
        } else if (smallPercent > bigPercent) {
            estimate = "SMALL";
        } else {
            estimate = "NO CLEAR SIGNAL";
        }

        String display =
                "ɪᴍʀꫝɴ ʙʜꫝɪ\n" +
                "----------------\n" +
                "History: " + history.size() + "\n" +
                "Recent BIG: " + big + "\n" +
                "Recent SMALL: " + small + "\n" +
                "----------------\n" +
                "BIG: " + bigPercent + "%\n" +
                "SMALL: " + smallPercent + "%\n" +
                "----------------\n" +
                "Estimate: " + estimate + "\n" +
                "Sample-based only";

        updatePanel(display);
    }

    private void updatePanel(String message) {
        if (panel == null) return;

        panel.post(() -> panel.setText(message));
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        if (imageReader != null) {
            imageReader.close();
        }

        if (virtualDisplay != null) {
            virtualDisplay.release();
        }

        if (projection != null) {
            projection.stop();
        }

        if (recognizer != null) {
            recognizer.close();
        }

        if (handlerThread != null) {
            handlerThread.quitSafely();
        }

        if (panel != null && windowManager != null) {
            try {
                windowManager.removeView(panel);
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
