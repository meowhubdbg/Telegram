package org.telegram.messenger;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * MeowGram update check: reads version.json from the fork on GitHub
 * (updated on every build) and compares it with the installed version
 * code. Automatic checks are throttled by the user's frequency setting
 * and only ever post a notification that opens the channel - no silent
 * install. Any network failure is swallowed.
 */
public class MeowUpdateChecker {

    public static final String CHANNEL_URL = "https://t.me/meowgramOC";
    public static final String GITHUB_URL = "https://github.com/meowhubdbg/Telegram";
    private static final String VERSION_URL =
            "https://raw.githubusercontent.com/meowhubdbg/Telegram/master/version.json";
    private static final String NOTIF_CHANNEL_ID = "meow_updates";
    private static final int NOTIF_ID = 77441;
    private static boolean autoCheckDone;

    public interface Callback {
        /** latestCode <= 0 means the check failed (offline etc). */
        void onResult(int currentCode, int latestCode);
    }

    private MeowUpdateChecker() {
    }

    public static int currentVersionCode() {
        try {
            Context context = ApplicationLoader.applicationContext;
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return info.versionCode / 10;
        } catch (Exception e) {
            return 0;
        }
    }

    public static synchronized void maybeAutoCheck() {
        if (autoCheckDone) {
            return;
        }
        autoCheckDone = true;
        try {
            if (!MeowSettings.updateAutoCheck()) {
                return;
            }
            long intervalMs;
            switch (MeowSettings.updateFreq()) {
                case 0:
                    intervalMs = 0;
                    break;
                case 2:
                    intervalMs = 7L * 24 * 60 * 60 * 1000;
                    break;
                default:
                    intervalMs = 24L * 60 * 60 * 1000;
                    break;
            }
            long now = System.currentTimeMillis();
            if (now - MeowSettings.lastUpdateCheck() < intervalMs) {
                return;
            }
            MeowSettings.setLastUpdateCheck(now);
            check((current, latest) -> {
                if (latest > current && latest > MeowSettings.lastNotifiedUpdate()) {
                    MeowSettings.setLastNotifiedUpdate(latest);
                    notifyNewVersion(latest);
                }
            });
        } catch (Exception ignored) {
        }
    }

    public static void check(Callback callback) {
        new Thread(() -> {
            int latest = -1;
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(VERSION_URL).openConnection();
                connection.setConnectTimeout(8000);
                connection.setReadTimeout(8000);
                connection.setRequestProperty("User-Agent", "MeowGram");
                if (connection.getResponseCode() == 200) {
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                            connection.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            sb.append(line);
                        }
                    }
                    latest = new JSONObject(sb.toString()).optInt("version_code", -1);
                }
            } catch (Exception ignored) {
                latest = -1;
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
            final int result = latest;
            AndroidUtilities.runOnUIThread(() -> callback.onResult(currentVersionCode(), result));
        }, "meow-update-check").start();
    }

    private static void notifyNewVersion(int latestCode) {
        try {
            Context context = ApplicationLoader.applicationContext;
            if (context == null) {
                return;
            }
            NotificationManager manager = (NotificationManager)
                    context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) {
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel channel = new NotificationChannel(NOTIF_CHANNEL_ID,
                        "עדכוני MeowGram", NotificationManager.IMPORTANCE_DEFAULT);
                manager.createNotificationChannel(channel);
            }
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(CHANNEL_URL));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pending = PendingIntent.getActivity(context, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? new Notification.Builder(context, NOTIF_CHANNEL_ID)
                    : new Notification.Builder(context);
            builder.setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("יש גרסה חדשה של MeowGram")
                    .setContentText("גרסת קוד " + latestCode + " מחכה בערוץ. לחץ להורדה")
                    .setContentIntent(pending)
                    .setAutoCancel(true);
            manager.notify(NOTIF_ID, builder.build());
        } catch (Exception ignored) {
        }
    }
}
