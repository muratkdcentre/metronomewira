package com.wiracaks.mixmetronome;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity implements MetronomeService.ServiceUiListener {
    private static final int REQ_NOTIF_PERM = 2001;

    private MetronomePrefs prefs;
    private MetronomeService service;
    private boolean isBound = false;
    private boolean servicePlaying = false;

    private TextView tvBpm;
    private TextView tvVolume;
    private TextView tvStatusBadge;
    private SeekBar seekBpm;
    private SeekBar seekVolume;
    private Button btnPlayPause;
    private Button btnStop;
    private Button btnRequestNotif;
    private Switch switchBoost;
    private Switch switchAccent;
    private Switch switchVibrate;
    private LinearLayout beatDotsContainer;

    private TextView[] presetViews;
    private final int[] presetValues = {60, 90, 120, 140, 160, 180};

    private TextView[] volViews;
    private final int[] volValues = {0, 25, 50, 75, 100};

    private TextView[] soundViews;
    private TextView[] meterViews;
    private final int[] meterValues = {2, 3, 4, 5, 6};
    private TextView[] subViews;
    private final int[] subValues = {1, 2, 3, 4};

    private final List<View> dotViews = new ArrayList<>();
    private final List<Long> tapTimes = new ArrayList<>();
    private boolean suppressUiCallbacks = false;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            MetronomeService.LocalBinder lb = (MetronomeService.LocalBinder) binder;
            service = lb.getService();
            isBound = true;
            service.setUiListener(MainActivity.this);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
            isBound = false;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = MetronomePrefs.load(this);

        View mainContainer = findViewById(R.id.mainContainer);
        final int baseLeft = mainContainer.getPaddingLeft();
        final int baseTop = mainContainer.getPaddingTop();
        final int baseRight = mainContainer.getPaddingRight();
        final int baseBottom = mainContainer.getPaddingBottom();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            mainContainer.setOnApplyWindowInsetsListener((v, insets) -> {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(baseLeft + bars.left, baseTop + bars.top, baseRight + bars.right, baseBottom + bars.bottom);
                return insets;
            });
        }

        bindViews();
        wireListeners();
        renderAll();
        updateNotifBanner();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Intent intent = new Intent(this, MetronomeService.class);
        bindService(intent, connection, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateNotifBanner();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (isBound) {
            if (service != null) {
                service.setUiListener(null);
            }
            unbindService(connection);
            isBound = false;
            service = null;
        }
    }

    private void bindViews() {
        tvBpm = findViewById(R.id.tvBpm);
        tvVolume = findViewById(R.id.tvVolume);
        tvStatusBadge = findViewById(R.id.tvStatusBadge);
        seekBpm = findViewById(R.id.seekBpm);
        seekVolume = findViewById(R.id.seekVolume);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnStop = findViewById(R.id.btnStop);
        btnRequestNotif = findViewById(R.id.btnRequestNotif);
        switchBoost = findViewById(R.id.switchBoost);
        switchAccent = findViewById(R.id.switchAccent);
        switchVibrate = findViewById(R.id.switchVibrate);
        beatDotsContainer = findViewById(R.id.beatDotsContainer);

        presetViews = new TextView[]{
                findViewById(R.id.preset60),
                findViewById(R.id.preset90),
                findViewById(R.id.preset120),
                findViewById(R.id.preset140),
                findViewById(R.id.preset160),
                findViewById(R.id.preset180)
        };

        volViews = new TextView[]{
                findViewById(R.id.vol0),
                findViewById(R.id.vol25),
                findViewById(R.id.vol50),
                findViewById(R.id.vol75),
                findViewById(R.id.vol100)
        };

        soundViews = new TextView[]{
                findViewById(R.id.soundWood),
                findViewById(R.id.soundClick),
                findViewById(R.id.soundBeep),
                findViewById(R.id.soundRim)
        };

        meterViews = new TextView[]{
                findViewById(R.id.meter2),
                findViewById(R.id.meter3),
                findViewById(R.id.meter4),
                findViewById(R.id.meter5),
                findViewById(R.id.meter6)
        };

        subViews = new TextView[]{
                findViewById(R.id.sub1),
                findViewById(R.id.sub2),
                findViewById(R.id.sub3),
                findViewById(R.id.sub4)
        };
    }

    private void wireListeners() {
        btnRequestNotif.setOnClickListener(v -> requestNotifPermission());

        findViewById(R.id.btnBpmMinus5).setOnClickListener(v -> setBpm(prefs.bpm - 5));
        findViewById(R.id.btnBpmMinus1).setOnClickListener(v -> setBpm(prefs.bpm - 1));
        findViewById(R.id.btnBpmPlus1).setOnClickListener(v -> setBpm(prefs.bpm + 1));
        findViewById(R.id.btnBpmPlus5).setOnClickListener(v -> setBpm(prefs.bpm + 5));
        findViewById(R.id.btnTapTempo).setOnClickListener(v -> handleTapTempo());

        seekBpm.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && !suppressUiCallbacks) {
                    setBpm(progress + 30);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        seekVolume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && !suppressUiCallbacks) {
                    setVolume(progress);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        for (int i = 0; i < presetViews.length; i++) {
            final int val = presetValues[i];
            presetViews[i].setOnClickListener(v -> setBpm(val));
        }

        for (int i = 0; i < volViews.length; i++) {
            final int val = volValues[i];
            volViews[i].setOnClickListener(v -> setVolume(val));
        }

        for (int i = 0; i < soundViews.length; i++) {
            final int preset = i;
            soundViews[i].setOnClickListener(v -> {
                prefs.soundPreset = preset;
                pushPrefs();
                renderChipGroup(soundViews, new int[]{0, 1, 2, 3}, prefs.soundPreset);
            });
        }

        for (int i = 0; i < meterViews.length; i++) {
            final int m = meterValues[i];
            meterViews[i].setOnClickListener(v -> {
                prefs.beatsPerMeasure = m;
                pushPrefs();
                rebuildBeatDots();
                renderChipGroup(meterViews, meterValues, prefs.beatsPerMeasure);
            });
        }

        for (int i = 0; i < subViews.length; i++) {
            final int s = subValues[i];
            subViews[i].setOnClickListener(v -> {
                prefs.subdivision = s;
                pushPrefs();
                renderChipGroup(subViews, subValues, prefs.subdivision);
            });
        }

        switchBoost.setOnCheckedChangeListener((btn, checked) -> {
            if (!suppressUiCallbacks) {
                prefs.boostEnabled = checked;
                pushPrefs();
            }
        });

        switchAccent.setOnCheckedChangeListener((btn, checked) -> {
            if (!suppressUiCallbacks) {
                prefs.accentEnabled = checked;
                pushPrefs();
            }
        });

        switchVibrate.setOnCheckedChangeListener((btn, checked) -> {
            if (!suppressUiCallbacks) {
                prefs.vibrateEnabled = checked;
                pushPrefs();
            }
        });

        btnPlayPause.setOnClickListener(v -> {
            if (servicePlaying) {
                if (service != null) {
                    service.pausePlayback();
                }
            } else {
                pushPrefs();
                Intent startIntent = new Intent(this, MetronomeService.class);
                startIntent.setAction(MetronomeService.ACTION_START);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(startIntent);
                } else {
                    startService(startIntent);
                }
            }
        });

        btnStop.setOnClickListener(v -> {
            if (service != null) {
                service.stopMetronomeAndSelf();
            } else {
                Intent stopIntent = new Intent(this, MetronomeService.class);
                stopIntent.setAction(MetronomeService.ACTION_STOP);
                startService(stopIntent);
            }
            resetBeatDots();
        });

        findViewById(R.id.btnBatterySettings).setOnClickListener(v -> openBatterySettings());
    }

    private void handleTapTempo() {
        long now = System.currentTimeMillis();
        if (!tapTimes.isEmpty() && now - tapTimes.get(tapTimes.size() - 1) > 2200) {
            tapTimes.clear();
        }
        tapTimes.add(now);
        while (tapTimes.size() > 6) {
            tapTimes.remove(0);
        }
        if (tapTimes.size() >= 2) {
            long totalMs = tapTimes.get(tapTimes.size() - 1) - tapTimes.get(0);
            double avgMs = (double) totalMs / (tapTimes.size() - 1);
            if (avgMs > 0) {
                int newBpm = (int) Math.round(60000.0 / avgMs);
                setBpm(newBpm);
            }
        }
    }

    private void setBpm(int value) {
        prefs.bpm = MetronomePrefs.clamp(value, 30, 240);
        pushPrefs();
        suppressUiCallbacks = true;
        tvBpm.setText(String.valueOf(prefs.bpm));
        seekBpm.setProgress(prefs.bpm - 30);
        suppressUiCallbacks = false;
        renderChipGroup(presetViews, presetValues, prefs.bpm);
    }

    private void setVolume(int value) {
        prefs.volume = MetronomePrefs.clamp(value, 0, 100);
        pushPrefs();
        suppressUiCallbacks = true;
        tvVolume.setText(prefs.volume + "%");
        seekVolume.setProgress(prefs.volume);
        suppressUiCallbacks = false;
        renderChipGroup(volViews, volValues, prefs.volume);
    }

    private void pushPrefs() {
        prefs.save(this);
        if (service != null) {
            service.updatePrefs(prefs);
        }
    }

    private void renderAll() {
        suppressUiCallbacks = true;
        tvBpm.setText(String.valueOf(prefs.bpm));
        seekBpm.setProgress(prefs.bpm - 30);
        tvVolume.setText(prefs.volume + "%");
        seekVolume.setProgress(prefs.volume);
        switchBoost.setChecked(prefs.boostEnabled);
        switchAccent.setChecked(prefs.accentEnabled);
        switchVibrate.setChecked(prefs.vibrateEnabled);
        suppressUiCallbacks = false;

        renderChipGroup(presetViews, presetValues, prefs.bpm);
        renderChipGroup(volViews, volValues, prefs.volume);
        renderChipGroup(soundViews, new int[]{0, 1, 2, 3}, prefs.soundPreset);
        renderChipGroup(meterViews, meterValues, prefs.beatsPerMeasure);
        renderChipGroup(subViews, subValues, prefs.subdivision);
        rebuildBeatDots();
        updateTransportUi();
    }

    private void renderChipGroup(TextView[] views, int[] values, int selectedValue) {
        int activeTextColor = getColor(R.color.btn_text_dark);
        int idleTextColor = getColor(R.color.text_secondary);
        for (int i = 0; i < views.length; i++) {
            boolean active = (values[i] == selectedValue);
            views[i].setBackgroundResource(active ? R.drawable.bg_chip_selected : R.drawable.bg_chip);
            views[i].setTextColor(active ? activeTextColor : idleTextColor);
        }
    }

    private void rebuildBeatDots() {
        beatDotsContainer.removeAllViews();
        dotViews.clear();
        int sizePx = Math.round(16 * getResources().getDisplayMetrics().density);
        int marginPx = Math.round(6 * getResources().getDisplayMetrics().density);

        for (int i = 0; i < prefs.beatsPerMeasure; i++) {
            View dot = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sizePx, sizePx);
            lp.setMargins(marginPx, 0, marginPx, 0);
            dot.setLayoutParams(lp);
            dot.setBackgroundResource(R.drawable.bg_dot_inactive);
            beatDotsContainer.addView(dot);
            dotViews.add(dot);
        }
    }

    private void resetBeatDots() {
        for (View d : dotViews) {
            d.setBackgroundResource(R.drawable.bg_dot_inactive);
            d.setScaleX(1f);
            d.setScaleY(1f);
        }
    }

    private void updateTransportUi() {
        if (servicePlaying) {
            btnPlayPause.setText(R.string.btn_pause);
            tvStatusBadge.setText("PLAYING • MIX");
        } else {
            btnPlayPause.setText(R.string.btn_start);
            tvStatusBadge.setText("MIX READY");
            resetBeatDots();
        }
    }

    private void updateNotifBanner() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            boolean granted = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
            btnRequestNotif.setVisibility(granted ? View.GONE : View.VISIBLE);
        } else {
            btnRequestNotif.setVisibility(View.GONE);
        }
    }

    private void requestNotifPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_PERM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIF_PERM) {
            updateNotifBanner();
        }
    }

    private void openBatterySettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.fromParts("package", getPackageName(), null));
            startActivity(intent);
        } catch (Throwable ignored) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable ignored2) {
            }
        }
    }

    @Override
    public void onStateChanged(boolean isPlaying, MetronomePrefs updatedPrefs) {
        runOnUiThread(() -> {
            this.servicePlaying = isPlaying;
            this.prefs = updatedPrefs;
            renderAll();
        });
    }

    @Override
    public void onBeat(int beatIndex, boolean isAccent, int beatsPerMeasure) {
        runOnUiThread(() -> {
            if (dotViews.size() != beatsPerMeasure) {
                rebuildBeatDots();
            }
            for (int i = 0; i < dotViews.size(); i++) {
                View d = dotViews.get(i);
                if (i == beatIndex) {
                    d.setBackgroundResource(isAccent ? R.drawable.bg_dot_accent : R.drawable.bg_dot_active);
                    d.setScaleX(1.22f);
                    d.setScaleY(1.22f);
                    d.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                } else {
                    d.setBackgroundResource(R.drawable.bg_dot_inactive);
                    d.setScaleX(1f);
                    d.setScaleY(1f);
                }
            }
        });
    }
}
