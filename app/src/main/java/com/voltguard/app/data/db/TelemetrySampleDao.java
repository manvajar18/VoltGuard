package com.voltguard.app.data.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import java.util.List;

@Dao
public interface TelemetrySampleDao {
    @Insert
    void insertAllSync(List<TelemetrySampleEntity> samples);

    @Query("SELECT * FROM telemetry_samples WHERE sessionId = :sessionId ORDER BY elapsedMs ASC")
    List<TelemetrySampleEntity> getForSessionSync(long sessionId);

    @Query("SELECT COUNT(*) FROM telemetry_samples WHERE sessionId = :sessionId")
    int countForSessionSync(long sessionId);

    @Query("DELETE FROM telemetry_samples WHERE recordedWallMs < :cutoffWallMs")
    int deleteOlderThanSync(long cutoffWallMs);

    @Query("SELECT COUNT(*) FROM telemetry_samples")
    int countAllSync();

    @Query("DELETE FROM telemetry_samples")
    void deleteAllSync();
}
