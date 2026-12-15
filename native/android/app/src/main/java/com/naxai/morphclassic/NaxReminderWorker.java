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
import org.json.JSONObject;

public class NaxReminderWorker extends Worker {
    private static final String CHANNEL_ID = "nax_reminders";
    public NaxReminderWorker(Context context, WorkerParameters parameters) { super(context, parameters); }
    @Override public Result doWork() {
        Context context = getApplicationContext();
        String reminderId = getInputData().getString("reminderId");
        if (reminderId == null || !reminderId.matches("[A-Za-z0-9._-]{8,100}")) return Result.failure();
        final String title;
        final String body;
        try {
            NaxMemoryDatabase database = new NaxMemoryDatabase(context);
            String encryptedRecord = database.readReminderRecord(reminderId);
            if (encryptedRecord == null) return Result.failure();
            JSONObject record = new JSONObject(encryptedRecord);
            title = record.optString("title", "NAX reminder");
            body = record.optString("body", "Your scheduled reminder is due.");
        } catch (Exception error) { return Result.failure(); }
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return Result.failure();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "NAX reminders", NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("Reminders and scheduled tasks created by you in NAX AI.");
            manager.createNotificationChannel(channel);
        }
        Intent launch = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        PendingIntent contentIntent = null;
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            contentIntent = PendingIntent.getActivity(context, reminderId.hashCode(), launch, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        }
        NotificationCompat.Builder notification = new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(body)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_DEFAULT);
        if (contentIntent != null) notification.setContentIntent(contentIntent);
        manager.notify(reminderId.hashCode(), notification.build());
        return Result.success();
    }
}
