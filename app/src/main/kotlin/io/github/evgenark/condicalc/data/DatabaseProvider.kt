package io.github.evgenark.condicalc.data

import android.content.Context
import androidx.room.Room
import io.github.evgenark.condicalc.data.db.AppDatabase
import io.github.evgenark.condicalc.data.db.MIGRATION_1_2
import io.github.evgenark.condicalc.data.db.MIGRATION_2_3
import io.github.evgenark.condicalc.data.db.MIGRATION_3_4
import io.github.evgenark.condicalc.data.db.MIGRATION_4_5
import io.github.evgenark.condicalc.data.db.MIGRATION_5_6
import io.github.evgenark.condicalc.data.db.MIGRATION_6_7
import io.github.evgenark.condicalc.data.db.MIGRATION_7_8

object DatabaseProvider {
    private var _db: AppDatabase? = null

    fun get(context: Context): AppDatabase {
        if (_db == null) {
            _db = Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "condi_calc.db"
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8
                )
                .build()
        }
        return _db!!
    }
}
