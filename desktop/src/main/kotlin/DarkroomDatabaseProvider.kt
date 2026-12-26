package com.lx3.mfilm.platform

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.lx3.mfilm.db.DarkroomDatabase
import java.io.File
import java.util.Properties

/**
 * Process-wide SQLDelight database provider for Windows Desktop (SQLite JDBC).
 * Shares the exact same `darkroom.sq` schema as Android with WAL + foreign keys enabled.
 */
object DarkroomDatabaseProvider {
    @Volatile
    private var instance: DarkroomDatabase? = null

    fun get(context: Context): DarkroomDatabase {
        instance?.let { return it }
        return synchronized(this) {
            instance?.let { return@synchronized it }
            val dbFile = File(context.filesDir, "ccd_film_darkroom.db")
            dbFile.parentFile?.mkdirs()
            val props = Properties().apply {
                setProperty("foreign_keys", "true")
                setProperty("journal_mode", "WAL")
                setProperty("busy_timeout", "5000")
            }
            val driver = JdbcSqliteDriver(
                url = "jdbc:sqlite:${dbFile.absolutePath}",
                properties = props
            )
            val version = driver.executeQuery(
                identifier = null,
                sql = "PRAGMA user_version;",
                mapper = { cursor ->
                    app.cash.sqldelight.db.QueryResult.Value(
                        if (cursor.next().value) (cursor.getLong(0) ?: 0L) else 0L
                    )
                },
                parameters = 0
            ).value
            if (version == 0L) {
                runCatching { DarkroomDatabase.Schema.create(driver) }
                driver.execute(null, "PRAGMA user_version = ${DarkroomDatabase.Schema.version};", 0)
            } else if (version < DarkroomDatabase.Schema.version) {
                DarkroomDatabase.Schema.migrate(driver, version, DarkroomDatabase.Schema.version)
                driver.execute(null, "PRAGMA user_version = ${DarkroomDatabase.Schema.version};", 0)
            }
            DarkroomDatabase(driver).also { instance = it }
        }
    }
}
