package com.wiracaks.mixmetronome;

import android.content.Context;
import android.content.SharedPreferences;

public final class MetronomePrefs {
    private static final String PREF_NAME = "mix_metronome_prefs";
    private static final String KEY_BPM = "bpm";
    private static final String KEY_VOLUME = "volume";
    private static final String KEY_BEATS = "beats";
    private static final String KEY_SUB = "sub";
    private static final String KEY_SOUND = "sound";
    private static final String KEY_ACCENT = "accent";
    private static final String KEY_BOOST = "boost";
    private static final String KEY_VIBRATE = "vibrate";

    public int bpm;
    public int volume; // 0..100
    public int beatsPerMeasure; // 2..6
    public int subdivision; // 1..4
    public int soundPreset; // 0..3
    public boolean accentEnabled;
    public boolean boostEnabled;
    public boolean vibrateEnabled;

    public static MetronomePrefs load(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        MetronomePrefs p = new MetronomePrefs();
        p.bpm = clamp(sp.getInt(KEY_BPM, 120), 30, 240);
        p.volume = clamp(sp.getInt(KEY_VOLUME, 75), 0, 100);
        p.beatsPerMeasure = clamp(sp.getInt(KEY_BEATS, 4), 2, 6);
        p.subdivision = clamp(sp.getInt(KEY_SUB, 1), 1, 4);
        p.soundPreset = clamp(sp.getInt(KEY_SOUND, 0), 0, 3);
        p.accentEnabled = sp.getBoolean(KEY_ACCENT, true);
        p.boostEnabled = sp.getBoolean(KEY_BOOST, false);
        p.vibrateEnabled = sp.getBoolean(KEY_VIBRATE, false);
        return p;
    }

    public void save(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        sp.edit()
                .putInt(KEY_BPM, clamp(bpm, 30, 240))
                .putInt(KEY_VOLUME, clamp(volume, 0, 100))
                .putInt(KEY_BEATS, clamp(beatsPerMeasure, 2, 6))
                .putInt(KEY_SUB, clamp(subdivision, 1, 4))
                .putInt(KEY_SOUND, clamp(soundPreset, 0, 3))
                .putBoolean(KEY_ACCENT, accentEnabled)
                .putBoolean(KEY_BOOST, boostEnabled)
                .putBoolean(KEY_VIBRATE, vibrateEnabled)
                .apply();
    }

    public static int clamp(int val, int min, int max) {
        if (val < min) return min;
        if (val > max) return max;
        return val;
    }
}
