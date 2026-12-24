package com.voltguard.app.data.db;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;
import java.util.List;

@Dao
public interface ChargerProfileDao {
    @Insert
    long insert(ChargerProfileEntity profile);

    @Update
    void update(ChargerProfileEntity profile);

    @Query("SELECT * FROM charger_profiles ORDER BY lastTestedMs DESC")
    LiveData<List<ChargerProfileEntity>> observeAll();

    @Query("SELECT * FROM charger_profiles WHERE id = :id LIMIT 1")
    ChargerProfileEntity getByIdSync(long id);

    @Query("SELECT MAX(avgMeasuredWatts) FROM charger_profiles")
    Float getMaxAvgWattsSync();

    @Query("DELETE FROM charger_profiles WHERE id = :id")
    void deleteByIdSync(long id);

    @Query("DELETE FROM charger_profiles")
    void deleteAllSync();
}
