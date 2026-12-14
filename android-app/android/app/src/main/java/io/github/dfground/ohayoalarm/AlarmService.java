package io.github.dfground.ohayoalarm;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

/**
 * アラームの音を鳴らすサービス。
 * 通知の音は音量ボタンを押すと止まってしまうので、自分で音を鳴らす。
 * 音量ボタンはアラームの音量を変えるだけで、鳴りはじめの音量より下げられないようにする。
 */
public class AlarmService extends Service {
    private static final long MAX_LENGTH = 60L * 60_000L;          // あさは念のため最長60分で止める
    private static final long BED_MAX = 4L * 3600_000L + 600_000L; // よるはチェックするまで鳴りつづける（終わりが分からないときは最長4時間10分）
    private MediaPlayer player;
    private Vibrator vibrator;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int volumeFloor = -1;
    private String playingKind = null;

    private final Runnable guard = new Runnable() {
        @Override public void run() {
            try {
                AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                if (am != null && volumeFloor > 0 && am.getStreamVolume(AudioManager.STREAM_ALARM) < volumeFloor) {
                    am.setStreamVolume(AudioManager.STREAM_ALARM, volumeFloor, 0);
                }
            } catch (Exception ignored) {}
            handler.postDelayed(this, 700);
        }
    };
    private final Runnable stopper = this::stopSelf;

    static void start(Context c, String kind, long at, boolean test, String sound, long end) {
        Intent i = new Intent(c, AlarmService.class)
                .putExtra("kind", kind).putExtra("at", at).putExtra("test", test).putExtra("sound", sound)
                .putExtra("end", end);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Exception ignored) {}
    }

    static void stop(Context c) {
        c.stopService(new Intent(c, AlarmService.class));
    }

    @Override
    public int onStartCommand(Intent in, int flags, int startId) {
        String kind = in != null ? in.getStringExtra("kind") : "wake";
        if (kind == null) kind = "wake";
        long at = in != null ? in.getLongExtra("at", System.currentTimeMillis()) : System.currentTimeMillis();
        boolean test = in != null && in.getBooleanExtra("test", false);
        String sound = in != null ? in.getStringExtra("sound") : null;
        long end = in != null ? in.getLongExtra("end", 0) : 0;
        boolean bed = "bed".equals(kind);

        Notification n = buildNotification(kind, at, test, bed);
        int type = Build.VERSION.SDK_INT >= 29 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK : 0;
        try {
            ServiceCompat.startForeground(this, AlarmNotifier.NOTIF_ID, n, type);
        } catch (Exception e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        // おやすみアラームが鳴っている最中の10分おきの鳴らしなおしは、音をそのまま続ける
        if (bed && "bed".equals(playingKind) && player != null) return START_NOT_STICKY;
        play("alarm_" + AlarmNotifier.soundName(sound, bed ? "night" : "melody"), !bed);
        playingKind = kind;
        long len = MAX_LENGTH;
        if (bed) {
            long left = end - System.currentTimeMillis();
            len = end > 0 && left > 0 ? Math.min(left, BED_MAX) : BED_MAX;
        }
        handler.removeCallbacks(stopper);
        handler.postDelayed(stopper, len);
        return START_NOT_STICKY;
    }

    private Notification buildNotification(String kind, long at, boolean test, boolean bed) {
        AlarmNotifier.ensureChannels(this);
        PendingIntent full = PendingIntent.getActivity(this, 2001, AlarmNotifier.ringIntent(this, kind, at, test),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, AlarmNotifier.CH_SCREEN)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(bed ? "そろそろねるじかんだよ" : "おはよう！")
                .setContentText(bed ? "ねるへやのQRコードをよみとろう" : "あさのQRコードをよみとってとめよう")
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setFullScreenIntent(full, true)
                .setContentIntent(full)
                .setOngoing(true)
                .setSilent(true)
                .build();
    }

    private void play(String raw, boolean vibrate) {
        release();
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
            int cur = am.getStreamVolume(AudioManager.STREAM_ALARM);
            // 鳴りはじめの音量より下げられないようにする。0や小さすぎるときは4割まで上げる
            volumeFloor = Math.max(cur, (int) Math.ceil(max * 0.4));
            try { if (cur < volumeFloor) am.setStreamVolume(AudioManager.STREAM_ALARM, volumeFloor, 0); } catch (Exception ignored) {}
        }
        int id = getResources().getIdentifier(raw, "raw", getPackageName());
        if (id == 0) id = R.raw.alarm_melody;
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            AssetFileDescriptor fd = getResources().openRawResourceFd(id);
            player.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            fd.close();
            player.setLooping(true);
            player.prepare();
            player.start();
        } catch (Exception e) {
            release();
        }
        handler.removeCallbacks(guard);
        handler.post(guard);
        if (vibrate) {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 600, 400, 600, 1200}, 0));
            }
        }
    }

    private void release() {
        playingKind = null;
        handler.removeCallbacks(guard);
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) {}
            player.release();
            player = null;
        }
        if (vibrator != null) { vibrator.cancel(); vibrator = null; }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(stopper);
        release();
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
