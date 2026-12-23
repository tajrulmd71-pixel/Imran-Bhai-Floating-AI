package com.imran.bhai;

import android.app.Service;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.Context;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CaptureService extends Service {

    private static final String CHANNEL_ID = "imran_bhai_channel";
    private static final int NOTIFICATION_ID = 1;

    private WindowManager windowManager;
    private TextView panel;

    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;

    private HandlerThread handlerThread;
    private Handler handler;
    private Handler mainHandler;

    private TextRecognizer recognizer;

    private volatile boolean processing = false;
    private long lastCaptureTime = 0;

    private final Map<String, String> history =
            new LinkedHashMap<>();

    private static final Pattern PERIOD_PATTERN =
            Pattern.compile("20\\d{13,}");

    private static class Word {
        String text;
        Rect box;
        int centerY;

        Word(String text, Rect box) {
            this.text = text;
            this.box = box;
            this.centerY = (box.top + box.bottom) / 2;
        }
    }

    private static class HistoryRow {
        String period = "";
        String number = "";
        String size = "";

        int centerY;
    }

    @Override
    public void onCreate() {
        super.onCreate();

        mainHandler = new Handler(getMainLooper());

        handlerThread = new HandlerThread("HistoryReader");
        handlerThread.start();
        handler = new Handler(handlerThread.getLooper());

        recognizer = TextRecognition.getClient(
                TextRecognizerOptions.DEFAULT_OPTIONS
        );

        createNotification();
        createFloatingPanel();
    }

    private void createNotification() {
        NotificationManager manager =
                (NotificationManager)
                        getSystemService(NOTIFICATION_SERVICE);

        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel =
                    new NotificationChannel(
                            CHANNEL_ID,
                            "History Reader",
                            NotificationManager.IMPORTANCE_LOW
                    );

            manager.createNotificationChannel(channel);
        }

        Notification notification;

        if (Build.VERSION.SDK_INT >= 26) {
            notification = new Notification.Builder(this, CHANNEL_ID)
                    .setContentTitle("ɪᴍʀꫝɴ ʙʜꫝɪ")
                    .setContentText("Hazy Go Win History Reader")
                    .setSmallIcon(android.R.drawable.ic_menu_view)
                    .build();
        } else {
            notification = new Notification.Builder(this)
                    .setContentTitle("ɪᴍʀꫝɴ ʙʜꫝɪ")
                    .setContentText("History Reader Running")
                    .setSmallIcon(android.R.drawable.ic_menu_view)
                    .build();
        }

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            );
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void createFloatingPanel() {
        windowManager =
                (WindowManager) getSystemService(WINDOW_SERVICE);

        panel = new TextView(this);

        panel.setText(
                "ɪᴍʀꫝɴ ʙʜꫝɪ\nWaiting for Hazy Go Win..."
        );

        panel.setTextColor(0xFFFFFFFF);
        panel.setTextSize(13);
        panel.setPadding(18, 16, 18, 16);
        panel.setBackgroundColor(0xEE101030);

        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        WindowManager.LayoutParams params =
                new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        type,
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

        int resultCode = intent.getIntExtra("resultCode", 0);

        Intent data;

        if (Build.VERSION.SDK_INT >= 33) {
            data = intent.getParcelableExtra("data", Intent.class);
        } else {
            data = intent.getParcelableExtra("data");
        }

        if (data == null) {
            show("Screen permission missing");
            stopSelf();
            return START_NOT_STICKY;
        }

        try {
            MediaProjectionManager manager =
                    (MediaProjectionManager)
                            getSystemService(MEDIA_PROJECTION_SERVICE);

            projection = manager.getMediaProjection(
                    resultCode,
                    data
            );

            if (projection == null) {
                show("Screen capture failed");
                stopSelf();
                return START_NOT_STICKY;
            }

            startScreenReader();

        } catch (Exception e) {
            show("Error: " + e.getMessage());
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
                "ImranBhaiHistory",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader.getSurface(),
                null,
                handler
        );

        imageReader.setOnImageAvailableListener(
                this::readScreen,
                handler
        );

        show(
                "ɪᴍʀꫝɴ ʙʜꫝɪ\n" +
                "Reading History columns..."
        );
    }

    private void readScreen(ImageReader reader) {
        if (processing) return;

        long now = System.currentTimeMillis();

        if (now - lastCaptureTime < 1200) return;

        lastCaptureTime = now;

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

            Bitmap finalBitmap = bitmap;

            recognizer.process(
                    InputImage.fromBitmap(bitmap, 0)
            )
            .addOnSuccessListener(result -> {
                processHistory(result, finalBitmap.getWidth());
            })
            .addOnFailureListener(error -> {
                show("OCR reading error. Retrying...");
            })
            .addOnCompleteListener(task -> {
                processing = false;

                if (!finalBitmap.isRecycled()) {
                    finalBitmap.recycle();
                }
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

    private void processHistory(Text result, int screenWidth) {

        List<Word> words = new ArrayList<>();

        for (Text.TextBlock block : result.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                for (Text.Element element : line.getElements()) {

                    Rect box = element.getBoundingBox();

                    if (box == null) continue;

                    words.add(
                            new Word(
                                    element.getText().trim(),
                                    box
                            )
                    );
                }
            }
        }

        Collections.sort(
                words,
                Comparator.comparingInt(a -> a.centerY)
        );

        List<HistoryRow> rows = new ArrayList<>();

        for (Word word : words) {

            HistoryRow selected = null;

            for (HistoryRow row : rows) {
                if (Math.abs(row.centerY - word.centerY) <= 45) {
                    selected = row;
                    break;
                }
            }

            if (selected == null) {
                selected = new HistoryRow();
                selected.centerY = word.centerY;
                rows.add(selected);
            }

            String text = word.text.trim();
            String upper = text.toUpperCase();

            String digits = text.replaceAll("[^0-9]", "");

            float x = word.box.centerX() / (float) screenWidth;

            // Period column
            Matcher periodMatcher =
                    PERIOD_PATTERN.matcher(digits);

            if (x < 0.47f && periodMatcher.find()) {
                selected.period = periodMatcher.group();
            }

            // Number column
            if (x >= 0.43f && x < 0.66f &&
                    text.matches("[0-9]")) {
                selected.number = text;
            }

            // Big / Small column
            if (x >= 0.62f && x < 0.90f) {

                if (upper.contains("SMALL")) {
                    selected.size = "SMALL";
                } else if (upper.contains("BIG")) {
                    selected.size = "BIG";
                }
            }
        }

        int added = 0;

        for (HistoryRow row : rows) {

            if (row.period.isEmpty() ||
                    row.number.isEmpty() ||
                    row.size.isEmpty()) {
                continue;
            }

            history.put(
                    row.period,
                    row.number + " " + row.size
            );

            added++;
        }

        if (history.isEmpty()) {
            show(
                    "ɪᴍʀꫝɴ ʙʜꫝɪ\n" +
                    "History not detected.\n" +
                    "Keep History visible."
            );
            return;
        }

        // Keep only the latest 50 periods.
        TreeMap<String, String> sorted =
                new TreeMap<>(history);

        while (sorted.size() > 50) {
            sorted.pollFirstEntry();
        }

        history.clear();
        history.putAll(sorted);

        showAnalysis();
    }

    private void showAnalysis() {

        TreeMap<String, String> sorted =
                new TreeMap<>(history);

        List<Map.Entry<String, String>> entries =
                new ArrayList<>(sorted.entrySet());

        Collections.reverse(entries);

        int big = 0;
        int small = 0;

        StringBuilder recent = new StringBuilder();

        int count = Math.min(10, entries.size());

        for (int i = 0; i < count; i++) {

            Map.Entry<String, String> entry = entries.get(i);

            String period = entry.getKey();
            String value = entry.getValue();

            recent.append(
                    period.substring(period.length() - 5)
            );

            recent.append(" : ");
            recent.append(value);
            recent.append("\n");

            if (value.endsWith("BIG")) {
                big++;
            } else if (value.endsWith("SMALL")) {
                small++;
            }
        }

        String estimate;

        if (big > small) {
            estimate = "BIG may be more frequent";
        } else if (small > big) {
            estimate = "SMALL may be more frequent";
        } else {
            estimate = "NO CLEAR SIGNAL";
        }

        String display =
                "ɪᴍʀꫝɴ ʙʜꫝɪ\n" +
                "----------------\n" +
                "History results: " + history.size() + "\n" +
                "Recent results:\n" +
                recent +
                "----------------\n" +
                "BIG: " + big + "\n" +
                "SMALL: " + small + "\n" +
                "----------------\n" +
                "Estimate: " + estimate + "\n" +
                "Not guaranteed";

        show(display);
    }

    private void show(String message) {
        if (mainHandler == null) return;

        mainHandler.post(() -> {
            if (panel != null) {
                panel.setText(message);
            }
        });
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
