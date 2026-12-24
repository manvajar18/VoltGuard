package com.voltguard.app.data.db;

import android.content.Context;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

/**
 * Local-only Room SQLite database (zero cloud sync, schema exported to app/schemas/).
 */
@Database(
        entities = {
                ChargerProfileEntity.class,
                ChargeSessionEntity.class,
                TelemetrySampleEntity.class
        },
        version = 1,
        exportSchema = true)
public abstract class VoltGuardDatabase extends RoomDatabase {
    private static final String DB_NAME = "voltguard.db";
    private static volatile VoltGuardDatabase instance;

    public abstract ChargerProfileDao chargerProfileDao();
    public abstract ChargeSessionDao chargeSessionDao();
    public abstract TelemetrySampleDao telemetrySampleDao();

    public static VoltGuardDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (VoltGuardDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    VoltGuardDatabase.class,
                                    DB_NAME)
                            .build();
                }
            }
        }
        return instance;
    }
}
