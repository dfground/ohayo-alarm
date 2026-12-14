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
        long end = in.getLongExtra("end", 0);
        AlarmScheduler.prune(c, at);
        long now = System.currentTimeMillis();
        // 電源が切れていたなどで3時間以上おくれたもの、おやすみチェックの終わりをすぎたものは鳴らさない
        // おうちの人が「おとだけとめる」をしたおやすみアラームは、10分おきの鳴らしなおしもしない
        boolean late = now - at >= 3L * 3600_000L || (end > 0 && now >= end);
        boolean muted = "bed".equals(kind) && !test && AlarmNotifier.isMuted(c);
        if (!late && !muted) {
            AlarmNotifier.ring(c, kind, at, test, sound, end);
        }
        AlarmScheduler.scheduleNext(c);
    }
}
