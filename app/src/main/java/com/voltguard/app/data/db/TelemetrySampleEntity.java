package com.voltguard.app.data.db;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Raw 1 Hz calibrated telemetry sample linked to a charging session.
 * Auto-pruned after 30 days by MaintenanceWorker to keep storage well under 5 MB.
 */
@Entity(
        tableName = "telemetry_samples",
        foreignKeys = @ForeignKey(
                entity = ChargeSessionEntity.class,
                parentColumns = "id",
                childColumns = "sessionId",
                onDelete = ForeignKey.CASCADE),
        indices = {
                @Index(value = {"sessionId", "elapsedMs"}),
                @Index("recordedWallMs")
        })
public final class TelemetrySampleEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;

    public long sessionId;
    public long recordedWallMs;
    public long elapsedMs;
    public int socPct;
    public float currentMa;
    public int voltageMv;
    public float powerW;
    public int tempTenthsC;
    public float tempSlopeCPerMin;
    public int status;
    public int pluggedType;
}
