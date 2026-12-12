package io.github.dfground.ohayoalarm;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import org.json.JSONObject;

/** 全画面のアラーム通知を出す。音は通知が消えるまでくりかえし鳴る */
public final class AlarmNotifier {
    static final String ACTION_RING = "io.github.dfground.ohayoalarm.RING";
    static final String[] WAKE_SOUNDS = {"melody", "beep", "bell"};
    static final String CH_BED = "bed_night_v2";
    static final int NOTIF_ID = 7;
    static final String K_PENDING = "pending";
    private static final int REQ_RING = 2001;

    private AlarmNotifier() {}

    static String wakeSound(String s) {
        for (String w : WAKE_SOUNDS) if (w.equals(s)) return w;
        return "melody";
    }

    static String wakeChannel(String sound) { return "wake_" + wakeSound(sound) + "_v2"; }

    private static Uri raw(Context c, String name) {
        return Uri.parse("android.resource://" + c.getPackageName() + "/raw/" + name);
    }

    /** 音ごとに通知チャンネルを作る（チャンネルの音はあとから変えられないため） */
    static void ensureChannels(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        // 以前の版のチャンネル（スマホ標準の音）は消す
        nm.deleteNotificationChannel("wake_alarm_v1");
        nm.deleteNotificationChannel("bed_alarm_v1");
        AudioAttributes aa = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        String[] labels = {"ドミソのメロディ", "ピピピッ", "ベル"};
        for (int i = 0; i < WAKE_SOUNDS.length; i++) {
            NotificationChannel w = new NotificationChannel(wakeChannel(WAKE_SOUNDS[i]),
                    "あさのアラーム（" + labels[i] + "）", NotificationManager.IMPORTANCE_HIGH);
            w.setDescription("あさのQRを読み取るまで鳴りつづけます");
            w.setSound(raw(c, "alarm_" + WAKE_SOUNDS[i]), aa);
            w.enableVibration(true);
            w.setVibrationPattern(new long[]{0, 600, 400, 600});
            w.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(w);
        }
        NotificationChannel b = new NotificationChannel(CH_BED, "おやすみアラーム", NotificationManager.IMPORTANCE_HIGH);
        b.setDescription("ねる時間の10分まえから、チェックするまで10分おきに鳴ります");
        b.setSound(raw(c, "alarm_night"), aa);
        b.enableVibration(false);
        b.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(b);
    }

    static Intent ringIntent(Context c, String kind, long at, boolean test) {
        return new Intent(c, MainActivity.class)
                .setAction(ACTION_RING)
                .putExtra("kind", kind).putExtra("at", at).putExtra("test", test)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    static void ring(Context c, String kind, long at, boolean test, String sound) {
        ensureChannels(c);
        savePending(c, kind, at, test);
        boolean bed = "bed".equals(kind);
        PendingIntent full = PendingIntent.getActivity(c, REQ_RING, ringIntent(c, kind, at, test),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder nb = new NotificationCompat.Builder(c, bed ? CH_BED : wakeChannel(sound))
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(bed ? "そろそろねるじかんだよ" : "おはよう！")
                .setContentText(bed ? "ねるへやのQRコードをよみとろう" : "あさのQRコードをよみとってとめよう")
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setFullScreenIntent(full, true)
                .setContentIntent(full)
                .setOngoing(!bed)
                .setAutoCancel(false);
        if (bed) nb.setTimeoutAfter(60_000L);
        Notification n = nb.build();
        n.flags |= Notification.FLAG_INSISTENT;
        try {
            NotificationManagerCompat.from(c).notify(NOTIF_ID, n);
        } catch (SecurityException ignored) {
            // 通知が許可されていない
        }
        // アプリが前に出ているときは、そのまま画面に知らせる
        if (MainActivity.isResumed() && AlarmPlugin.instance != null) {
            AlarmPlugin.instance.deliverRing(kind, at, test);
        }
    }

    static void stop(Context c) {
        NotificationManagerCompat.from(c).cancel(NOTIF_ID);
        AlarmScheduler.prefs(c).edit().remove(K_PENDING).apply();
    }

    static void savePending(Context c, String kind, long at, boolean test) {
        try {
            JSONObject o = new JSONObject();
            o.put("kind", kind); o.put("at", at); o.put("test", test);
            AlarmScheduler.prefs(c).edit().putString(K_PENDING, o.toString()).apply();
        } catch (Exception ignored) {}
    }

    static JSONObject takePending(Context c) {
        String s = AlarmScheduler.prefs(c).getString(K_PENDING, null);
        if (s == null) return null;
        AlarmScheduler.prefs(c).edit().remove(K_PENDING).apply();
        try { return new JSONObject(s); } catch (Exception e) { return null; }
    }

    static boolean canFullScreen(Context c) {
        if (Build.VERSION.SDK_INT < 34) return true;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        return nm != null && nm.canUseFullScreenIntent();
    }
}
