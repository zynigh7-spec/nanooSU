package com.azkastudio.nanosu;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class OverlayService extends Service {
    private WindowManager windowManager;
    private TextView overlayView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile boolean isRunning = false;

    @Override
    public void onCreate() {
        super.onCreate();
        startForegroundNotification();

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        overlayView = new TextView(this);
        overlayView.setText("FPS: -- | SUHU: --°C");
        overlayView.setTextColor(Color.parseColor("#00FF88"));
        overlayView.setPadding(28, 14, 28, 14);
        overlayView.setTextSize(12f);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#CC10141D"));
        bg.setCornerRadius(24f);
        bg.setStroke(2, Color.parseColor("#3300E5FF"));
        overlayView.setBackground(bg);

        final WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 50;
        params.y = 120;

        overlayView.setOnTouchListener(new View.OnTouchListener() {
            private int initialX;
            private int initialY;
            private float initialTouchX;
            private float initialTouchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x;
                        initialY = params.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        params.x = initialX + (int) (event.getRawX() - initialTouchX);
                        params.y = initialY + (int) (event.getRawY() - initialTouchY);
                        if (windowManager != null && overlayView != null) {
                            windowManager.updateViewLayout(overlayView, params);
                        }
                        return true;
                }
                return false;
            }
        });

        if (windowManager != null) {
            windowManager.addView(overlayView, params);
        }
        isRunning = true;
        startMonitoring();
    }

    private void startMonitoring() {
        executor.execute(() -> {
            while (isRunning) {
                String tempRaw = AdbBridge.exec("dumpsys battery | grep temperature | awk '{print $2}'");
                String tempC = "--";
                try {
                    float t = Float.parseFloat(tempRaw) / 10f;
                    tempC = String.format(Locale.US, "%.1f", t);
                } catch (Exception ignored) {}

                String fpsRaw = AdbBridge.exec("dumpsys SurfaceFlinger | grep -m 1 'refresh-rate' | awk '{print $3}'");
                String fps = fpsRaw.isEmpty() ? "60" : fpsRaw.replaceAll("[^0-9.]", "");
                if (fps.isEmpty()) fps = "60";

                final String display = "FPS: " + fps + "  |  SUHU: " + tempC + "°C";
                handler.post(() -> {
                    if (overlayView != null) {
                        overlayView.setText(display);
                    }
                });

                try {
                    Thread.sleep(1000);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
        });
    }

    private void startForegroundNotification() {
        String channelId = "nanosu_overlay";
        NotificationChannel channel = new NotificationChannel(
                channelId,
                "nanoSU Overlay",
                NotificationManager.IMPORTANCE_LOW
        );
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.createNotificationChannel(channel);
        }
        Notification notification = new Notification.Builder(this, channelId)
                .setContentTitle("nanoSU Overlay Aktif")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, notification);
        }
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        executor.shutdownNow();
        if (windowManager != null && overlayView != null) {
            try {
                windowManager.removeView(overlayView);
            } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
