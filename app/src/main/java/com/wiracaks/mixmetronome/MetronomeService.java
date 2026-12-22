package com.wiracaks.mixmetronome;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.widget.RemoteViews;

public class MetronomeService extends Service implements MetronomeEngine.BeatListener {
    public static final String ACTION_START = "com.wiracaks.mixmetronome.START";
    public static final String ACTION_TOGGLE = "com.wiracaks.mixmetronome.TOGGLE";
    public static final String ACTION_STOP = "com.wiracaks.mixmetronome.STOP";
    public static final String ACTION_VOL_DOWN = "com.wiracaks.mixmetronome.VOL_DOWN";
    public static final String ACTION_VOL_UP = "com.wiracaks.mixmetronome.VOL_UP";

    private static final String CHANNEL_ID = "mixmetronome_playback";
    private static final int NOTIFICATION_ID = 1042;

    public interface ServiceUiListener {
        void onStateChanged(boolean isPlaying, MetronomePrefs prefs);
        void onBeat(int beatIndex, boolean isAccent, int beatsPerMeasure);
    }

    public class LocalBinder extends Binder {
        public MetronomeService getService() {
            return MetronomeService.this;
        }
    }

    private final IBinder binder = new LocalBinder();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable notifUpdateTask = this::updateNotificationNow;

    private MetronomePrefs prefs;
    private MetronomeEngine engine;
    private PowerManager.WakeLock wakeLock;
    private Vibrator vibrator;
    private ServiceUiListener uiListener;
    private boolean isForeground = false;

    @Override
    @SuppressWarnings("deprecation")
    public void onCreate() {
        super.onCreate();
        prefs = MetronomePrefs.load(this);
        engine = new MetronomeEngine(this);
        engine.applyParams(prefs);

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MixMetronome:AudioLock");
            wakeLock.setReferenceCounted(false);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager vm = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            if (vm != null) vibrator = vm.getDefaultVibrator();
        } else {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        }
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = (intent != null) ? intent.getAction() : null;
        if (ACTION_STOP.equals(action)) {
            stopMetronomeAndSelf();
            return START_NOT_STICKY;
        } else if (ACTION_TOGGLE.equals(action)) {
            if (isPlaying()) {
                pausePlayback();
            } else {
                startPlayback();
            }
        } else if (ACTION_VOL_DOWN.equals(action)) {
            adjustVolume(-15);
        } else if (ACTION_VOL_UP.equals(action)) {
            adjustVolume(15);
        } else if (ACTION_START.equals(action)) {
            startPlayback();
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    public void setUiListener(ServiceUiListener listener) {
        this.uiListener = listener;
        if (listener != null) {
            listener.onStateChanged(isPlaying(), prefs);
        }
    }

    public boolean isPlaying() {
        return engine != null && engine.isRunning();
    }

    public MetronomePrefs getPrefs() {
        return prefs;
    }

    public void updatePrefs(MetronomePrefs updated) {
        this.prefs = updated;
        this.prefs.save(this);
        engine.applyParams(prefs);
        if (isForeground) {
            scheduleNotificationUpdate();
        }
    }

    public void startPlayback() {
        prefs = MetronomePrefs.load(this);
        engine.applyParams(prefs);
        ensureForeground();
        acquireWakeLock();
        engine.start();
        updateNotificationNow();
        notifyState();
    }

    public void pausePlayback() {
        engine.stop();
        releaseWakeLock();
        if (isForeground) {
            updateNotificationNow();
        }
        notifyState();
    }

    public void stopMetronomeAndSelf() {
        mainHandler.removeCallbacks(notifUpdateTask);
        engine.stop();
        releaseWakeLock();
        if (isForeground) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            isForeground = false;
        }
        notifyState();
        stopSelf();
    }

    private void adjustVolume(int delta) {
        prefs.volume = MetronomePrefs.clamp(prefs.volume + delta, 0, 100);
        prefs.save(this);
        engine.applyParams(prefs);
        if (isForeground) {
            updateNotificationNow();
        }
        notifyState();
    }

    private void notifyState() {
        if (uiListener != null) {
            uiListener.onStateChanged(isPlaying(), prefs);
        }
    }

