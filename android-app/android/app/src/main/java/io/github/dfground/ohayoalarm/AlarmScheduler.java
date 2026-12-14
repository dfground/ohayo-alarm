package io.github.dfground.ohayoalarm;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;

/** アラーム予定の保存と、いちばん近い1件をシステムのアラームに登録する */
public final class AlarmScheduler {
    static final String PREFS = "ohayo_alarm";
    static final String K_ITEMS = "items";     // JS から渡された予定
    static final String K_TESTS = "tests";     // ためしに鳴らす用
    static final String ACTION_FIRE = "io.github.dfground.ohayoalarm.FIRE";
    private static final int REQ_FIRE = 1001;
    private static final int REQ_SHOW = 1002;

    private AlarmScheduler() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static JSONArray read(Context c, String key) {
        try { return new JSONArray(prefs(c).getString(key, "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    static void write(Context c, String key, JSONArray a) {
        prefs(c).edit().putString(key, a.toString()).apply();
    }

    static void setItems(Context c, JSONArray items) { write(c, K_ITEMS, items); }

    static void addTest(Context c, String kind, long at, String sound) {
        JSONArray t = read(c, K_TESTS);
        try {
            JSONObject o = new JSONObject();
            o.put("at", at); o.put("kind", kind); o.put("test", true); o.put("sound", sound);
            t.put(o);
        } catch (Exception ignored) {}
        write(c, K_TESTS, t);
    }

    /** at 以前の予定を消す */
    static void prune(Context c, long upto) {
        for (String key : new String[]{K_ITEMS, K_TESTS}) {
            JSONArray a = read(c, key), b = new JSONArray();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null && o.optLong("at") > upto) b.put(o);
            }
            write(c, key, b);
        }
    }

    static JSONObject next(Context c) {
        long now = System.currentTimeMillis();
        JSONObject best = null;
        for (String key : new String[]{K_ITEMS, K_TESTS}) {
            JSONArray a = read(c, key);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                long at = o.optLong("at");
                if (at <= now) continue;
                if (best == null || at < best.optLong("at")) best = o;
            }
        }
        return best;
    }

    private static PendingIntent firePi(Context c, JSONObject o) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(ACTION_FIRE);
        if (o != null) {
            i.putExtra("kind", o.optString("kind", "wake"));
            i.putExtra("at", o.optLong("at"));
            i.putExtra("test", o.optBoolean("test", false));
            i.putExtra("sound", o.optString("sound", ""));
            i.putExtra("end", o.optLong("end", 0));
        }
        return PendingIntent.getBroadcast(c, REQ_FIRE, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** いちばん近い予定を1件だけ登録する（鳴ったら AlarmReceiver が次を登録する） */
    static void scheduleNext(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        JSONObject n = next(c);
        PendingIntent op = firePi(c, n);
        if (n == null) { am.cancel(op); return; }
        long at = n.optLong("at");
        PendingIntent show = PendingIntent.getActivity(c, REQ_SHOW, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op);
            } else {
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), op);
            }
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op);
        }
    }

    static boolean canExact(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }
}
