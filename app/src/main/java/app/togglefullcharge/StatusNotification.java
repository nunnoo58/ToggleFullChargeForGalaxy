package app.togglefullcharge;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

import java.text.DateFormat;
import java.util.Date;

/**
 * 앱의 알림 하나. 상태에 따라 내용을 바꾼다: 감지 중 → 제한 중(충전기 연결됨) → 제한 해제 중.
 * 감지 서비스가 도는 동안 충전기를 뽑은 상태의 알림은 모두 감지 중 카테고리(CH_WATCH)와
 * ChargeWatch.WATCH_ID로 보내, 사용자가 그 카테고리 하나만 끄면 뽑은 동안 아무 알림도 보이지 않게 한다.
 * 꺼 둔 카테고리로 바꾸는 알림은 시스템이 무시해 이전 내용이 남으므로, 번호를 옮겨 이전 알림을 지운다.
 * 포그라운드 서비스(ChargeWatch, BoostService)는 둘 다 currentId()를 따라 같은 번호를 쓴다.
 */
final class StatusNotification {

    static final int ID = 1;
    private static final String CH_BOOST = "boost";
    private static final String CH_NOTICE = "charge";
    static final String CH_WATCH = "watch";

    /** 충전기 연결 여부. 감지 서비스가 시작할 때 읽고 연결·분리 방송으로 갱신 */
    static volatile boolean plugged = false;
    /** 제한 해제를 시작하는 중(아직 결과 전) */
    static volatile boolean checking = false;
    /** 제한 해제 중 덧붙이는 안내(충전이 재개되지 않을 때 등) */
    static volatile String boostHint = null;

    private StatusNotification() {}

    /**
     * 현재 상태로 알림을 다시 그림. 번호가 바뀌면 두 서비스 모두 새 번호로 옮김.
     * 제한 해제 서비스를 먼저 조용히 옮긴 뒤 감지 서비스가 최종 내용(소리 포함)을 냄
     */
    static void update(Context ctx, boolean alert) {
        ChargeWatch w = ChargeWatch.instance;
        BoostService s = BoostService.instance;
        if (s != null) s.refresh(w == null);
        if (w != null) w.refresh(alert);
    }

    /**
     * 충전기 연결: 누를 버튼에 의미가 있으면 소리를 냄.
     * 제한 중이면 [제한 해제], 해제 중에 설정값을 넘었으면 [제한 복구]
     */
    static void onConnected(Context ctx) {
        plugged = true;
        int pct = batteryPercent(ctx);
        // 이미 100%면 버튼이 없으므로 조용히 바꿈
        boolean alert = pct < 100 && (ChargeLimiter.isActive(ctx) ? pct > limit(ctx) : canLift(ctx));
        update(ctx, alert);
    }

    static void onDisconnected(Context ctx) {
        plugged = false;
        update(ctx, false);
    }

    /** 제한이 걸려 있어 [제한 해제]가 의미 있는 상태 */
    private static boolean canLift(Context ctx) {
        int mode = ChargeLimiter.readMode(ctx);
        return ChargeLimiter.hasPermission(ctx) && mode != ChargeLimiter.MODE_OFF
                && mode != ChargeLimiter.MODE_UNSUPPORTED && !ChargeLimiter.isLimitFull(ctx, mode);
    }

    /** 감지 서비스가 돌고 충전기가 뽑혀 있음: 감지 중 카테고리로 보냄 */
    static boolean unplugged() {
        return ChargeWatch.instance != null && !plugged;
    }

    static int currentId() {
        return unplugged() ? ChargeWatch.WATCH_ID : ID;
    }

