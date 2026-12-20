package com.diego.bandnav;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Lets adb drive the service without opening the app on top of another one.
 * Protected by android.permission.DUMP in the manifest, which only the shell holds.
 */
public class DebugReceiver extends BroadcastReceiver {
    static final String ACTION = "com.diego.bandnav.DEBUG";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction())) return;
        String command = intent.getStringExtra("command");
        Intent service = new Intent(context, NavService.class);
        if ("start".equals(command)) service.setAction(NavService.ACTION_START);
        else if ("simulate".equals(command)) service.setAction(NavService.ACTION_SIMULATE);
        else if ("stop".equals(command)) service.setAction(NavService.ACTION_STOP);
        else if ("resume".equals(command)) service.setAction(NavService.ACTION_RESUME);
        else return;
        if (intent.getExtras() != null) service.putExtras(intent.getExtras());
        // am treats a negative number as an option, so coordinates may come as text ("--es lon -0.23").
        for (String key : new String[] { "lat", "lon", NavService.EXTRA_FACTOR }) {
            String text = intent.getStringExtra(key);
            if (text != null) {
                try {
                    service.putExtra(key, Double.parseDouble(text.trim()));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        android.util.Log.i("RutaNav", "debug " + command);
        context.startForegroundService(service);
    }
}
