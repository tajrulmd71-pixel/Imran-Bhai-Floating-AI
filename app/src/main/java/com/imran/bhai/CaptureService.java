
package com.imran.bhai;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.provider.*;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.nio.ByteBuffer;
import java.util.*;
import java.util.regex.*;

public class CaptureService extends Service {

    private static final String CHANNEL = "imran_history";
    private WindowManager wm;
    private TextView panel;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private Handler handler;
    private Handler main;
    private HandlerThread thread;
    private TextRecognizer recognizer;

    private boolean busy = false;

    private final LinkedHashMap<String,String> history =
            new LinkedHashMap<>();

    @Override
    public void onCreate() {
        super.onCreate();

        main = new Handler(getMainLooper());
        thread = new HandlerThread("HistoryOCR");
        thread.start();
        handler = new Handler(thread.getLooper());

        recognizer = TextRecognition.getClient(
                TextRecognizerOptions.DEFAULT_OPTIONS
        );

        createNotification();
        createPanel();
    }

    private void createNotification() {
        NotificationManager nm =
                (NotificationManager)getSystemService(NOTIFICATION_SERVICE);

        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                    new NotificationChannel(
                            CHANNEL,
                            "History Reader",
                            NotificationManager.IMPORTANCE_LOW
                    )
            );
        }

        Notification notification =
                new Notification.Builder(this, CHANNEL)
                        .setContentTitle("ɪᴍʀꫝɴ ʙʜꫝɪ")
                        .setContentText("History Reader Running")
                        .setSmallIcon(android.R.drawable.ic_menu_view)
                        .build();

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                    1,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            );
        } else {
            startForeground(1, notification);
        }
    }

    private void createPanel() {
        wm = (WindowManager)getSystemService(WINDOW_SERVICE);

        panel = new TextView(this);
        panel.setText("ɪᴍʀꫝɴ ʙʜꫝɪ\nWaiting for History...");
        panel.setTextColor(Color.WHITE);
        panel.setTextSize(13);
        panel.setPadding(18,16,18,16);
        panel.setBackgroundColor(0xEE101030);

        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        WindowManager.LayoutParams p =
                new WindowManager.LayoutParams(
                        -2,
                        -2,
                        type,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                        PixelFormat.TRANSLUCENT
                );

        p.gravity = Gravity.TOP | Gravity.RIGHT;
        p.x = 10;
        p.y = 150;

        wm.addView(panel,p);
    }

    @Override
    public int onStartCommand(Intent intent,int flags,int id) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        int code = intent.getIntExtra("resultCode",0);
        Intent data;

        if (Build.VERSION.SDK_INT >= 33) {
            data = intent.getParcelableExtra("data",Intent.class);
        } else {
            data = intent.getParcelableExtra("data");
        }

        if (data == null) {
            show("Screen permission missing");
            stopSelf();
            return START_NOT_STICKY;
        }

        MediaProjectionManager manager =
                (MediaProjectionManager)getSystemService(
                        MEDIA_PROJECTION_SERVICE
                );

        projection = manager.getMediaProjection(code,data);

        if (projection == null) {
            show("Screen capture failed");
            stopSelf();
            return START_NOT_STICKY;
        }

        startReader();
        return START_NOT_STICKY;
    }

    private void startReader() {
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);

        reader = ImageReader.newInstance(
                dm.widthPixels,
                dm.heightPixels,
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

        display = projection.createVirtualDisplay(
                "ImranHistory",
                dm.widthPixels,
                dm.heightPixels,
                dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.getSurface(),
                null,
                handler
        );

        reader.setOnImageAvailableListener(
                this::capture,
                handler
        );

        show("ɪᴍʀꫝɴ ʙʜꫝɪ\nWaiting for Hazy Go Win History...");
    }

    private void capture(ImageReader source) {
        if (busy) return;

        Image image = null;
        Bitmap bitmap = null;

        try {
            image = source.acquireLatestImage();
            if (image == null) return;

            Image.Plane plane = image.getPlanes()[0];
            ByteBuffer buffer = plane.getBuffer();

            int pixel = plane.getPixelStride();
            int row = plane.getRowStride();
            int padding = row - pixel * image.getWidth();

            bitmap = Bitmap.createBitmap(
                    image.getWidth() + padding / pixel,
                    image.getHeight(),
                    Bitmap.Config.ARGB_8888
            );

            bitmap.copyPixelsFromBuffer(buffer);

            Bitmap cropped = Bitmap.createBitmap(
                    bitmap,0,0,image.getWidth(),image.getHeight()
            );

            if (cropped != bitmap) {
                bitmap.recycle();
                bitmap = cropped;
            }

            image.close();
            image = null;

            busy = true;
            Bitmap finalBitmap = bitmap;

            recognizer.process(
                    InputImage.fromBitmap(bitmap,0)
            ).addOnSuccessListener(this::readHistory)
             .addOnFailureListener(e ->
                     show("OCR error. Retrying...")
             )
             .addOnCompleteListener(task -> {
                 busy = false;
                 if (!finalBitmap.isRecycled()) {
                     finalBitmap.recycle();
                 }
             });

        } catch (Exception e) {
            busy = false;
            if (image != null) image.close();
            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
        }
    }

    private void readHistory(Text result) {
        List<Text.Line> lines = new ArrayList<>();

        for (Text.TextBlock block : result.getTextBlocks()) {
            lines.addAll(block.getLines());
        }

        Collections.sort(lines,(a,b) -> {
            Rect x = a.getBoundingBox();
            Rect y = b.getBoundingBox();
            if (x == null || y == null) return 0;
            return Integer.compare(x.top,y.top);
        });

        StringBuilder all = new StringBuilder();

        for (Text.Line line : lines) {
            all.append(line.getText()).append("\n");
        }

        String[] rows = all.toString().split("\n");

        for (String raw : rows) {
            String line = raw.toUpperCase(Locale.US)
                    .replaceAll("\\s+"," ")
                    .trim();

            Matcher matcher = Pattern.compile(
                    "(20\\d{10,})\\s+([0-9])\\s+(BIG|SMALL)"
            ).matcher(line);

            if (matcher.find()) {
                String period = matcher.group(1);
                String number = matcher.group(2);
                String size = matcher.group(3);

                history.put(period,number+" "+size);
            }
        }

        if (history.isEmpty()) {
            show(
                    "ɪᴍʀꫝɴ ʙʜꫝɪ\n" +
                    "History not detected.\n" +
                    "Keep History visible."
            );
            return;
        }

        analyze();
    }

    private void analyze() {
        List<String> values = new ArrayList<>(history.values());
        Collections.reverse(values);

        int big = 0;
        int small = 0;

        StringBuilder recent = new StringBuilder();

        int count = Math.min(10,values.size());

        for (int i=0;i<count;i++) {
            String value = values.get(i);
            recent.append(value).append("\n");

            if (value.endsWith("BIG")) big++;
            if (value.endsWith("SMALL")) small++;
        }

        String estimate;

        if (big > small) {
            estimate = "BIG may be more frequent";
        } else if (small > big) {
            estimate = "SMALL may be more frequent";
        } else {
            estimate = "NO CLEAR SIGNAL";
        }

        show(
                "ɪᴍʀꫝɴ ʙʜꫝɪ\n" +
                "History results: "+history.size()+"\n" +
                "----------------\n" +
                recent +
                "----------------\n" +
                "BIG: "+big+"\n" +
                "SMALL: "+small+"\n" +
                "Estimate: "+estimate+"\n" +
                "Not a guaranteed prediction"
        );
    }

    private void show(String text) {
        if (main == null) return;
        main.post(() -> {
            if (panel != null) panel.setText(text);
        });
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        if (reader != null) reader.close();
        if (display != null) display.release();
        if (projection != null) projection.stop();
        if (recognizer != null) recognizer.close();
        if (thread != null) thread.quitSafely();

        if (panel != null && wm != null) {
            try {
                wm.removeView(panel);
            } catch (Exception ignored) {}
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
