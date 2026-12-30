package me.rerere.rikkahub.data.db

import android.content.Context
import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory
import io.requery.android.database.sqlite.SQLiteCustomExtension
import io.requery.android.database.sqlite.SQLiteDatabaseConfiguration

/** Use the same SQLite extensions for the live database and backup validation. */
internal object SQLiteConfiguration {
    const val DATABASE_NAME = "rikka_hub"

    fun configure(context: Context, configuration: SQLiteDatabaseConfiguration): SQLiteDatabaseConfiguration {
        configuration.customExtensions.add(
            SQLiteCustomExtension(context.applicationInfo.nativeLibraryDir + "/libsimple", null)
        )
        return configuration
    }

    fun openHelperFactory(context: Context): SupportSQLiteOpenHelper.Factory {
        val requery = RequerySQLiteOpenHelperFactory(
            listOf(RequerySQLiteOpenHelperFactory.ConfigurationOptions { configure(context, it) })
        )
        return object : SupportSQLiteOpenHelper.Factory {
            override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
                requery.create(
                    SupportSQLiteOpenHelper.Configuration(
                        context = configuration.context,
                        name = configuration.name,
                        callback = KeepFilesOnCorruptionCallback(configuration.callback),
                        useNoBackupDirectory = configuration.useNoBackupDirectory,
                        allowDataLossOnRecovery = false,
                    )
                )
        }
    }
}

internal class KeepFilesOnCorruptionCallback(
    private val delegate: SupportSQLiteOpenHelper.Callback,
) : SupportSQLiteOpenHelper.Callback(delegate.version) {
    override fun onConfigure(db: SupportSQLiteDatabase) = delegate.onConfigure(db)
    override fun onCreate(db: SupportSQLiteDatabase) = delegate.onCreate(db)
    override fun onOpen(db: SupportSQLiteDatabase) = delegate.onOpen(db)

    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
        delegate.onUpgrade(db, oldVersion, newVersion)

    override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
        delegate.onDowngrade(db, oldVersion, newVersion)

    override fun onCorruption(db: SupportSQLiteDatabase) {
        // AndroidX 默认回调会删除主库和副文件；即使只有 FTS 损坏也要保留原始数据。
        Log.e("SQLiteConfiguration", "SQLite reported corruption; preserving database files")
    }
}
