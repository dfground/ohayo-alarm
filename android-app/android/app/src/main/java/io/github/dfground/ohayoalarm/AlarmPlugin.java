package io.github.dfground.ohayoalarm;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import androidx.core.app.NotificationManagerCompat;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import org.json.JSONArray;
import org.json.JSONObject;

/** 画面（JavaScript）とアラームの仕組みをつなぐ */
@CapacitorPlugin(
    name = "OhayoAlarm",
    permissions = {
        @Permission(alias = "notifications", strings = { "android.permission.POST_NOTIFICATIONS" }),
        @Permission(alias = "camera", strings = { Manifest.permission.CAMERA })
    }
)
public class AlarmPlugin extends Plugin {
    static AlarmPlugin instance;

    @Override
    public void load() {
        instance = this;
        AlarmNotifier.ensureChannels(getContext());
    }

    /** 予定一覧 [{at, kind}] を受け取って保存し、いちばん近いものを登録する */
    @PluginMethod
    public void setSchedule(PluginCall call) {
        JSArray items = call.getArray("items");
        JSONArray clean = new JSONArray();
        if (items != null) {
            for (int i = 0; i < items.length(); i++) {
                JSONObject o = items.optJSONObject(i);
                if (o == null) continue;
                try {
                    JSONObject c = new JSONObject();
                    c.put("at", o.optLong("at"));
                    boolean bed = "bed".equals(o.optString("kind"));
                    c.put("kind", bed ? "bed" : "wake");
                    c.put("sound", AlarmNotifier.soundName(o.optString("sound"), bed ? "night" : "melody"));
                    if (bed && o.optLong("end") > 0) c.put("end", o.optLong("end"));
                    clean.put(c);
                } catch (Exception ignored) {}
            }
        }
        AlarmScheduler.setItems(getContext(), clean);
        AlarmScheduler.scheduleNext(getContext());
        JSObject r = new JSObject();
        JSONObject n = AlarmScheduler.next(getContext());
        r.put("next", n == null ? 0 : n.optLong("at"));
        call.resolve(r);
    }

    /** sec 秒後に、本番と同じしくみでためしに鳴らす */
    @PluginMethod
    public void testRing(PluginCall call) {
        int sec = call.getInt("sec", 10);
        String kind = "bed".equals(call.getString("kind")) ? "bed" : "wake";
        AlarmScheduler.addTest(getContext(), kind, System.currentTimeMillis() + sec * 1000L,
                AlarmNotifier.soundName(call.getString("sound"), "bed".equals(kind) ? "night" : "melody"));
        AlarmScheduler.scheduleNext(getContext());
        call.resolve();
    }

    /** 音とふるえだけ止める（アラームの画面はそのまま） */
    @PluginMethod
    public void muteSound(PluginCall call) {
        AlarmNotifier.markMuted(getContext());
        AlarmService.stop(getContext());
        call.resolve();
    }

    /** アラームの音と通知を止める */
    @PluginMethod
    public void stopSound(PluginCall call) {
        AlarmNotifier.stop(getContext());
        if (getActivity() instanceof MainActivity) {
            getActivity().runOnUiThread(() -> ((MainActivity) getActivity()).clearRingFlags());
        }
        call.resolve();
    }

    /** アプリが閉じているあいだに鳴ったアラームを受け取る */
    @PluginMethod
    public void takePendingRing(PluginCall call) {
        JSONObject p = AlarmNotifier.takePending(getContext());
        JSObject r = new JSObject();
        if (p != null) {
            r.put("kind", p.optString("kind"));
            r.put("at", p.optLong("at"));
            r.put("test", p.optBoolean("test"));
        }
        call.resolve(r);
    }

    /** 確実に鳴らすための設定がそろっているか */
    @PluginMethod
    public void status(PluginCall call) {
        call.resolve(buildStatus());
    }

    private JSObject buildStatus() {
        Context c = getContext();
        JSObject r = new JSObject();
        r.put("sdk", Build.VERSION.SDK_INT);
        r.put("notif", NotificationManagerCompat.from(c).areNotificationsEnabled());
        r.put("exact", AlarmScheduler.canExact(c));
        r.put("fullScreen", AlarmNotifier.canFullScreen(c));
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        r.put("battery", pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName()));
        r.put("camera", getPermissionState("camera") == PermissionState.GRANTED);
        JSONObject n = AlarmScheduler.next(c);
        r.put("next", n == null ? 0 : n.optLong("at"));
        return r;
    }

    @PluginMethod
    public void requestNotifications(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 33 && getPermissionState("notifications") != PermissionState.GRANTED) {
            requestPermissionForAlias("notifications", call, "permCallback");
        } else {
            call.resolve(buildStatus());
        }
    }

    @PluginMethod
    public void requestCamera(PluginCall call) {
        if (getPermissionState("camera") != PermissionState.GRANTED) {
            requestPermissionForAlias("camera", call, "permCallback");
        } else {
            call.resolve(buildStatus());
        }
    }

    @PermissionCallback
    private void permCallback(PluginCall call) {
        call.resolve(buildStatus());
    }

    /** 設定画面をひらく: notif / fullScreen / exact / battery / app */
    @PluginMethod
    public void openSettings(PluginCall call) {
        Context c = getContext();
        String which = call.getString("which", "app");
        Uri pkg = Uri.parse("package:" + c.getPackageName());
        Intent i;
        if ("notif".equals(which)) {
            i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName());
        } else if ("fullScreen".equals(which) && Build.VERSION.SDK_INT >= 34) {
            i = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg);
        } else if ("exact".equals(which) && Build.VERSION.SDK_INT >= 31) {
            i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg);
        } else if ("battery".equals(which)) {
            i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg);
        } else {
            i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg);
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
        } catch (Exception e) {
            c.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        call.resolve();
    }

    void deliverRing(String kind, long at, boolean test) {
        JSObject o = new JSObject();
        o.put("kind", kind);
        o.put("at", at);
        o.put("test", test);
        notifyListeners("ring", o, true);
    }
}
