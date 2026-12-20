package com.diego.bandnav;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        TripStore.Trip trip = new TripStore(context).load();
        if (!trip.active || trip.expired(System.currentTimeMillis())) return;
        try {
            Intent service = new Intent(context, NavService.class);
            service.setAction(NavService.ACTION_RESUME);
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(service);
            else context.startService(service);
        } catch (Exception error) {
            remind(context, trip.destination);
        }
    }

    static void remind(Context context, String destination) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    "bici-resume", "Resume route", NotificationManager.IMPORTANCE_HIGH);
            manager.createNotificationChannel(channel);
        }
        Intent open = new Intent(context, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(
                context, 4, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, "bici-resume")
                : new Notification.Builder(context);
        builder.setContentTitle("Route waiting")
                .setContentText("Open Ruta to continue to " + destination)
                .setSmallIcon(android.R.drawable.ic_menu_directions)
                .setContentIntent(content)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_NAVIGATION);
        manager.notify(44, builder.build());
    }
}
