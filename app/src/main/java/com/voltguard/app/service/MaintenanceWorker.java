package com.voltguard.app.service;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import com.voltguard.app.VoltGuardApp;
import com.voltguard.app.data.BatteryRepository;
import com.voltguard.app.util.ShareExportHelper;
import java.util.concurrent.TimeUnit;

/**
 * Daily background cleanup keeping raw 1 Hz telemetry samples within 30 days
 * while preserving charge_sessions and charger_profiles summaries indefinitely.
 */
public final class MaintenanceWorker extends Worker {
    public static final String UNIQUE_WORK_NAME = "vg_daily_retention_prune";

    public MaintenanceWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        BatteryRepository repo = VoltGuardApp.getRepository(getApplicationContext());
        repo.pruneOldSamplesSync(BatteryRepository.DEFAULT_RETENTION_DAYS);
        ShareExportHelper.pruneOldExports(getApplicationContext(), TimeUnit.HOURS.toMillis(24));
        return Result.success();
    }
}
