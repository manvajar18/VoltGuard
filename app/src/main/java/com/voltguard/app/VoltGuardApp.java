package com.voltguard.app;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import com.voltguard.app.data.BatteryRepository;
import com.voltguard.app.data.PrefsStore;
import com.voltguard.app.service.AlertController;
import com.voltguard.app.service.ChargingMonitorService;
import com.voltguard.app.service.MaintenanceWorker;
import java.util.concurrent.TimeUnit;

/**
 * VoltGuard Application entry point initializing Room repository,
 * silent live-monitoring notification channel, and daily retention worker.
 */
public final class VoltGuardApp extends Application {
    private BatteryRepository repository;

    public static BatteryRepository getRepository(Context context) {
        return ((VoltGuardApp) context.getApplicationContext()).repository;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        PrefsStore prefsStore = new PrefsStore(this);
        repository = new BatteryRepository(this, prefsStore);
        repository.closeStaleActiveSessionsAsync();

        createNotificationChannels();
        scheduleDailyRetentionWork();
    }

    private void createNotificationChannels() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        NotificationChannel liveChannel = new NotificationChannel(
                ChargingMonitorService.CHANNEL_LIVE_ID,
                getString(R.string.notif_channel_live_name),
                NotificationManager.IMPORTANCE_LOW);
        liveChannel.setDescription(getString(R.string.notif_channel_live_desc));
        liveChannel.setShowBadge(false);
        liveChannel.setSound(null, null);
        liveChannel.enableVibration(false);
        nm.createNotificationChannel(liveChannel);

        // Alert channels silence OS auto-chime so AlertController toggles stay single-source.
        NotificationChannel unplugChannel = new NotificationChannel(
                AlertController.CHANNEL_UNPLUG_ID,
                getString(R.string.notif_channel_unplug_name),
                NotificationManager.IMPORTANCE_HIGH);
        unplugChannel.setDescription(getString(R.string.notif_channel_unplug_desc));
        unplugChannel.setSound(null, null);
        unplugChannel.enableVibration(false);
        nm.createNotificationChannel(unplugChannel);

        NotificationChannel thermalChannel = new NotificationChannel(
                AlertController.CHANNEL_THERMAL_ID,
                getString(R.string.notif_channel_thermal_name),
                NotificationManager.IMPORTANCE_HIGH);
        thermalChannel.setDescription(getString(R.string.notif_channel_thermal_desc));
        thermalChannel.setSound(null, null);
        thermalChannel.enableVibration(false);
        nm.createNotificationChannel(thermalChannel);
    }

    private void scheduleDailyRetentionWork() {
        Constraints constraints = new Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build();
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                MaintenanceWorker.class, 24L, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build();
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                MaintenanceWorker.UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request);
    }
}
