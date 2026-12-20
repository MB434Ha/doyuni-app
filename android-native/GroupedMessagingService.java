package com.doyunigaza.debts;

import android.app.ActivityManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.service.notification.StatusBarNotification;

import androidx.core.app.NotificationCompat;

import com.capacitorjs.plugins.pushnotifications.MessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.List;
import java.util.Map;

/**
 * يعرض إشعارات التطبيق مجمّعة تحت اسم التطبيق (إشعار ملخّص + إشعارات فرعية).
 * يعمل مع رسائل البيانات فقط (بدون كتلة notification) عندما يكون التطبيق في الخلفية.
 */
public class GroupedMessagingService extends MessagingService {

    private static final String CHANNEL_ID = "debt-updates";
    private static final String GROUP_KEY = "com.doyunigaza.debts.UPDATES";
    private static final int SUMMARY_ID = 1;

    @Override
    public void onMessageReceived(RemoteMessage remoteMessage) {
        // تمرير الرسالة لإضافة Capacitor (ليظهر التنبيه داخل التطبيق وهو مفتوح)
        super.onMessageReceived(remoteMessage);
        try {
            // إن وُجدت كتلة notification فالنظام يعرضها بنفسه في الخلفية
            if (remoteMessage.getNotification() != null) return;
            if (isForeground()) return;

            Map<String, String> d = remoteMessage.getData();
            String title = d.get("title");
            String body = d.get("body");
            if (body == null || body.isEmpty()) return;
            if (title == null || title.isEmpty()) title = "دفتر الديون";
            show(title, body, d.get("tag"));
        } catch (Exception ignored) {
            // لا نكسر الخدمة بسبب خطأ في العرض
        }
    }

    private boolean isForeground() {
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return false;
        List<ActivityManager.RunningAppProcessInfo> list = am.getRunningAppProcesses();
        if (list == null) return false;
        for (ActivityManager.RunningAppProcessInfo p : list) {
            if (getPackageName().equals(p.processName)) {
                return p.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
            }
        }
        return false;
    }

    private void show(String title, String body, String tag) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "إشعارات دفتر الديون", NotificationManager.IMPORTANCE_HIGH);
            nm.createNotificationChannel(ch);
        }

        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (open != null) open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, piFlags);

        int icon = getResources().getIdentifier("ic_stat_debt", "drawable", getPackageName());
        if (icon == 0) icon = getApplicationInfo().icon;

        NotificationCompat.Builder child = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(icon)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setGroup(GROUP_KEY)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis());

        int id = (tag != null && !tag.isEmpty())
                ? tag.hashCode()
                : (int) (System.currentTimeMillis() & 0x7fffffff);
        if (id == SUMMARY_ID) id = SUMMARY_ID + 2;
        nm.notify(id, child.build());

        // عدد الإشعارات الفرعية الظاهرة حالياً
        int count = 0;
        if (Build.VERSION.SDK_INT >= 23) {
            for (StatusBarNotification sbn : nm.getActiveNotifications()) {
                if (sbn.getId() != SUMMARY_ID && GROUP_KEY.equals(sbn.getNotification().getGroup())) count++;
            }
        }
        if (count < 1) count = 1;

        NotificationCompat.Builder summary = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(icon)
                .setContentTitle("دفتر الديون")
                .setContentText(count == 1 ? "تحديث جديد" : count + " تحديثات جديدة")
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setGroup(GROUP_KEY)
                .setGroupSummary(true)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN);
        nm.notify(SUMMARY_ID, summary.build());
    }
}
