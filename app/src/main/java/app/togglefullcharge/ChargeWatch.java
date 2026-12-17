package app.togglefullcharge;

import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.database.ContentObserver;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;

/**
 * 충전기 연결 감지. 꺼진 앱은 충전기 연결 방송을 받을 수 없으므로 상주 서비스가 직접 받는다.
 * (시스템 작업의 '충전 중' 조건은 연결 후 최대 15분 늦게 충족되어 쓰지 않음)
 * 알림은 BoostService와 하나를 함께 쓴다(StatusNotification).
 */
public class ChargeWatch extends Service {

    static final int WATCH_ID = 3;

    /** 같은 프로세스에서 알림을 갱신할 때 씀. 실행 중이 아니면 null */
    static volatile ChargeWatch instance;

    private BroadcastReceiver powerReceiver;
    private int currentId = 0;
    private int lastPct = -1;

    // 제한 해제·복구(서비스 밖에서 바뀐 경우 포함)와 배터리 보호 설정 변경을 알림에 바로 반영
    private final SharedPreferences.OnSharedPreferenceChangeListener stateListener =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences sp, String key) { refresh(false); }
            };
    private final ContentObserver settingsObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean selfChange) { refresh(false); }
    };

    /** 알림 옵션에 맞춰 서비스를 켜거나 끔. 앱 화면, 재부팅 후, 업데이트 후에 호출(백그라운드 시작 제한의 예외) */
    public static void ensure(Context ctx) {
        Intent i = new Intent(ctx, ChargeWatch.class);
        if (ChargeLimiter.chargeNotice(ctx)) ctx.startForegroundService(i);
        else ctx.stopService(i);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        StatusNotification.plugged = StatusNotification.readPlugged(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        refresh(false);
        if (!ChargeLimiter.chargeNotice(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (powerReceiver == null) {
            powerReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    String a = i.getAction();
                    if (Intent.ACTION_POWER_CONNECTED.equals(a)) {
                        StatusNotification.onConnected(c);
                    } else if (Intent.ACTION_POWER_DISCONNECTED.equals(a)) {
                        StatusNotification.onDisconnected(c);
                    } else {
                        // 배터리 %가 바뀔 때만 다시 그림 (100%가 되면 버튼을 빼야 함)
                        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                        int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                        int pct = level >= 0 && scale > 0 ? Math.round(level * 100f / scale) : -1;
                        if (pct != lastPct) {
                            lastPct = pct;
                            refresh(false);
                        }
                    }
                }
            };
            IntentFilter f = new IntentFilter(Intent.ACTION_POWER_CONNECTED);
            f.addAction(Intent.ACTION_POWER_DISCONNECTED);
            f.addAction(Intent.ACTION_BATTERY_CHANGED);
            registerReceiver(powerReceiver, f);
            ChargeLimiter.listen(this, stateListener);
            getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(ChargeLimiter.KEY_MODE), false, settingsObserver);
            getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(ChargeLimiter.KEY_THRESHOLD), false, settingsObserver);
        }
        return START_STICKY;
    }

    /**
     * 상태에 맞는 번호로 알림을 냄. 번호가 바뀌면 startForeground로 옮겨 이전 알림을 지움
     * (이미 포그라운드인 서비스라 백그라운드에서도 호출 가능)
     */
    void refresh(boolean alert) {
        int id = StatusNotification.usesMainId(this) ? StatusNotification.ID : WATCH_ID;
        if (id != currentId) {
            startForeground(id, StatusNotification.build(this, alert),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            currentId = id;
        } else {
            getSystemService(NotificationManager.class).notify(id, StatusNotification.build(this, alert));
        }
    }

    @Override
    public void onDestroy() {
        instance = null;
        StatusNotification.plugged = false;
        if (powerReceiver != null) {
            unregisterReceiver(powerReceiver);
            powerReceiver = null;
            ChargeLimiter.unlisten(this, stateListener);
            getContentResolver().unregisterContentObserver(settingsObserver);
        }
        if (currentId == StatusNotification.ID && ChargeLimiter.isActive(this)) {
            // 제한 해제 서비스가 같은 알림을 쓰고 있으므로 지우지 않고 그 내용으로 되돌림
            stopForeground(STOP_FOREGROUND_DETACH);
            StatusNotification.update(this, false);
        } else {
            stopForeground(STOP_FOREGROUND_REMOVE);
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
