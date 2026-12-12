package io.github.dfground.ohayoalarm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 再起動・アプリ更新・時刻変更のあとに、アラームを登録しなおす */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent in) {
        AlarmScheduler.scheduleNext(c);
    }
}
