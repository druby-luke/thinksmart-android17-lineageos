/*
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.tsvsettings;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.os.PowerManager;

/** Keeps the process running and the device awake during an update: Android stops an app that is not on the screen after a while. */
public class UpdateKeeper extends Service {
    private static final int NOTIFICATION = 2;

    private static UpdateKeeper sKeeper;
    private PowerManager.WakeLock mAwake;

    /** On the main thread, as is stop(). */
    static void start(Context context) {
        context.startForegroundService(new Intent(context, UpdateKeeper.class));
    }

    /** A keeper that Android has not made yet sees in onStartCommand() that there is nothing left to do. */
    static void stop() {
        if (sKeeper != null) sKeeper.stopSelf();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        mAwake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TsvSettings:update");
        mAwake.acquire();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(NOTIFICATION, new Notification.Builder(this, UpdateActivity.channel(this))
                .setSmallIcon(R.drawable.ic_update)
                .setContentTitle(getString(R.string.update_title))
                .setContentText(getString(R.string.update_keeper))
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, UpdateActivity.class),
                        PendingIntent.FLAG_IMMUTABLE))
                .setOngoing(true)
                .build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED);
        // Only from here on may it be stopped: Android ends an app that does not get to startForeground().
        sKeeper = this;
        if (!UpdateActivity.installing()) stopSelf();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        sKeeper = null;
        mAwake.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
