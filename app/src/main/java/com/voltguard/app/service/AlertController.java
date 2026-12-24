package com.voltguard.app.service;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import androidx.core.app.NotificationCompat;
import com.voltguard.app.R;
import com.voltguard.app.data.PrefsStore;
import com.voltguard.app.physics.ThermalSlopeDetector;
import com.voltguard.app.ui.MainActivity;
import java.util.Locale;

/**
 * Manages one-shot 80% unplug alarms and critical thermal slope alerts with
 * hysteresis reset, snooze action, and independent sound/vibration preferences.
 */
public final class AlertController {
    public static final String CHANNEL_UNPLUG_ID = "vg_alerts_unplug";
    public static final String CHANNEL_THERMAL_ID = "vg_alerts_thermal";
    public static final int NOTIF_UNPLUG_ID = 2001;
    public static final int NOTIF_THERMAL_ID = 2002;

    private final Context appContext;
    private final PrefsStore prefsStore;
    private final NotificationManager notificationManager;

    private boolean unplugFiredForCharge = false;

    public AlertController(Context context, PrefsStore prefsStore) {
        this.appContext = context.getApplicationContext();
        this.prefsStore = prefsStore;
        this.notificationManager =
                (NotificationManager) this.appContext.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    /**
     * Checks whether the charging battery reached the user's unplug target SoC.
     * Fires once per charge cycle and resets on unplug or 3% drop hysteresis.
     */
    public void checkUnplugTarget(int socPct, boolean charging, boolean pluggedIn) {
        int target = prefsStore.getUnplugTargetSoc();
        if (!pluggedIn || socPct <= target - 3) {
            unplugFiredForCharge = false;
            return;
        }
        if (!prefsStore.isUnplugAlarmEnabled() || !charging || unplugFiredForCharge) {
            return;
        }
        if (socPct >= target) {
            unplugFiredForCharge = true;
            fireUnplugNotification(socPct, target);
            triggerFeedback(false);
        }
    }

    /**
     * Fires a high-priority thermal alert once per ThermalSlopeDetector cooldown window.
     */
    public void checkThermal(ThermalSlopeDetector.Reading reading) {
        if (!prefsStore.isThermalAlarmEnabled() || reading == null || !reading.criticalAlertDue) {
            return;
        }
        fireThermalNotification(reading.tempC, Math.max(reading.slope60sCPerMin, reading.slope180sCPerMin));
        triggerFeedback(true);
    }

    public void cancelThermalNotification() {
        if (notificationManager != null) {
            notificationManager.cancel(NOTIF_THERMAL_ID);
        }
    }

    private void fireUnplugNotification(int socPct, int target) {
        if (notificationManager == null) {
            return;
        }
        Intent openApp = new Intent(appContext, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                appContext, 10, openApp, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(appContext, CHANNEL_UNPLUG_ID)
                .setSmallIcon(R.drawable.ic_tab_scope)
                .setContentTitle(String.format(Locale.US, "Reached %d%% charge target", target))
                .setContentText(String.format(
                        Locale.US, "Battery is at %d%%. Unplug now to reduce long-term wear.", socPct))
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pi);

        notificationManager.notify(NOTIF_UNPLUG_ID, builder.build());
    }

    private void fireThermalNotification(float tempC, float slopeCPerMin) {
        if (notificationManager == null) {
            return;
        }
        Intent openApp = new Intent(appContext, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                appContext, 11, openApp, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent snoozeIntent = new Intent(appContext, ChargingMonitorService.class)
                .setAction(ChargingMonitorService.ACTION_SNOOZE_THERMAL);
        PendingIntent snoozePi = PendingIntent.getService(
                appContext, 12, snoozeIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(appContext, CHANNEL_THERMAL_ID)
                .setSmallIcon(R.drawable.ic_tab_scope)
                .setContentTitle(String.format(Locale.US, "High charging heat (%.1f °C)", tempC))
                .setContentText(String.format(
                        Locale.US, "Heating rate %+.2f °C/min. Check cable fit and let phone cool.", slopeCPerMin))
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(contentPi)
                .addAction(0, appContext.getString(R.string.alert_snooze_5m), snoozePi);

        notificationManager.notify(NOTIF_THERMAL_ID, builder.build());
    }

    private void triggerFeedback(boolean urgentPattern) {
        // Honor user sound & vibrate switches; channel importance handles DND calmly.
        if (prefsStore.isAlarmSoundEnabled()) {
            try {
                Uri sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
                if (sound != null) {
                    Ringtone ringtone = RingtoneManager.getRingtone(appContext, sound);
                    if (ringtone != null) {
                        ringtone.play();
                    }
                }
            } catch (Throwable ignored) {
                // Ignore audio playback issues on restricted profiles.
            }
        }
        if (prefsStore.isAlarmVibrateEnabled()) {
            try {
                Vibrator vibrator = getVibrator();
                if (vibrator != null && vibrator.hasVibrator()) {
                    long[] pattern = urgentPattern
                            ? new long[]{0, 220, 120, 220, 120, 320}
                            : new long[]{0, 180, 100, 180};
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1));
                }
            } catch (Throwable ignored) {
                // Safe fallback when vibrator unavailable.
            }
        }
    }

    @SuppressWarnings("deprecation")
    private Vibrator getVibrator() {
        if (Build.VERSION.SDK_INT >= 31) {
            VibratorManager vm = (VibratorManager) appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            return vm != null ? vm.getDefaultVibrator() : null;
        }
        return (Vibrator) appContext.getSystemService(Context.VIBRATOR_SERVICE);
    }
}
