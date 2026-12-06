package com.rafael.volume;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

public class MainActivity extends Activity {

    private SharedPreferences prefs;
    private Button btPermissao, btLigar, btBateria;

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = Prefs.get(this);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(40), dp(24), dp(24));
        col.setBackgroundColor(Color.BLACK);

        TextView titulo = texto("VOLUME", 28);
        titulo.setTypeface(Typeface.DEFAULT_BOLD);
        titulo.setLetterSpacing(0.15f);
        col.addView(titulo);
        TextView sub = texto("Botão flutuante pra quem ficou sem o físico", 14);
        sub.setTextColor(0xFF888888);
        sub.setPadding(0, dp(4), 0, dp(24));
        col.addView(sub);

        btPermissao = botao();
        btPermissao.setOnClickListener(v -> startActivity(new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        col.addView(btPermissao);

        btLigar = botao();
        btLigar.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) { btPermissao.performClick(); return; }
            boolean novo = !prefs.getBoolean(Prefs.LIGADO, false);
            prefs.edit().putBoolean(Prefs.LIGADO, novo).apply();
            if (novo) Prefs.iniciarSePreciso(this);
            else stopService(new Intent(this, OverlayService.class));
            atualizar();
        });
        col.addView(btLigar);

        col.addView(slider("Opacidade", Prefs.OPACIDADE, 60, 10, 100));
        col.addView(slider("Tamanho", Prefs.TAMANHO, 100, 60, 200));

        Button btResetar = botao();
        btResetar.setText("Trazer o botão de volta pro lugar");
        btResetar.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) { btPermissao.performClick(); return; }
            prefs.edit().putBoolean(Prefs.LIGADO, true).apply();
            startForegroundService(new Intent(this, OverlayService.class).setAction(OverlayService.ACAO_RESETAR));
            atualizar();
        });
        ((LinearLayout.LayoutParams) btResetar.getLayoutParams()).topMargin = dp(20);
        col.addView(btResetar);

        @SuppressLint("UseSwitchCompatOrMaterialCode")
        Switch sw = new Switch(this);
        sw.setText("Controlar só o volume de mídia");
        sw.setTextColor(Color.WHITE);
        sw.setTextSize(15);
        sw.setChecked(prefs.getBoolean(Prefs.SO_MIDIA, false));
        sw.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        sw.setPadding(0, dp(20), 0, dp(4));
        sw.setOnCheckedChangeListener((CompoundButton c, boolean on) ->
                prefs.edit().putBoolean(Prefs.SO_MIDIA, on).apply());
        col.addView(sw);
        TextView dica = texto("Desligado = abre o volume do que estiver tocando (mídia, ligação ou toque), igual ao botão físico.", 12);
        dica.setTextColor(0xFF777777);
        col.addView(dica);

        btBateria = botao();
        btBateria.setText("Não deixar o celular fechar o app");
        btBateria.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            }
        });
        LinearLayout.LayoutParams lpb = (LinearLayout.LayoutParams) btBateria.getLayoutParams();
        lpb.topMargin = dp(24);
        col.addView(btBateria);

        TextView rodape = texto("Toque: abre a barra de volume   •   Arraste: muda de lugar (gruda na borda)", 12);
        rodape.setTextColor(0xFF777777);
        rodape.setGravity(Gravity.CENTER);
        rodape.setPadding(0, dp(28), 0, 0);
        col.addView(rodape);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.BLACK);
        sv.addView(col);
        setContentView(sv);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Settings.canDrawOverlays(this) && !prefs.contains(Prefs.LIGADO)) {
            prefs.edit().putBoolean(Prefs.LIGADO, true).apply();
        }
        Prefs.iniciarSePreciso(this);
        atualizar();
    }

    private void atualizar() {
        boolean perm = Settings.canDrawOverlays(this);
        btPermissao.setText(perm ? "✓ Permissão de sobrepor apps" : "1. Permitir sobrepor outros apps");
        btPermissao.setEnabled(!perm);
        btPermissao.setAlpha(perm ? 0.45f : 1f);
        boolean on = perm && prefs.getBoolean(Prefs.LIGADO, false);
        btLigar.setText(on ? "Desligar botão" : "Ligar botão");
        PowerManager pm = getSystemService(PowerManager.class);
        boolean livre = pm.isIgnoringBatteryOptimizations(getPackageName());
        btBateria.setText(livre ? "✓ Sem restrição de bateria" : "Não deixar o celular fechar o app");
        btBateria.setAlpha(livre ? 0.45f : 1f);
    }

    private TextView texto(String s, float sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(sp);
        return t;
    }

    private Button botao() {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(15);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.BLACK);
        g.setStroke(dp(1), Color.WHITE);
        g.setCornerRadius(dp(28));
        b.setBackground(g);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        lp.bottomMargin = dp(12);
        b.setLayoutParams(lp);
        return b;
    }

    private LinearLayout slider(String nome, String chave, int padrao, int min, int max) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(16), 0, 0);
        TextView rotulo = texto("", 15);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        int atual = prefs.getInt(chave, padrao);
        sb.setProgress(atual - min);
        rotulo.setText(nome + "  " + atual + "%");
        sb.setProgressTintList(ColorStateList.valueOf(Color.WHITE));
        sb.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF444444));
        sb.setPadding(dp(4), dp(10), dp(4), dp(10));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                int v = p + min;
                rotulo.setText(nome + "  " + v + "%");
                prefs.edit().putInt(chave, v).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        box.addView(rotulo);
        box.addView(sb);
        return box;
    }
}
