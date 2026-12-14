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
    static final int NOTIF_ID = 7;
    static final String K_PENDING = "pending";
    static final String K_MUTED = "bed_muted_at";
    private static final long MUTE_HOLD = 5L * 3600_000L;   // おやすみ1回ぶん（10分まえ+4時間）より少し長く
    private static final int REQ_RING = 2001;

    private AlarmNotifier() {}

    static final String[] SOUNDS = {"melody", "beep", "bell", "night"};

    /** えらべる音の名前なら そのまま、ちがえば def を返す */
    static String soundName(String s, String def) {
        for (String w : SOUNDS) if (w.equals(s)) return w;
        return def;
    }

    static final String CH_SCREEN = "alarm_screen_v3";

    /** アラーム画面を出すための通知チャンネル（音は AlarmService が鳴らすので、ここは無音） */
    static void ensureChannels(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        for (String old : new String[]{"wake_alarm_v1", "bed_alarm_v1", "wake_melody_v2", "wake_beep_v2", "wake_bell_v2", "bed_night_v2"}) {
            nm.deleteNotificationChannel(old);
        }
        NotificationChannel ch = new NotificationChannel(CH_SCREEN, "アラーム", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("アラームが鳴ったときに、ロック画面の上にアラーム画面を出します");
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
    }

    static Intent ringIntent(Context c, String kind, long at, boolean test) {
        return new Intent(c, MainActivity.class)
                .setAction(ACTION_RING)
                .putExtra("kind", kind).putExtra("at", at).putExtra("test", test)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    static void ring(Context c, String kind, long at, boolean test, String sound, long end) {
        savePending(c, kind, at, test);
        AlarmService.start(c, kind, at, test, sound, end);
        // アプリが前に出ているときは、そのまま画面に知らせる
        if (MainActivity.isResumed() && AlarmPlugin.instance != null) {
            AlarmPlugin.instance.deliverRing(kind, at, test);
        }
    }

    static void stop(Context c) {
        AlarmService.stop(c);
        NotificationManagerCompat.from(c).cancel(NOTIF_ID);
        AlarmScheduler.prefs(c).edit().remove(K_PENDING).remove(K_MUTED).apply();
    }

    /** 「おとだけとめる」をした時刻を覚えておく（おやすみアラームの鳴らしなおしを止める） */
    static void markMuted(Context c) {
        AlarmScheduler.prefs(c).edit().putLong(K_MUTED, System.currentTimeMillis()).apply();
    }

    static boolean isMuted(Context c) {
        long t = AlarmScheduler.prefs(c).getLong(K_MUTED, 0);
        return t > 0 && System.currentTimeMillis() - t < MUTE_HOLD;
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
