package com.wiracaks.mixmetronome;

import java.util.Random;

/**
 * Generates crisp, zero-asset PCM float click waveforms for all metronome presets.
 * Indices: [preset][type] where
 *   preset: 0=Woodblock, 1=Crisp Click, 2=Beep Sine, 3=Rimshot
 *   type:   0=Accent (beat 1), 1=Normal beat, 2=Subdivision
 */
public final class AudioClickSynth {
    public static final int SAMPLE_RATE = 44100;
    public static final int PRESET_WOOD = 0;
    public static final int PRESET_CLICK = 1;
    public static final int PRESET_BEEP = 2;
    public static final int PRESET_RIM = 3;

    public static final int TYPE_ACCENT = 0;
    public static final int TYPE_NORMAL = 1;
    public static final int TYPE_SUB = 2;

    private AudioClickSynth() {}

    public static float[][][] buildAll() {
        float[][][] bank = new float[4][3][];
        for (int p = 0; p < 4; p++) {
            for (int t = 0; t < 3; t++) {
                bank[p][t] = synthesize(p, t);
            }
        }
        return bank;
    }

    private static float[] synthesize(int preset, int type) {
        switch (preset) {
            case PRESET_WOOD:
                return makeWoodblock(type);
            case PRESET_CLICK:
                return makeCrispClick(type);
            case PRESET_BEEP:
                return makeBeep(type);
            case PRESET_RIM:
            default:
                return makeRim(type);
        }
    }

    private static float[] makeWoodblock(int type) {
        double durMs = (type == TYPE_SUB) ? 24.0 : 34.0;
        int n = (int) (SAMPLE_RATE * durMs / 1000.0);
        float[] out = new float[n];
        double f1 = (type == TYPE_ACCENT) ? 1680.0 : (type == TYPE_NORMAL ? 1180.0 : 1950.0);
        double f2 = f1 * 2.13;
        double level = (type == TYPE_ACCENT) ? 1.0 : (type == TYPE_NORMAL ? 0.80 : 0.45);
        Random rng = new Random(101 + type * 17);

        for (int i = 0; i < n; i++) {
            double t = (double) i / SAMPLE_RATE;
            double attack = Math.min(1.0, i / 12.0);
            double env = Math.exp(-t * ((type == TYPE_SUB) ? 150.0 : 115.0));
            double body = 0.72 * Math.sin(2.0 * Math.PI * f1 * t)
                    + 0.28 * Math.sin(2.0 * Math.PI * f2 * t);
            double knock = (i < 60) ? ((rng.nextDouble() * 2.0 - 1.0) * (1.0 - i / 60.0) * 0.40) : 0.0;
            out[i] = (float) ((body + knock) * attack * env * level);
        }
        return normalize(out, (float) (0.95 * level));
    }

    private static float[] makeCrispClick(int type) {
        double durMs = (type == TYPE_SUB) ? 14.0 : 20.0;
        int n = (int) (SAMPLE_RATE * durMs / 1000.0);
        float[] out = new float[n];
        double f1 = (type == TYPE_ACCENT) ? 2900.0 : (type == TYPE_NORMAL ? 2100.0 : 3400.0);
        double level = (type == TYPE_ACCENT) ? 1.0 : (type == TYPE_NORMAL ? 0.82 : 0.45);
        Random rng = new Random(303 + type * 23);

        for (int i = 0; i < n; i++) {
            double t = (double) i / SAMPLE_RATE;
            double attack = Math.min(1.0, i / 6.0);
            double env = Math.exp(-t * 250.0);
            double transientNoise = (i < 35) ? ((rng.nextDouble() * 2.0 - 1.0) * 0.55) : 0.0;
            double tone = Math.sin(2.0 * Math.PI * f1 * t);
            out[i] = (float) ((tone * 0.85 + transientNoise) * attack * env);
        }
        return normalize(out, (float) (0.96 * level));
    }

    private static float[] makeBeep(int type) {
        double durMs = (type == TYPE_SUB) ? 30.0 : 48.0;
        int n = (int) (SAMPLE_RATE * durMs / 1000.0);
        float[] out = new float[n];
        double f = (type == TYPE_ACCENT) ? 1568.0 : (type == TYPE_NORMAL ? 1046.5 : 1975.5);
        double level = (type == TYPE_ACCENT) ? 0.95 : (type == TYPE_NORMAL ? 0.78 : 0.42);
        int fadeIn = Math.min(60, n / 8);
        int fadeOut = Math.min(200, n / 3);

        for (int i = 0; i < n; i++) {
            double t = (double) i / SAMPLE_RATE;
            double env = Math.exp(-t * ((type == TYPE_SUB) ? 95.0 : 65.0));
            if (i < fadeIn) env *= (double) i / fadeIn;
            if (i > n - fadeOut) env *= (double) (n - i) / fadeOut;
            double s = 0.88 * Math.sin(2.0 * Math.PI * f * t)
                    + 0.12 * Math.sin(2.0 * Math.PI * (f * 2.0) * t);
            out[i] = (float) (s * env);
        }
        return normalize(out, (float) (0.92 * level));
    }

    private static float[] makeRim(int type) {
        double durMs = (type == TYPE_SUB) ? 18.0 : 28.0;
        int n = (int) (SAMPLE_RATE * durMs / 1000.0);
        float[] out = new float[n];
        double f = (type == TYPE_ACCENT) ? 1320.0 : (type == TYPE_NORMAL ? 900.0 : 1750.0);
        double level = (type == TYPE_ACCENT) ? 1.0 : (type == TYPE_NORMAL ? 0.80 : 0.46);
        Random rng = new Random(707 + type * 31);
        double lastNoise = 0.0;

        for (int i = 0; i < n; i++) {
            double t = (double) i / SAMPLE_RATE;
            double attack = Math.min(1.0, i / 8.0);
            double envTone = Math.exp(-t * 140.0);
            double envNoise = Math.exp(-t * 320.0);
            double raw = rng.nextDouble() * 2.0 - 1.0;
            double hp = raw - lastNoise;
            lastNoise = raw;
            double tone = Math.sin(2.0 * Math.PI * (f * (1.0 + 0.35 * Math.exp(-t * 220.0))) * t);
            out[i] = (float) ((tone * 0.65 * envTone + hp * 0.55 * envNoise) * attack);
        }
        return normalize(out, (float) (0.95 * level));
    }

    private static float[] normalize(float[] buf, float targetPeak) {
        float maxAbs = 0.0001f;
        for (float v : buf) {
            float a = Math.abs(v);
            if (a > maxAbs) maxAbs = a;
        }
        float scale = targetPeak / maxAbs;
        for (int i = 0; i < buf.length; i++) {
            buf[i] *= scale;
        }
        return buf;
    }

    public static String presetName(int preset) {
        switch (preset) {
            case PRESET_WOOD: return "Wood";
            case PRESET_CLICK: return "Click";
            case PRESET_BEEP: return "Beep";
            case PRESET_RIM: return "Rim";
            default: return "Wood";
        }
    }
}