    @Override
    public void onBeat(int beatIndex, boolean isAccent, int beatsPerMeasure) {
        if (prefs.vibrateEnabled && vibrator != null && vibrator.hasVibrator()) {
            long dur = isAccent ? 28L : 14L;
            int amp = isAccent ? 180 : 90;
            vibrator.vibrate(VibrationEffect.createOneShot(dur, amp));
        }
        if (uiListener != null) {
            uiListener.onBeat(beatIndex, isAccent, beatsPerMeasure);
        }
    }

    private void ensureForeground() {
        Notification notification = buildNotification();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
            isForeground = true;
        } catch (Throwable ignored) {
            // Prevents crash if triggered under restricted OS state
        }
    }

    private void scheduleNotificationUpdate() {
        mainHandler.removeCallbacks(notifUpdateTask);
        mainHandler.postDelayed(notifUpdateTask, 120);
    }

    private void updateNotificationNow() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && isForeground) {
            nm.notify(NOTIFICATION_ID, buildNotification());
        }
    }

    private Notification buildNotification() {
        boolean playing = isPlaying();

        Intent openApp = new Intent(this, MainActivity.class);
        openApp.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                this, 0, openApp, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        String subLabel = (prefs.subdivision == 1) ? "1x" : (prefs.subdivision == 3 ? "Triplet" : prefs.subdivision + "x");
        String meterLabel = prefs.beatsPerMeasure + (prefs.beatsPerMeasure == 6 ? "/8" : "/4");
        String title = prefs.bpm + " BPM • " + meterLabel + " • " + (playing ? "Aktif" : "Jeda");
        String text = "Vol " + prefs.volume + "% • " + AudioClickSynth.presetName(prefs.soundPreset)
                + " (" + subLabel + ")" + (prefs.boostEnabled ? " • Boost" : "") + " • Mix YouTube";

        // Custom RemoteViews keeps ALL 4 buttons (Vol-, Play/Pause, Vol+, Stop) visible on Pixel Android 13-17
        RemoteViews views = new RemoteViews(getPackageName(), R.layout.notif_controls);
        views.setTextViewText(R.id.notifTitle, title);
        views.setTextViewText(R.id.notifText, text);
        views.setImageViewResource(R.id.notifToggle, playing ? R.drawable.ic_pause : R.drawable.ic_play);
        views.setOnClickPendingIntent(R.id.notifVolDown, serviceActionPi(ACTION_VOL_DOWN, 1));
        views.setOnClickPendingIntent(R.id.notifToggle, serviceActionPi(ACTION_TOGGLE, 2));
        views.setOnClickPendingIntent(R.id.notifVolUp, serviceActionPi(ACTION_VOL_UP, 3));
        views.setOnClickPendingIntent(R.id.notifStop, serviceActionPi(ACTION_STOP, 4));

        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notif_metronome)
                .setColor(getColor(R.color.accent_teal))
                .setContentTitle(title)
                .setContentText(text)
                .setCustomContentView(views)
                .setCustomBigContentView(views)
                .setStyle(new Notification.DecoratedCustomViewStyle())
                .setContentIntent(contentPi)
                .setDeleteIntent(serviceActionPi(ACTION_STOP, 4))
                .setOngoing(playing)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .build();
    }

    private PendingIntent serviceActionPi(String action, int reqCode) {
        Intent i = new Intent(this, MetronomeService.class);
        i.setAction(action);
        return PendingIntent.getService(
                this, reqCode, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    private void createNotificationChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
        );
        ch.setDescription(getString(R.string.notif_channel_desc));
        ch.setShowBadge(false);
        ch.setSound(null, null);
        ch.enableVibration(false);
        nm.createNotificationChannel(ch);
    }

    private void acquireWakeLock() {
        if (wakeLock != null && !wakeLock.isHeld()) {
            wakeLock.acquire(6 * 60 * 60 * 1000L);
        }
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
    }

    @Override
    public void onDestroy() {
        mainHandler.removeCallbacks(notifUpdateTask);
        engine.stop();
        releaseWakeLock();
        super.onDestroy();
    }
}
