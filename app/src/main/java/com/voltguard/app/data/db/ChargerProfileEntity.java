package com.voltguard.app.data.db;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Saved charger/cable profile with measured baseline metrics and fitted CC->CV curve params.
 * Populated and scored in Phases 6 and 7; schema created now for stable v1 DB migrations.
 */
@Entity(tableName = "charger_profiles")
public final class ChargerProfileEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;

    public String name;
    public int ratedWatts;
    public float avgMeasuredWatts;
    public float peakWatts;
    public float avgVoltageMv;
    public float voltageSagMv;
    public float avgTempSlopeCPerMin;
    public float fittedKneeSoc;
    public float fittedDecayK;
    public int sessionCount;
    public String verdict;
    public long lastTestedMs;
}
