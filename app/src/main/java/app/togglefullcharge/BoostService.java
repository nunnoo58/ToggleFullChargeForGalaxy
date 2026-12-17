package app.togglefullcharge;

import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.widget.Toast;

/**
 * 제한 해제 상태 동안만 실행되는 포그라운드 서비스.
 * 배터리 상태를 감시하다가 완충 / 시간 초과 / (옵션) 분리 시 원래 제한으로 복구한다.
 */
public class BoostService extends Service {

    public static final String ACTION_TOGGLE = "app.togglefullcharge.TOGGLE";
    public static final String ACTION_START = "app.togglefullcharge.START";

    /** 제한 해제 후 이 시간이 지나도 충전이 재개되지 않으면 케이블 재연결 안내 */
    private static final long STALL_HINT_MS = 90_000L;
    /** 분리 후 이 시간 안에 다시 연결되면 복구하지 않음 (무선 패드에서 잠깐 어긋나는 경우) */
    private static final long UNPLUG_GRACE_MS = 15_000L;

    private BroadcastReceiver batteryReceiver;
    private boolean wasPlugged = false;
    /** 알림 번호를 옮길 때 씀. 실행 중이 아니면 null */
    static volatile BoostService instance;
    /** 이 서비스가 포그라운드 알림으로 쓰는 번호 */
    private int fgId;

    private long startedAt;
    private boolean stallHintShown = false;

    // 분리 중에는 배터리 방송이 뜸해서 유예 시간은 별도 타이머로 잼
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable unplugRestore = new Runnable() {
        @Override
        public void run() { finishWith(getString(R.string.restore_unplug)); }
    };

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // getForegroundService로 시작되면 5초 안에 startForeground를 반드시 호출해야 함
        instance = this;
        StatusNotification.checking = true;
        fgId = StatusNotification.currentId();
        startForeground(fgId, StatusNotification.build(this, false),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        StatusNotification.checking = false;

        String action = intent != null ? intent.getAction() : null;
        if (ACTION_TOGGLE.equals(action) && ChargeLimiter.isActive(this)) {
            ChargeLimiter.restore(this);
            toast(getString(R.string.toast_restored));
            stopSelfNow();
            return START_NOT_STICKY;
        }

        if (!ChargeLimiter.isActive(this)) {
            ChargeLimiter.StartResult r = ChargeLimiter.startBoost(this);
            if (r != ChargeLimiter.StartResult.STARTED) {
                toast(messageFor(r));
                // 앱이 꺼진 사이 설정이 바뀌었을 수 있으므로 누른 순간의 상태로 위젯을 다시 그림
                ChargeWidgetProvider.updateAll(this);
                if (r == ChargeLimiter.StartResult.NO_PERMISSION
                        || r == ChargeLimiter.StartResult.UNSUPPORTED) {
                    startActivity(new Intent(this, MainActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
                stopSelfNow();
                return START_NOT_STICKY;
            }
            toast(getString(R.string.toast_boost));
        }

        startedAt = System.currentTimeMillis();
        stallHintShown = false;
        registerBatteryWatcher();
        updateNotification(null);
        return START_NOT_STICKY;
    }

    private void registerBatteryWatcher() {
        if (batteryReceiver != null) return;
        batteryReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) { onBattery(i); }
        };
        // ACTION_BATTERY_CHANGED는 sticky라 등록 즉시 현재 상태가 한 번 들어옴
        Intent sticky = registerReceiver(batteryReceiver,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky != null) {
            wasPlugged = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        }
    }

    private void onBattery(Intent i) {
        if (!ChargeLimiter.isActive(this)) { stopSelfNow(); return; }

        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int pct = level >= 0 && scale > 0 ? Math.round(level * 100f / scale) : -1;
        int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
        boolean plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;

        // 1) 완충 감지
        if (pct >= 100 || status == BatteryManager.BATTERY_STATUS_FULL) {
            finishWith(getString(R.string.restore_full));
            return;
        }
        // 2) 시간 초과 (알람이 늦을 때의 보조 확인)
        if (System.currentTimeMillis() >= ChargeLimiter.endAt(this)) {
            finishWith(getString(R.string.restore_timeout));
            return;
        }
        // 3) 분리 시 복구 (옵션): 유예 시간 뒤 복구, 그 전에 다시 연결되면 취소
        if (plugged) {
            handler.removeCallbacks(unplugRestore);
        } else if (wasPlugged && ChargeLimiter.restoreOnUnplug(this)) {
            handler.postDelayed(unplugRestore, UNPLUG_GRACE_MS);
        }
        wasPlugged = plugged;

        // 제한을 풀었는데도 '충전 안 함' 상태로 멈춰 있으면 안내
        String hint = null;
        if (plugged && status == BatteryManager.BATTERY_STATUS_NOT_CHARGING
                && System.currentTimeMillis() - startedAt > STALL_HINT_MS) {
            hint = getString(R.string.hint_replug);
            stallHintShown = true;
        } else if (stallHintShown && status == BatteryManager.BATTERY_STATUS_CHARGING) {
            stallHintShown = false;
        }
        updateNotification(hint);
    }

    private void finishWith(String msg) {
        ChargeLimiter.restore(this);
        toast(msg);
        stopSelfNow();
    }

    // ---------- 알림 ----------

    private void updateNotification(String hint) {
        StatusNotification.boostHint = hint;
        StatusNotification.update(this, false);
    }

    /**
     * 알림 번호가 바뀌었으면 새 번호로 옮김(이전 번호는 다른 서비스가 쓰지 않을 때 시스템이 지움).
     * post면 번호가 같아도 내용을 다시 냄 (감지 서비스가 없어 대신 그릴 곳이 없을 때)
     */
    void refresh(boolean post) {
        int id = StatusNotification.currentId();
        if (id != fgId) {
            startForeground(id, StatusNotification.build(this, false),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            fgId = id;
        } else if (post) {
            getSystemService(NotificationManager.class).notify(id, StatusNotification.build(this, false));
        }
    }

    // ---------- 기타 ----------

    private void stopSelfNow() {
        stopSelf();  // 알림 정리는 onDestroy에서 (복구 버튼 등으로 밖에서 멈춰도 같은 처리)
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private String messageFor(ChargeLimiter.StartResult r) {
        switch (r) {
            case NO_PERMISSION: return getString(R.string.err_no_permission);
            case UNSUPPORTED: return getString(R.string.err_unsupported);
            case ALREADY_UNLIMITED: return getString(R.string.err_already_off);
            case ALREADY_ACTIVE: return getString(R.string.err_already_active);
            case LIMIT_FULL: return getString(R.string.err_limit_full);
            case FAILED: return getString(R.string.err_failed);
            default: return "";
        }
    }

    @Override
    public void onDestroy() {
        instance = null;
        StatusNotification.boostHint = null;
        // 감지 서비스가 알림을 이어받게 한 뒤 이 서비스의 알림을 정리.
        // 감지 서비스도 같은 번호를 쓰므로 지우지 않고 떼어 놓기만 함
        ChargeWatch w = ChargeWatch.instance;
        if (w != null) w.refresh(false);
        stopForeground(w != null ? STOP_FOREGROUND_DETACH : STOP_FOREGROUND_REMOVE);
        handler.removeCallbacks(unplugRestore);
        if (batteryReceiver != null) {
            unregisterReceiver(batteryReceiver);
            batteryReceiver = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
