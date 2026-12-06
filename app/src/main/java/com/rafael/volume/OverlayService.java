package com.rafael.volume;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

public class OverlayService extends Service implements SharedPreferences.OnSharedPreferenceChangeListener {

    static final String CANAL = "volume_flutuante";
    static final String ACAO_RESETAR = "resetar";

    private WindowManager wm;
    private AudioManager am;
    private SharedPreferences prefs;
    private FrameLayout bolinha;
    private ImageView icone;
    private WindowManager.LayoutParams lp;
    private ValueAnimator animacao;
    private final Handler h = new Handler(Looper.getMainLooper());
    private int tamanhoPx;

    // Volta pra opacidade escolhida depois de mexer
    private final Runnable esmaecer = () -> {
        if (bolinha != null) bolinha.animate().alpha(opacidade()).setDuration(400).start();
    };

    // Vigia: se o Android remover a janela por qualquer motivo, coloca de volta
    private final Runnable vigia = new Runnable() {
        @Override public void run() {
            garantirNaTela();
            h.postDelayed(this, 4000);
        }
    };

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
        criarBolinha();
        prefs.registerOnSharedPreferenceChangeListener(this);
        h.postDelayed(vigia, 4000);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACAO_RESETAR.equals(intent.getAction())) {
            prefs.edit().putInt(Prefs.LADO, 1).putFloat(Prefs.ALTURA, 0.4f).apply();
            posicionar(false);
        }
        garantirNaTela();
        return START_STICKY;
    }

    private void iniciarPrimeiroPlano() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CANAL, "Botão de volume", NotificationManager.IMPORTANCE_MIN);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        PendingIntent abrir = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent resetar = PendingIntent.getService(this, 1,
                new Intent(this, OverlayService.class).setAction(ACAO_RESETAR), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CANAL)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("Botão de volume ativo")
                .setContentText("Sumiu? Toque em \"Trazer de volta\"")
                .setContentIntent(abrir)
                .addAction(new Notification.Action.Builder(null, "Trazer de volta", resetar).build())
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

    private float opacidade() {
        return prefs.getInt(Prefs.OPACIDADE, 60) / 100f;
    }

    private void criarBolinha() {
        bolinha = new FrameLayout(this);
        icone = new ImageView(this);
        icone.setImageResource(R.drawable.ic_notif);
        icone.setColorFilter(Color.WHITE);
        bolinha.addView(icone);

        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;

        configurarToque();
        aplicarVisual();
        posicionar(false);
        wm.addView(bolinha, lp);
        // Depois de entrar na tela, recalcula com as medidas reais
        bolinha.post(() -> posicionar(false));
    }

    private void aplicarVisual() {
        float escala = prefs.getInt(Prefs.TAMANHO, 100) / 100f;
        tamanhoPx = dp(44 * escala);

        GradientDrawable fundo = new GradientDrawable();
        fundo.setShape(GradientDrawable.OVAL);
        fundo.setColor(Color.BLACK);
        fundo.setStroke(Math.max(1, dp(1)), 0x66FFFFFF);
        bolinha.setBackground(fundo);

        int icon = Math.round(tamanhoPx * 0.5f);
        FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(icon, icon, Gravity.CENTER);
        icone.setLayoutParams(il);

        lp.width = tamanhoPx;
        lp.height = tamanhoPx;
        bolinha.setAlpha(opacidade());
    }

    /** Área útil da tela atual (já considera rotação). */
    private Rect tela() {
        if (Build.VERSION.SDK_INT >= 30) {
            return new Rect(wm.getCurrentWindowMetrics().getBounds());
        }
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new Rect(0, 0, dm.widthPixels, dm.heightPixels);
    }

    /** Coloca a bolinha grudada no lado salvo, na altura proporcional salva. */
    private void posicionar(boolean animar) {
        if (lp == null) return;
        Rect t = tela();
        int margem = dp(6);
        int lado = prefs.getInt(Prefs.LADO, 1);
        float altura = prefs.getFloat(Prefs.ALTURA, 0.4f);

        int alvoX = lado == 0 ? margem : t.width() - tamanhoPx - margem;
        int minY = dp(24);
        int maxY = Math.max(minY, t.height() - tamanhoPx - dp(24));
        int alvoY = Math.round(minY + altura * (maxY - minY));

        if (animar) animarAte(alvoX, alvoY);
        else {
            lp.x = alvoX;
            lp.y = alvoY;
            atualizarJanela();
        }
    }

    private void animarAte(int alvoX, int alvoY) {
        if (animacao != null) animacao.cancel();
        final int x0 = lp.x, y0 = lp.y;
        animacao = ValueAnimator.ofFloat(0f, 1f);
        animacao.setDuration(220);
        animacao.setInterpolator(new DecelerateInterpolator());
        animacao.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            lp.x = Math.round(x0 + (alvoX - x0) * f);
            lp.y = Math.round(y0 + (alvoY - y0) * f);
            atualizarJanela();
        });
        animacao.start();
    }

    private void atualizarJanela() {
        if (bolinha != null && bolinha.isAttachedToWindow()) {
            try { wm.updateViewLayout(bolinha, lp); } catch (Exception ignored) {}
        }
    }

    private void garantirNaTela() {
        if (bolinha == null || !Settings.canDrawOverlays(this)) return;
        if (!bolinha.isAttachedToWindow()) {
            try {
                posicionar(false);
                wm.addView(bolinha, lp);
            } catch (Exception ignored) {}
        }
        bolinha.setVisibility(View.VISIBLE);
    }

    private void abrirVolume() {
        if (prefs.getBoolean(Prefs.SO_MIDIA, false)) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI);
        } else {
            am.adjustSuggestedStreamVolume(AudioManager.ADJUST_SAME,
                    AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI);
        }
        bolinha.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void configurarToque() {
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        bolinha.setOnTouchListener(new View.OnTouchListener() {
            float rx, ry;
            int sx, sy;
            boolean arrastando;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (animacao != null) animacao.cancel();
                        h.removeCallbacks(esmaecer);
                        bolinha.animate().cancel();
                        bolinha.setAlpha(1f);
                        bolinha.animate().scaleX(0.9f).scaleY(0.9f).setDuration(80).start();
                        rx = e.getRawX(); ry = e.getRawY();
                        sx = lp.x; sy = lp.y;
                        arrastando = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - rx, dy = e.getRawY() - ry;
                        if (!arrastando && Math.hypot(dx, dy) > slop) arrastando = true;
                        if (arrastando) {
                            Rect t = tela();
                            lp.x = clamp(sx + Math.round(dx), 0, t.width() - tamanhoPx);
                            lp.y = clamp(sy + Math.round(dy), 0, t.height() - tamanhoPx);
                            atualizarJanela();
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        bolinha.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                        if (arrastando) {
                            salvarPosicaoAtual();
                            posicionar(true);
                        } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                            abrirVolume();
                        }
                        h.postDelayed(esmaecer, 1500);
                        return true;
                }
                return false;
            }
        });
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    /** Guarda o lado (esquerda/direita) e a altura em % — assim funciona em qualquer orientação. */
    private void salvarPosicaoAtual() {
        Rect t = tela();
        int centro = lp.x + tamanhoPx / 2;
        int lado = centro < t.width() / 2 ? 0 : 1;
        int minY = dp(24);
        int maxY = Math.max(minY + 1, t.height() - tamanhoPx - dp(24));
        float altura = (lp.y - minY) / (float) (maxY - minY);
        altura = Math.max(0f, Math.min(1f, altura));
        prefs.edit().putInt(Prefs.LADO, lado).putFloat(Prefs.ALTURA, altura).apply();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Girou a tela: reposiciona na hora e de novo quando as medidas assentarem
        posicionar(false);
        h.postDelayed(() -> posicionar(false), 300);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (bolinha == null || key == null) return;
        if (key.equals(Prefs.OPACIDADE) || key.equals(Prefs.TAMANHO)) {
            aplicarVisual();
            posicionar(false);
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Arrastou o app pra fechar nos recentes: continua rodando
        Prefs.iniciarSePreciso(this);
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (animacao != null) animacao.cancel();
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
        if (bolinha != null) {
            try { wm.removeView(bolinha); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }
}
