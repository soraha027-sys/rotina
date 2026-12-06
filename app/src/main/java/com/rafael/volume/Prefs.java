package com.rafael.volume;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;

final class Prefs {
    static final String LIGADO = "ligado";
    static final String OPACIDADE = "opacidade";
    static final String TAMANHO = "tamanho";
    static final String SO_MIDIA = "so_midia";
    static final String LADO = "lado";
    static final String ALTURA = "altura";

    static SharedPreferences get(Context c) {
        return c.getSharedPreferences("volume", Context.MODE_PRIVATE);
    }

    static void iniciarSePreciso(Context c) {
        if (get(c).getBoolean(LIGADO, false) && Settings.canDrawOverlays(c)) {
            try {
                c.startForegroundService(new Intent(c, OverlayService.class));
            } catch (Exception ignored) {}
        }
    }

    private Prefs() {}
}
