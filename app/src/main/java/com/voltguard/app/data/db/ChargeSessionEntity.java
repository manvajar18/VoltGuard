package com.voltguard.app.data.db;

import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Summary record for one charging session (kept indefinitely; ~100 bytes per session).
 */
@Entity(
        tableName = "charge_sessions",
        foreignKeys = @ForeignKey(
                entity = ChargerProfileEntity.class,
                parentColumns = "id",
                childColumns = "chargerProfileId",
                onDelete = ForeignKey.SET_NULL),
        indices = {
                @Index("chargerProfileId"),
                @Index("startTimeMs")
        })
public final class ChargeSessionEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;

    @Nullable
    public Long chargerProfileId;

    public long startTimeMs;
    public long endTimeMs;
    public int startSoc;
    public int endSoc;
    public long startChargeCounterUah;
    public long endChargeCounterUah;
    public float integratedMah;
    public float estimatedFullMah;
    public float peakWatts;
    public float avgWatts;
    public float maxTempC;
    public float maxTempSlopeCPerMin;
    public int gapCount;
    /** 0 = LOW, 1 = MEDIUM, 2 = HIGH */
    public int confidenceScore;
    public boolean isDualCell;
    public boolean eligibleForHealth;
    public boolean active;
}
