package com.wiracaks.mixmetronome;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Process;

/**
 * Sample-accurate streaming AudioTrack metronome engine.
 * CRITICAL: Never calls requestAudioFocus(), so YouTube / Spotify / YouTube Music
 * keep playing in parallel without pausing or ducking.
 */
public class MetronomeEngine {
    public interface BeatListener {
        void onBeat(int beatIndex, boolean isAccent, int beatsPerMeasure);
    }

    private static final int SAMPLE_RATE = AudioClickSynth.SAMPLE_RATE;
    private static final int CHUNK_FRAMES = SAMPLE_RATE / 100; // 10 ms (441 samples)
    private static final int MAX_VOICES = 4;
    private static final double TANH_BOOST_NORM = Math.tanh(2.2);

    private final float[][][] soundBank;
    private final BeatListener listener;

    private volatile boolean running = false;
    private Thread audioThread;

    private volatile int bpm = 120;
    private volatile int beatsPerMeasure = 4;
    private volatile int subdivision = 1;
    private volatile int soundPreset = 0;
    private volatile boolean accentEnabled = true;
    private volatile float volumeGain = 0.75f;
    private volatile boolean boostEnabled = false;
    private volatile boolean bpmChangedFlag = false;

    public MetronomeEngine(BeatListener listener) {
        this.listener = listener;
        this.soundBank = AudioClickSynth.buildAll();
    }

    public void applyParams(MetronomePrefs prefs) {
        int newBpm = MetronomePrefs.clamp(prefs.bpm, 30, 240);
        if (newBpm != this.bpm) {
            this.bpm = newBpm;
            this.bpmChangedFlag = true;
        }
        this.beatsPerMeasure = MetronomePrefs.clamp(prefs.beatsPerMeasure, 2, 6);
        this.subdivision = MetronomePrefs.clamp(prefs.subdivision, 1, 4);
        this.soundPreset = MetronomePrefs.clamp(prefs.soundPreset, 0, 3);
        this.accentEnabled = prefs.accentEnabled;
        this.boostEnabled = prefs.boostEnabled;
        this.volumeGain = computePerceptualGain(MetronomePrefs.clamp(prefs.volume, 0, 100));
    }

    public static float computePerceptualGain(int volPercent) {
        if (volPercent <= 0) return 0f;
        double n = volPercent / 100.0;
        return (float) (n * n * 0.65 + n * 0.35);
    }

    public boolean isRunning() {
        return running;
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        audioThread = new Thread(this::runAudioLoop, "MixMetronome-Audio");
        audioThread.setPriority(Thread.MAX_PRIORITY);
        audioThread.start();
    }

    public synchronized void stop() {
        running = false;
        Thread t = audioThread;
        audioThread = null;
        if (t != null) {
            t.interrupt();
            try {
                t.join(500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private AudioTrack createAudioTrack() {
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();

        AudioFormat format = new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build();

        int minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
        );
        int bufferBytes = Math.max(minBuf * 2, CHUNK_FRAMES * 2 * 8);

        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(bufferBytes)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_NONE)
                .build();

        if (track.getState() != AudioTrack.STATE_INITIALIZED) {
            track.release();
            return null;
        }
        return track;
    }

    private void runAudioLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);

        AudioTrack track = createAudioTrack();
        if (track == null) {
            running = false;
            return;
        }

        short[] pcm = new short[CHUNK_FRAMES];
        float[][] voiceBuf = new float[MAX_VOICES][];
        int[] voicePos = new int[MAX_VOICES];
        int nextVoice = 0;

        int currentBeat = 0;
        int currentSub = 0;
        double samplesUntilTick = 0.0;
        float smoothGain = volumeGain;

        try {
            track.play();

            while (running) {
                int localBpm = bpm;
                int localBeats = beatsPerMeasure;
                int localSub = subdivision;
                int localPreset = soundPreset;
                boolean localAccent = accentEnabled;
                float targetGain = volumeGain;
                boolean localBoost = boostEnabled;

                if (currentBeat >= localBeats) currentBeat = 0;
                if (currentSub >= localSub) currentSub = 0;

                double samplesPerSub = (SAMPLE_RATE * 60.0) / (localBpm * localSub);
                if (bpmChangedFlag) {
                    bpmChangedFlag = false;
                    if (samplesUntilTick > samplesPerSub) {
                        samplesUntilTick = samplesPerSub;
                    }
                }

                boolean pendingBeatCallback = false;
                int cbBeat = 0;
                boolean cbAccent = false;

                for (int i = 0; i < CHUNK_FRAMES; i++) {
                    if (samplesUntilTick <= 0.0) {
                        boolean isMainBeat = (currentSub == 0);
                        boolean isAccentBeat = isMainBeat && (currentBeat == 0) && localAccent;

                        int type;
                        if (isAccentBeat) {
                            type = AudioClickSynth.TYPE_ACCENT;
                        } else if (isMainBeat) {
                            type = AudioClickSynth.TYPE_NORMAL;
                        } else {
                            type = AudioClickSynth.TYPE_SUB;
                        }

                        voiceBuf[nextVoice] = soundBank[localPreset][type];
                        voicePos[nextVoice] = 0;
                        nextVoice = (nextVoice + 1) % MAX_VOICES;

                        if (isMainBeat) {
                            pendingBeatCallback = true;
                            cbBeat = currentBeat;
                            cbAccent = isAccentBeat;
                        }

                        currentSub++;
                        if (currentSub >= localSub) {
                            currentSub = 0;
                            currentBeat = (currentBeat + 1) % localBeats;
                        }
                        samplesUntilTick += samplesPerSub;
                    }

                    smoothGain += (targetGain - smoothGain) * 0.02f;

                    float mix = 0f;
                    for (int v = 0; v < MAX_VOICES; v++) {
                        float[] b = voiceBuf[v];
                        if (b != null) {
                            int pos = voicePos[v];
                            mix += b[pos++];
                            if (pos >= b.length) {
                                voiceBuf[v] = null;
                            } else {
                                voicePos[v] = pos;
                            }
                        }
                    }

                    float sample = mix * smoothGain;
                    if (localBoost && sample != 0f) {
                        sample = (float) (Math.tanh(sample * 2.2) / TANH_BOOST_NORM);
                    }
                    if (sample > 1f) sample = 1f;
                    else if (sample < -1f) sample = -1f;

                    pcm[i] = (short) (sample * 32767.0f);
                    samplesUntilTick -= 1.0;
                }

                if (pendingBeatCallback && listener != null) {
                    listener.onBeat(cbBeat, cbAccent, localBeats);
                }

                int written = track.write(pcm, 0, CHUNK_FRAMES, AudioTrack.WRITE_BLOCKING);
                if (written < 0) {
                    break;
                }
            }
        } catch (Throwable ignored) {
            // Exits cleanly on interruption or audio device reset
        } finally {
            try {
                track.pause();
                track.flush();
                track.stop();
            } catch (Throwable ignored) {
            }
            track.release();
        }
    }
}