    /**
     * 형식: 제목은 상태, 내용은 "배터리 N% · 세부", 버튼은 반대 동작.
     *   제한 중:  80%로 제한 중 / 배터리 92% · 충전기 연결됨 / [제한 해제]
     *   해제 중:  100%까지 충전 중 / 배터리 92% · 완충 또는 오후 1:54에 자동 복구 / [제한 복구]
     * 이미 100%면 누를 것이 없으므로 버튼을 모두 뺀다.
     */
    static Notification build(Context ctx, boolean alert) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        // 이미 있는 채널이면 이름만 갱신됨 (앱 언어를 바꾼 경우 반영)
        nm.createNotificationChannel(new NotificationChannel(
                CH_BOOST, ctx.getString(R.string.noti_channel), NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel(
                CH_NOTICE, ctx.getString(R.string.charge_noti_channel), NotificationManager.IMPORTANCE_DEFAULT));
        // 감지 중 알림은 가장 낮은 중요도로 두어 상태 표시줄에 아이콘이 나오지 않게 함
        nm.createNotificationChannel(new NotificationChannel(
                CH_WATCH, ctx.getString(R.string.watch_channel), NotificationManager.IMPORTANCE_MIN));

        int pct = batteryPercent(ctx);
        String channel;
        String title;
        String text = null;
        String button = null;
        PendingIntent action = null;

        if (ChargeLimiter.isActive(ctx)) {
            // 연결 순간 알릴 때만 소리가 나는 채널을 씀
            channel = alert ? CH_NOTICE : CH_BOOST;
            title = ctx.getString(R.string.noti_title);
            String until = DateFormat.getTimeInstance(DateFormat.SHORT)
                    .format(new Date(ChargeLimiter.endAt(ctx)));
            String detail = ctx.getString(R.string.noti_text, until);
            if (boostHint != null) detail += " · " + boostHint;
            text = ctx.getString(R.string.state_text, pct, detail);
            button = ctx.getString(R.string.btn_restore_limit);
            action = PendingIntent.getBroadcast(ctx, 2,
                    new Intent(ctx, ActionReceiver.class).setAction(ActionReceiver.ACTION_RESTORE),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        } else if (checking) {
            channel = CH_BOOST;
            title = ctx.getString(R.string.noti_title);
            text = ctx.getString(R.string.noti_checking);
        } else if (plugged && ChargeWatch.instance != null) {
            channel = CH_NOTICE;
            int mode = ChargeLimiter.readMode(ctx);
            title = mode == 1
                    ? ctx.getString(R.string.state_capped, limit(ctx))
                    : ctx.getString(R.string.state_mode, ChargeLimiter.describeMode(ctx, mode));
            text = ctx.getString(R.string.state_text, pct, ctx.getString(R.string.charge_noti_title));
            if (canLift(ctx)) {
                button = ctx.getString(R.string.btn_lift);
                // 알림 버튼을 누른 것은 사용자 조작이라 포그라운드 서비스를 시작할 수 있음
                action = PendingIntent.getForegroundService(ctx, 6,
                        new Intent(ctx, BoostService.class).setAction(BoostService.ACTION_START),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            }
        } else {
            channel = CH_WATCH;
            title = ctx.getString(R.string.watch_text);
        }
        if (unplugged()) channel = CH_WATCH;

        Notification.Builder b = new Notification.Builder(ctx, channel)
                .setSmallIcon(R.drawable.ic_bolt)
                .setContentTitle(title)
                .setOngoing(true)
                // 연결한 순간에만 소리를 냄 (상태 갱신, 서비스 재시작, 배터리 변화마다 울리지 않게)
                .setOnlyAlertOnce(!alert)
                .setContentIntent(PendingIntent.getActivity(ctx, 3,
                        new Intent(ctx, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        // 처음 올리는 알림도 조용히: 요약 알림만 울리는 묶음으로 두면 소리가 나지 않음 (androidx의 setSilent와 같은 방식)
        if (!alert) b.setGroup("status").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY);
        if (text != null) b.setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text));
        if (action != null && pct < 100) b.addAction(new Notification.Action.Builder(null, button, action).build());
        return b.build();
    }

    /** 최대 모드의 한도(설정값). 읽지 못하면 80 */
    private static int limit(Context ctx) {
        int t = ChargeLimiter.readThreshold(ctx);
        return t > 0 ? t : 80;
    }

    static boolean readPlugged(Context ctx) {
        Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    private static int batteryPercent(Context ctx) {
        Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b == null) return -1;
        int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        return level >= 0 && scale > 0 ? Math.round(level * 100f / scale) : -1;
    }
}
