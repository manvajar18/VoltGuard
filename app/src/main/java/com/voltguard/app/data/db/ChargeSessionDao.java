package com.voltguard.app.data.db;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;
import java.util.List;

@Dao
public interface ChargeSessionDao {
    @Insert
    long insertSync(ChargeSessionEntity session);

    @Update
    void updateSync(ChargeSessionEntity session);

    @Query("SELECT * FROM charge_sessions ORDER BY startTimeMs DESC LIMIT :limit")
    LiveData<List<ChargeSessionEntity>> observeRecent(int limit);

    @Query("SELECT * FROM charge_sessions WHERE eligibleForHealth = 1 AND estimatedFullMah > 200 ORDER BY startTimeMs ASC")
    LiveData<List<ChargeSessionEntity>> observeEligibleForHealth();

    @Query("SELECT * FROM charge_sessions WHERE id = :id LIMIT 1")
    ChargeSessionEntity getByIdSync(long id);

    @Query("UPDATE charge_sessions SET active = 0 WHERE active = 1")
    void closeStaleActiveSessionsSync();

    @Query("SELECT COUNT(*) FROM charge_sessions")
    int countSync();

    @Query("DELETE FROM charge_sessions WHERE id = :id")
    void deleteByIdSync(long id);

    @Query("DELETE FROM charge_sessions")
    void deleteAllSync();
}
