package app.togglefullcharge;

import android.app.Activity;
import android.content.SharedPreferences;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** 앱을 열 때 하루에 한 번 GitHub 최신 릴리스를 확인하고, 더 새 버전이면 토스트로 알림 */
final class UpdateChecker {
    private static final String LATEST =
            "https://api.github.com/repos/nunnoo58/ToggleFullChargeForGalaxy/releases/latest";
    private static final String P_CHECKED_AT = "update_checked_at";
    private static final long INTERVAL = 24L * 60 * 60 * 1000;

    private UpdateChecker() {}

    static void maybeCheck(final Activity a) {
        final SharedPreferences p = a.getSharedPreferences("update", Activity.MODE_PRIVATE);
        final long now = System.currentTimeMillis();
        long last = p.getLong(P_CHECKED_AT, 0);
        if (now - last >= 0 && now - last < INTERVAL) return;

        final String current;
        try {
            current = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                String latest = fetchLatestTag();
                if (latest == null) return;  // 실패하면 기록하지 않아 다음 실행 때 다시 확인
                p.edit().putLong(P_CHECKED_AT, now).apply();
                if (compare(latest, current) <= 0) return;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (a.isDestroyed()) return;
                        Toast.makeText(a, R.string.update_available, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private static String fetchLatestTag() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(LATEST).openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            if (c.getResponseCode() != 200) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
            return new JSONObject(out.toString("UTF-8")).optString("tag_name", null);
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** "v2.10.0"과 "2.9.1"처럼 앞의 v를 빼고 점으로 나눈 숫자를 차례로 비교 */
    static int compare(String a, String b) {
        String[] x = a.replaceFirst("^[vV]", "").split("\\.");
        String[] y = b.replaceFirst("^[vV]", "").split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int d = Integer.compare(num(x, i), num(y, i));
            if (d != 0) return d;
        }
        return 0;
    }

    private static int num(String[] s, int i) {
        if (i >= s.length) return 0;
        try {
            return Integer.parseInt(s[i].replaceAll("\\D.*", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
