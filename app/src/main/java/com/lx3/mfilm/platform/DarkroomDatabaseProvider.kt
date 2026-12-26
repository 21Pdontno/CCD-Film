package com.lx3.mfilm.platform

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.lx3.mfilm.db.DarkroomDatabase

/**
 * Process-wide SQLDelight database provider for Android.
 * Enables foreign key constraints so session/message/commit cascades are atomic.
 */
object DarkroomDatabaseProvider {
    @Volatile
    private var instance: DarkroomDatabase? = null

    fun get(context: Context): DarkroomDatabase {
        instance?.let { return it }
        return synchronized(this) {
            instance?.let { return@synchronized it }
            val appCtx = context.applicationContext ?: context
            val driver = AndroidSqliteDriver(
                schema = DarkroomDatabase.Schema,
                context = appCtx,
                name = "ccd_film_darkroom.db",
                callback = object : AndroidSqliteDriver.Callback(DarkroomDatabase.Schema) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        super.onConfigure(db)
                        db.setForeignKeyConstraintsEnabled(true)
                        db.enableWriteAheadLogging()
                    }
                }
            )
            DarkroomDatabase(driver).also { instance = it }
        }
    }
}
