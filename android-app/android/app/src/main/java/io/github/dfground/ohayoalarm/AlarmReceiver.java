package io.github.dfground.ohayoalarm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 予定の時刻になったら呼ばれる。アラームを鳴らして、次の予定を登録する */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent in) {
        String kind = in.getStringExtra("kind");
        if (kind == null) kind = "wake";
        long at = in.getLongExtra("at", System.currentTimeMillis());
        boolean test = in.getBooleanExtra("test", false);
        String sound = in.getStringExtra("sound");
        AlarmScheduler.prune(c, at);
        // 電源が切れていたなどで3時間以上おくれたものは鳴らさない
        if (System.currentTimeMillis() - at < 3L * 3600_000L) {
            AlarmNotifier.ring(c, kind, at, test, sound);
        }
        AlarmScheduler.scheduleNext(c);
    }
}
