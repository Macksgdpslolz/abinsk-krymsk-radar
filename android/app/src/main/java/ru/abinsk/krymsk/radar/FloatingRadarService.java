package ru.abinsk.krymsk.radar;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;

public class FloatingRadarService extends Service {
    public static final String ACTION_START = "ru.abinsk.krymsk.radar.FLOAT_START";
    public static final String ACTION_STOP = "ru.abinsk.krymsk.radar.FLOAT_STOP";
    public static final String ACTION_UPDATE = "ru.abinsk.krymsk.radar.FLOAT_UPDATE";
    private static final String CHANNEL_ID = "radar_floating_overlay";
    private static final int NOTIF_ID = 9102;

    private static volatile boolean sRunning = false;
    private static volatile FloatingRadarService sInstance = null;

    private WindowManager mWindowManager;
    private LinearLayout mRootView;
    private WindowManager.LayoutParams mParams;
    private TextView mTvKrymsk, mTvAbinsk, mTvNovoross, mTvEta;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    public static boolean isRunning() {
        return sRunning;
    }

    public static void refreshIfRunning(Context ctx) {
        if (sRunning && sInstance != null) {
            sInstance.mMainHandler.post(() -> {
                if (sInstance != null) sInstance.bindData(RadarStatusStore.load(ctx));
            });
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        createChannel();
        startForeground(NOTIF_ID, buildNotification());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            stopSelf();
            return;
        }
        setupOverlay();
        bindData(RadarStatusStore.load(this));
        sRunning = true;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (mRootView != null) {
            bindData(RadarStatusStore.load(this));
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        sRunning = false;
        sInstance = null;
        if (mWindowManager != null && mRootView != null) {
            try {
                mWindowManager.removeView(mRootView);
            } catch (Exception ignored) {}
            mRootView = null;
        }
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Мини-окно Радара", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, piFlags);

        Notification.Builder nb = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return nb.setSmallIcon(R.drawable.ic_stat_radar)
                .setContentTitle("РАДАР КК — мини-окно")
                .setContentText("Крымск | Абинск | Новорос поверх окон")
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    private void setupOverlay() {
        mWindowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (mWindowManager == null) return;

        int overlayType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        mParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        mParams.gravity = Gravity.TOP | Gravity.START;
        mParams.x = dp(16);
        mParams.y = dp(90);

        mRootView = new LinearLayout(this);
        mRootView.setOrientation(LinearLayout.VERTICAL);
        mRootView.setPadding(dp(10), dp(7), dp(10), dp(7));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE80F172A);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), 0xFF334155);
        mRootView.setBackground(bg);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            mRootView.setElevation(dp(8));
        }

        // Brand label row
        TextView tvBrand = new TextView(this);
        tvBrand.setText("РАДАР КК");
        tvBrand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        tvBrand.setTypeface(null, Typeface.BOLD);
        tvBrand.setTextColor(0xFF7DD3FC);
        tvBrand.setPadding(0, 0, 0, dp(2));
        mRootView.addView(tvBrand);

        // Top row: statuses + open + close
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        mTvKrymsk = makeStatusTv("Крымск");
        mTvAbinsk = makeStatusTv("Абинск");
        mTvNovoross = makeStatusTv("Новорос");
        topRow.addView(mTvKrymsk);
        topRow.addView(makeSep());
        topRow.addView(mTvAbinsk);
        topRow.addView(makeSep());
        topRow.addView(mTvNovoross);

        TextView btnOpen = makeActionBtn("↗", 0xFF38BDF8);
        btnOpen.setOnClickListener(v -> {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
        });
        TextView btnClose = makeActionBtn("✕", 0xFF94A3B8);
        btnClose.setOnClickListener(v -> stopSelf());

        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        btnLp.setMarginStart(dp(8));
        topRow.addView(btnOpen, btnLp);
        topRow.addView(btnClose, btnLp);
        mRootView.addView(topRow);

        // ETA row
        mTvEta = new TextView(this);
        mTvEta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        mTvEta.setTextColor(0xFF94A3B8);
        mTvEta.setPadding(0, dp(2), 0, 0);
        mTvEta.setVisibility(View.GONE);
        mRootView.addView(mTvEta);

        // Dragging via touch
        mRootView.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = mParams.x;
                        startY = mParams.y;
                        touchX = e.getRawX();
                        touchY = e.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(e.getRawX() - touchX);
                        int dy = Math.round(e.getRawY() - touchY);
                        if (Math.abs(dx) > 4 || Math.abs(dy) > 4) moved = true;
                        mParams.x = startX + dx;
                        mParams.y = startY + dy;
                        try {
                            mWindowManager.updateViewLayout(mRootView, mParams);
                        } catch (Exception ignored) {}
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) v.performClick();
                        return true;
                }
                return false;
            }
        });

        try {
            mWindowManager.addView(mRootView, mParams);
        } catch (Exception ignored) {
            stopSelf();
        }
    }

    private TextView makeStatusTv(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(0xFF22C55E);
        return tv;
    }

    private TextView makeSep() {
        TextView tv = new TextView(this);
        tv.setText(" | ");
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTextColor(0xFF475569);
        return tv;
    }

    private TextView makeActionBtn(String sym, int color) {
        TextView tv = new TextView(this);
        tv.setText(sym);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(color);
        tv.setPadding(dp(4), dp(1), dp(4), dp(1));
        return tv;
    }

    private void bindData(JSONObject j) {
        if (mRootView == null || j == null) return;
        String kr = j.optString("krymsk", "safe");
        String ab = j.optString("abinsk", "safe");
        String nv = j.optString("novoross", "safe");
        String eta = j.optString("eta", "");
        String upd = j.optString("updatedAt", "");

        mTvKrymsk.setText(RadarStatusStore.shortLabelForState("Крымск", kr));
        mTvKrymsk.setTextColor(RadarStatusStore.colorForState(kr));

        mTvAbinsk.setText(RadarStatusStore.shortLabelForState("Абинск", ab));
        mTvAbinsk.setTextColor(RadarStatusStore.colorForState(ab));

        mTvNovoross.setText(RadarStatusStore.shortLabelForState("Новорос", nv));
        mTvNovoross.setTextColor(RadarStatusStore.colorForState(nv));

        String bottom = (eta != null && !eta.isEmpty() ? ("ETA: " + eta + " · ") : "") + (upd != null && !upd.isEmpty() ? upd + " МСК" : "");
        if (!bottom.isEmpty()) {
            mTvEta.setText(bottom);
            mTvEta.setTextColor(Color.parseColor("#CBD5E1"));
            mTvEta.setVisibility(View.VISIBLE);
        } else {
            mTvEta.setVisibility(View.GONE);
        }
    }
}
