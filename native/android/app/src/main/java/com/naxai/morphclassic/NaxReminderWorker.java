package com.naxai.morphclassic;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

public class NaxReminderWorker extends Worker {
    private static final String CHANNEL_ID = "nax_reminders";

    public NaxReminderWorker(Context context, WorkerParameters parameters) {
        super(context, parameters);
    }

    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        String title = getInputData().getString("title");
        String body = getInputData().getString("body");
        title = title == null || title.trim().isEmpty() ? "NAX reminder" : title;
        body = body == null || body.trim().isEmpty() ? "Your scheduled reminder is due." : body;

        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return Result.failure();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "NAX reminders", NotificationManager.IMPORTANCE_DEFAULT
            );
            channel.setDescription("Reminders and scheduled tasks created by you in NAX AI.");
            manager.createNotificationChannel(channel);
        }

        Intent launch = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        PendingIntent contentIntent = null;
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            contentIntent = PendingIntent.getActivity(
                context, getId().hashCode(), launch,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
        }

        NotificationCompat.Builder notification = new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT);
        if (contentIntent != null) notification.setContentIntent(contentIntent);

        int notificationId = Math.abs(getId().hashCode());
        manager.notify(notificationId, notification.build());
        return Result.success();
    }
}
