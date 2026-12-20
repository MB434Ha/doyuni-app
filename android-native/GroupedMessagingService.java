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
 * الضغط على الإشعار يمرّر بياناته (lid, person, ...) لإضافة Capacitor فيفتح التطبيق الحركة نفسها.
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
            show(title, body, d.get("tag"), d, remoteMessage.getMessageId());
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

    private void show(String title, String body, String tag, Map<String, String> data, String messageId) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "إشعارات دفتر الديون", NotificationManager.IMPORTANCE_HIGH);
            nm.createNotificationChannel(ch);
        }

        int id = (tag != null && !tag.isEmpty())
                ? tag.hashCode()
                : (int) (System.currentTimeMillis() & 0x7fffffff);
        if (id == SUMMARY_ID) id = SUMMARY_ID + 2;

        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);

        // الإشعار الفرعي: يحمل بيانات الحركة (نفس شكل رسائل FCM الجاهزة التي تفهمها إضافة Capacitor)
        Intent openItem = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (openItem == null) return;
        openItem.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        for (Map.Entry<String, String> e : data.entrySet()) openItem.putExtra(e.getKey(), e.getValue());
        openItem.putExtra("google.message_id", messageId != null ? messageId : String.valueOf(System.nanoTime()));
        PendingIntent piItem = PendingIntent.getActivity(this, id, openItem, piFlags);

        // الملخّص: يفتح التطبيق فقط
        Intent openApp = getPackageManager().getLaunchIntentForPackage(getPackageName());
        openApp.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent piApp = PendingIntent.getActivity(this, SUMMARY_ID, openApp, piFlags);

        int icon = getResources().getIdentifier("ic_stat_debt", "drawable", getPackageName());
        if (icon == 0) icon = getApplicationInfo().icon;

        NotificationCompat.Builder child = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(icon)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(piItem)
                .setGroup(GROUP_KEY)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis());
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
                .setContentIntent(piApp)
                .setGroup(GROUP_KEY)
                .setGroupSummary(true)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN);
        nm.notify(SUMMARY_ID, summary.build());
    }
}
