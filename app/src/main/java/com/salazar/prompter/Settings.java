package com.salazar.prompter;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;

import java.util.Random;

/** Todas as preferências do teleprompter. */
final class Settings {
    static final String[] FONT_NAMES = {
            "Sans (padrão)", "Sans média", "Sans condensada", "Sans fina", "Serifada",
            "Monoespaçada", "Serifada mono", "Casual", "Cursiva"};
    static final String[] FONT_FAMILIES = {
            "sans-serif", "sans-serif-medium", "sans-serif-condensed", "sans-serif-light", "serif",
            "monospace", "serif-monospace", "casual", "cursive"};

    static final String[] COLOR_NAMES = {
            "Branco no preto", "Amarelo no preto", "Verde no preto", "Ciano no preto",
            "Preto no branco", "Branco no azul-marinho"};
    static final int[] COLOR_FG = {0xFFFFFFFF, 0xFFFFE14D, 0xFF63FF83, 0xFF6EE7FF, 0xFF000000, 0xFFFFFFFF};
    static final int[] COLOR_BG = {0xFF000000, 0xFF000000, 0xFF000000, 0xFF000000, 0xFFFFFFFF, 0xFF0B1B3A};

    static final String[] MODE_NAMES = {"Velocidade (palavras/min)", "Duração total do vídeo"};
    static final String[] COUNTDOWN_NAMES = {"Sem contagem", "3 segundos", "5 segundos", "10 segundos"};
    static final int[] COUNTDOWN_VALUES = {0, 3, 5, 10};
    static final String[] LANG_NAMES = {"Português (Brasil)", "Português (Portugal)", "Inglês (EUA)", "Espanhol"};
    static final String[] LANG_CODES = {"pt-BR", "pt-PT", "en-US", "es-ES"};
    static final String[] VOLUME_NAMES = {"Desligadas", "Vol+ volta / Vol− avança", "Vol+ ou Vol− = Play/Pausa"};

    int font = 0;
    boolean bold = true;
    int textSizeSp = 44;
    int lineSpacingPct = 130;
    int marginPct = 8;
    boolean center = false;
    int colorPreset = 0;
    boolean dimRead = true;

    int mode = 0;          // 0 = palavras por minuto, 1 = duração total
    int wpm = 140;
    int durationSec = 120;
    int countdownIdx = 1;

    boolean mirrorH = false;
    boolean mirrorV = false;

    boolean eyeLine = true;
    int eyeLinePct = 30;

    boolean voice = false;
    int langIdx = 0;
    boolean muteBeeps = true;

    int volumeKeys = 1;
    boolean remote = true;
    String pin = "";

    static Settings load(Context c) {
        SharedPreferences p = c.getSharedPreferences("prefs", Context.MODE_PRIVATE);
        Settings s = new Settings();
        s.font = clamp(p.getInt("font", s.font), 0, FONT_NAMES.length - 1);
        s.bold = p.getBoolean("bold", s.bold);
        s.textSizeSp = p.getInt("textSizeSp", s.textSizeSp);
        s.lineSpacingPct = p.getInt("lineSpacingPct", s.lineSpacingPct);
        s.marginPct = p.getInt("marginPct", s.marginPct);
        s.center = p.getBoolean("center", s.center);
        s.colorPreset = clamp(p.getInt("colorPreset", s.colorPreset), 0, COLOR_NAMES.length - 1);
        s.dimRead = p.getBoolean("dimRead", s.dimRead);
        s.mode = clamp(p.getInt("mode", s.mode), 0, 1);
        s.wpm = p.getInt("wpm", s.wpm);
        s.durationSec = p.getInt("durationSec", s.durationSec);
        s.countdownIdx = clamp(p.getInt("countdownIdx", s.countdownIdx), 0, COUNTDOWN_VALUES.length - 1);
        s.mirrorH = p.getBoolean("mirrorH", s.mirrorH);
        s.mirrorV = p.getBoolean("mirrorV", s.mirrorV);
        s.eyeLine = p.getBoolean("eyeLine", s.eyeLine);
        s.eyeLinePct = p.getInt("eyeLinePct", s.eyeLinePct);
        s.voice = p.getBoolean("voice", s.voice);
        s.langIdx = clamp(p.getInt("langIdx", s.langIdx), 0, LANG_CODES.length - 1);
        s.muteBeeps = p.getBoolean("muteBeeps", s.muteBeeps);
        s.volumeKeys = clamp(p.getInt("volumeKeys", s.volumeKeys), 0, 2);
        s.remote = p.getBoolean("remote", s.remote);
        s.pin = p.getString("pin", "");
        if (s.pin == null || s.pin.length() != 4) {
            s.pin = String.valueOf(1000 + new Random().nextInt(9000));
            s.save(c);
        }
        return s;
    }

    void save(Context c) {
        c.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit()
                .putInt("font", font).putBoolean("bold", bold).putInt("textSizeSp", textSizeSp)
                .putInt("lineSpacingPct", lineSpacingPct).putInt("marginPct", marginPct)
                .putBoolean("center", center).putInt("colorPreset", colorPreset).putBoolean("dimRead", dimRead)
                .putInt("mode", mode).putInt("wpm", wpm).putInt("durationSec", durationSec)
                .putInt("countdownIdx", countdownIdx)
                .putBoolean("mirrorH", mirrorH).putBoolean("mirrorV", mirrorV)
                .putBoolean("eyeLine", eyeLine).putInt("eyeLinePct", eyeLinePct)
                .putBoolean("voice", voice).putInt("langIdx", langIdx).putBoolean("muteBeeps", muteBeeps)
                .putInt("volumeKeys", volumeKeys).putBoolean("remote", remote).putString("pin", pin)
                .apply();
    }

    Typeface typeface() {
        return Typeface.create(FONT_FAMILIES[font], bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    int countdownSeconds() {
        return COUNTDOWN_VALUES[countdownIdx];
    }

    String lang() {
        return LANG_CODES[langIdx];
    }

    String speedLabel() {
        return mode == 0 ? wpm + " palavras/min" : "Duração " + fmtTime(durationSec);
    }

    /** Duração estimada de leitura (em segundos) de um texto com N palavras. */
    float secondsFor(int words) {
        if (mode == 1) return Math.max(5, durationSec);
        return Math.max(1f, words * 60f / Math.max(20, wpm));
    }

    static String fmtTime(int sec) {
        if (sec < 0) sec = 0;
        return (sec / 60) + ":" + (sec % 60 < 10 ? "0" : "") + (sec % 60);
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
