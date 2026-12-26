package io.github.hasanalicimen.nefes;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** Yürüme sayacını ekran kilitliyken de işletir; her tempo değişiminde ses, titreşim ve bildirim verir. */
public class WalkService extends Service {
    static final long PHASE_MS = BuildConfig.PHASE_MS;
    private static final String CHANNEL_TIMER = "timer", CHANNEL_ALERT = "alert";
    private static final int ID_TIMER = 1, ID_ALERT = 2;
    private static final long[] VIBRATION = {0, 300, 150, 300};
    private static final String[] LABELS = {"Tempolu Yürü", "Hafif Yürü"};
    private static final int[][] TONES = {{880, 880}, {440}};
    private static final int[] DONE_TONES = {660, 880, 1100};

    // Sayaç durumu; sayfa yeniden açılınca buradan okunur.
    private static String state = "idle";
    private static long elapsed, startedAt;
    private static int sets = 5;
    private static boolean fresh;
    static volatile boolean notifyBand;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock;
    private long nextBoundary;

    // --- Sayfadan gelen komutlar ---

    static synchronized void start(Context c, long from, int setCount, boolean notify) {
        fresh = from == 0;
        elapsed = from;
        startedAt = SystemClock.elapsedRealtime();
        sets = setCount;
        notifyBand = notify;
        state = "running";
        c.startForegroundService(new Intent(c, WalkService.class));
    }

    static synchronized void pause(Context c) {
        if (!state.equals("running")) return;
        elapsed = elapsedNow();
        state = "paused";
        stop(c);
    }

    static synchronized void reset(Context c) {
        boolean wasRunning = state.equals("running");
        elapsed = 0;
        state = "idle";
        if (wasRunning) stop(c);
        c.getSystemService(NotificationManager.class).cancel(ID_ALERT);
    }

    /** Servis kendini durdurur: henüz ön plana geçmemiş servise stopService çağrılırsa Android uygulamayı çökertir. */
    private static void stop(Context c) {
        c.startService(new Intent(c, WalkService.class));
    }

    private static synchronized boolean isRunning() {
        return state.equals("running");
    }

    static synchronized String stateJson() {
        return "{\"state\":\"" + state + "\",\"elapsed\":" + elapsedNow() + ",\"sets\":" + sets + "}";
    }

    private static synchronized long elapsedNow() {
        return state.equals("running") ? elapsed + SystemClock.elapsedRealtime() - startedAt : elapsed;
    }

    // --- Servis ---

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        handler.removeCallbacksAndMessages(null);
        long now = elapsedNow();
        int phase = (int) (now / PHASE_MS);
        nextBoundary = (phase + 1) * PHASE_MS;
        Notification n = timerNotification(phase, nextBoundary - now);
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID_TIMER, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(ID_TIMER, n);
        if (!isRunning()) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager.class)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nefes:walk");
            wakeLock.setReferenceCounted(false);
        }
        wakeLock.acquire(sets * 2 * PHASE_MS - now + 60_000);

        if (fresh) alert(LABELS[0], "3 dakika", TONES[0]);
        fresh = false;
        handler.postDelayed(this::onBoundary, nextBoundary - now);
        return START_NOT_STICKY;
    }

    private void onBoundary() {
        if (!isRunning()) return;
        long now = elapsedNow();
        if (now < nextBoundary) {
            handler.postDelayed(this::onBoundary, nextBoundary - now);
            return;
        }
        long total = sets * 2 * PHASE_MS;
        if (now >= total) {
            synchronized (WalkService.class) {
                if (!state.equals("running")) return;
                elapsed = total;
                state = "done";
            }
            alert("Egzersiz Tamamlandı", "Tebrikler!", DONE_TONES);
            stopForeground(STOP_FOREGROUND_REMOVE);
            handler.postDelayed(this::stopSelf, 2000); // bitiş sesi tamamlansın
            return;
        }
        int phase = (int) (now / PHASE_MS);
        nextBoundary = (phase + 1) * PHASE_MS;
        alert(LABELS[phase % 2], "3 dakika", TONES[phase % 2]);
        if (canNotify(this)) {
            getSystemService(NotificationManager.class).notify(ID_TIMER, timerNotification(phase, nextBoundary - now));
        }
        handler.postDelayed(this::onBoundary, nextBoundary - now);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (wakeLock != null) wakeLock.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    // --- Uyarılar ---

    private void alert(String title, String body, int[] tones) {
        playTones(tones);
        if (notifyBand && canNotify(this)) postAlert(this, title, body);
        else getSystemService(Vibrator.class).vibrate(VibrationEffect.createWaveform(VIBRATION, -1));
    }

    private static void playTones(int[] freqs) {
        final int rate = 44100, step = rate * 35 / 100, len = rate * 30 / 100;
        short[] pcm = new short[step * freqs.length];
        for (int t = 0; t < freqs.length; t++) {
            for (int i = 0; i < len; i++) {
                double fade = Math.min(1, i / 200.0) * Math.pow(1 - (double) i / len, 2);
                pcm[t * step + i] = (short) (Math.sin(2 * Math.PI * freqs[t] * i / rate) * fade * 0.6 * Short.MAX_VALUE);
            }
        }
        try {
            AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.length * 2).build();
            track.write(pcm, 0, pcm.length);
            track.play();
            new Handler(Looper.getMainLooper()).postDelayed(track::release, 1800);
        } catch (RuntimeException e) {
            // Ses açılamazsa titreşim ve bildirim yine çalışır.
        }
    }

    static void postAlert(Context c, String title, String body) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.cancel(ID_ALERT); // bileklik her seferinde yeni bildirim görsün
        nm.notify(ID_ALERT, new Notification.Builder(c, CHANNEL_ALERT)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(openApp(c))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .build());
    }

    private Notification timerNotification(int phase, long remaining) {
        return new Notification.Builder(this, CHANNEL_TIMER)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(LABELS[phase % 2])
                .setContentText("Set " + (phase / 2 + 1) + "/" + sets)
                .setWhen(System.currentTimeMillis() + remaining)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setContentIntent(openApp(this))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    private static PendingIntent openApp(Context c) {
        return PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
    }

    static boolean canNotify(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        return nm.areNotificationsEnabled()
                && nm.getNotificationChannel(CHANNEL_ALERT).getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static void createChannels(Context c) {
        NotificationChannel timer = new NotificationChannel(CHANNEL_TIMER, "Sayaç", NotificationManager.IMPORTANCE_LOW);
        NotificationChannel alert = new NotificationChannel(CHANNEL_ALERT, "Tempo değişimi", NotificationManager.IMPORTANCE_HIGH);
        alert.setSound(null, null); // sesi servis çalar
        alert.enableVibration(true);
        alert.setVibrationPattern(VIBRATION);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(timer);
        nm.createNotificationChannel(alert);
    }
}
