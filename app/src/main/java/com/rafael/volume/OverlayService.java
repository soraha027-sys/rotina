package com.rafael.volume;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

public class OverlayService extends Service implements SharedPreferences.OnSharedPreferenceChangeListener {

    static final String CANAL = "volume_flutuante";

    private WindowManager wm;
    private AudioManager am;
    private SharedPreferences prefs;
    private LinearLayout barra;
    private TextView mais, menos;
    private View divisor;
    private WindowManager.LayoutParams lp;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = Prefs.get(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        iniciarPrimeiroPlano();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        criarBarra();
        prefs.registerOnSharedPreferenceChangeListener(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    private void iniciarPrimeiroPlano() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CANAL, "Botão de volume", NotificationManager.IMPORTANCE_MIN);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        PendingIntent abrir = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CANAL)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("Volume flutuante ativo")
                .setContentText("Toque pra ajustar")
                .setContentIntent(abrir)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private void criarBarra() {
        barra = new LinearLayout(this);
        barra.setOrientation(LinearLayout.VERTICAL);
        barra.setGravity(Gravity.CENTER_HORIZONTAL);

        mais = criarBotao("+");
        menos = criarBotao("−");
        divisor = new View(this);
        divisor.setBackgroundColor(0x55FFFFFF);

        barra.addView(mais);
        barra.addView(divisor);
        barra.addView(menos);

        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = prefs.getInt(Prefs.X, dp(4));
        lp.y = prefs.getInt(Prefs.Y, dp(220));

        configurarToque(mais, AudioManager.ADJUST_RAISE);
        configurarToque(menos, AudioManager.ADJUST_LOWER);

        aplicarVisual();
        wm.addView(barra, lp);
    }

    private TextView criarBotao(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        return t;
    }

    private void aplicarVisual() {
        float escala = prefs.getInt(Prefs.TAMANHO, 100) / 100f;
        int largura = dp(30 * escala);
        int altura = dp(30 * escala);

        GradientDrawable fundo = new GradientDrawable();
        fundo.setColor(Color.BLACK);
        fundo.setCornerRadius(largura / 2f);
        fundo.setStroke(Math.max(1, dp(1)), 0x66FFFFFF);
        barra.setBackground(fundo);

        for (TextView t : new TextView[]{mais, menos}) {
            t.setLayoutParams(new LinearLayout.LayoutParams(largura, altura));
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, largura * 0.62f);
        }
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Math.round(largura * 0.5f), Math.max(1, dp(1)));
        divisor.setLayoutParams(dl);

        barra.setAlpha(prefs.getInt(Prefs.OPACIDADE, 60) / 100f);
    }

    private void ajustar(int direcao, View v) {
        if (prefs.getBoolean(Prefs.SO_MIDIA, false)) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direcao, AudioManager.FLAG_SHOW_UI);
        } else {
            am.adjustSuggestedStreamVolume(direcao, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI);
        }
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void configurarToque(TextView botao, int direcao) {
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        botao.setOnTouchListener(new View.OnTouchListener() {
            float rx, ry;
            int sx, sy;
            boolean arrastando, repetiu;
            final Runnable repetir = new Runnable() {
                @Override public void run() {
                    repetiu = true;
                    ajustar(direcao, botao);
                    h.postDelayed(this, 110);
                }
            };

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        rx = e.getRawX(); ry = e.getRawY();
                        sx = lp.x; sy = lp.y;
                        arrastando = false; repetiu = false;
                        botao.setBackgroundColor(0x33FFFFFF);
                        h.postDelayed(repetir, 450);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - rx, dy = e.getRawY() - ry;
                        if (!arrastando && !repetiu && Math.hypot(dx, dy) > slop * 1.5) {
                            arrastando = true;
                            h.removeCallbacks(repetir);
                            botao.setBackgroundColor(Color.TRANSPARENT);
                        }
                        if (arrastando) {
                            lp.x = sx + Math.round(dx);
                            lp.y = sy + Math.round(dy);
                            wm.updateViewLayout(barra, lp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        h.removeCallbacks(repetir);
                        botao.setBackgroundColor(Color.TRANSPARENT);
                        if (arrastando) {
                            prefs.edit().putInt(Prefs.X, lp.x).putInt(Prefs.Y, lp.y).apply();
                        } else if (!repetiu) {
                            ajustar(direcao, botao);
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        h.removeCallbacks(repetir);
                        botao.setBackgroundColor(Color.TRANSPARENT);
                        return true;
                }
                return false;
            }
        });
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (barra == null || key == null) return;
        if (key.equals(Prefs.OPACIDADE) || key.equals(Prefs.TAMANHO)) {
            aplicarVisual();
            wm.updateViewLayout(barra, lp);
        }
    }

    @Override
    public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
        if (barra != null) {
            try { wm.removeView(barra); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }
}
