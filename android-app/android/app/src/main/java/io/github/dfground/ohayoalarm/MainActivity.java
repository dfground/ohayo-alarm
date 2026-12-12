package io.github.dfground.ohayoalarm;

import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import androidx.activity.EdgeToEdge;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    private static boolean resumed = false;

    static boolean isResumed() { return resumed; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(AlarmPlugin.class);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        // 音量ボタンでアラームの音量を調整できるようにする
        setVolumeControlStream(AudioManager.STREAM_ALARM);
        // アラームで起動されたときの処理は BridgeActivity.load() が onNewIntent 経由で呼ぶ
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleRing(intent);
    }

    @Override
    public void onResume() {
        super.onResume();
        resumed = true;
    }

    @Override
    public void onPause() {
        resumed = false;
        super.onPause();
    }

    /** アラームで起動されたときは、ロック画面の上に出して画面をつける */
    private void handleRing(Intent in) {
        if (in == null || !AlarmNotifier.ACTION_RING.equals(in.getAction())) return;
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (AlarmPlugin.instance != null) {
            AlarmPlugin.instance.deliverRing(in.getStringExtra("kind"),
                    in.getLongExtra("at", System.currentTimeMillis()),
                    in.getBooleanExtra("test", false));
        }
    }

    void clearRingFlags() {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(false);
            setTurnScreenOn(false);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
}
