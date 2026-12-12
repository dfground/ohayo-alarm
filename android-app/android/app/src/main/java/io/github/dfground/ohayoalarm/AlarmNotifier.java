package io.github.dfground.ohayoalarm;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import org.json.JSONObject;

/** 全画面のアラーム通知を出す。音は通知が消えるまでくりかえし鳴る */
public final class AlarmNotifier {
    static final String ACTION_RING = "io.github.dfground.ohayoalarm.RING";
    static final String CH_WAKE = "wake_alarm_v1";
    static final String CH_BED = "bed_alarm_v1";
    static final int NOTIF_ID = 7;
    static final String K_PENDING = "pending";
    private static final int REQ_RING = 2001;

    private AlarmNotifier() {}

    static void ensureChannels(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        AudioAttributes aa = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        Uri wakeSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (wakeSound == null) wakeSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        NotificationChannel w = new NotificationChannel(CH_WAKE, "あさのアラーム", NotificationManager.IMPORTANCE_HIGH);
        w.setDescription("あさのQRを読み取るまで鳴りつづけます");
        w.setSound(wakeSound, aa);
        w.enableVibration(true);
        w.setVibrationPattern(new long[]{0, 600, 400, 600});
        w.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(w);
        Uri bedSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        NotificationChannel b = new NotificationChannel(CH_BED, "おやすみアラーム", NotificationManager.IMPORTANCE_HIGH);
        b.setDescription("ねる時間の10分まえから、チェックするまで10分おきに鳴ります");
        b.setSound(bedSound, aa);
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

    static void ring(Context c, String kind, long at, boolean test) {
        ensureChannels(c);
        savePending(c, kind, at, test);
        boolean bed = "bed".equals(kind);
        PendingIntent full = PendingIntent.getActivity(c, REQ_RING, ringIntent(c, kind, at, test),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder nb = new NotificationCompat.Builder(c, bed ? CH_BED : CH_WAKE)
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
