package com.projectdown.stack.core

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.documentfile.provider.DocumentFile
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File

private val Context.downDataStore: DataStore<Preferences> by preferencesDataStore(name = "down_stack_prefs")

@Entity(tableName = "down_kv_records")
data class DownRecordEntity(
    @PrimaryKey val recordKey: String,
    val namespace: String,
    val payloadJson: String,
    val updatedAtMs: Long
)

@Dao
interface DownRecordDao {
    @Query("SELECT * FROM down_kv_records WHERE namespace = :namespace ORDER BY updatedAtMs DESC")
    fun observeNamespace(namespace: String): Flow<List<DownRecordEntity>>

    @Query("SELECT * FROM down_kv_records WHERE recordKey = :key LIMIT 1")
    suspend fun getByKey(key: String): DownRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownRecordEntity)

    @Query("DELETE FROM down_kv_records WHERE recordKey = :key")
    suspend fun deleteByKey(key: String)
}

@Database(entities = [DownRecordEntity::class], version = 1, exportSchema = false)
abstract class DownDatabase : RoomDatabase() {
    abstract fun recordDao(): DownRecordDao
}

/**
 * Unified storage layer combining:
 * - Jetpack DataStore (async key-value config)
 * - Room SQLite database (structured records)
 * - Scoped file/DocumentFile access (Android 11+ Scoped Storage compliant)
 */
class DownStorage(private val context: Context) {

    val database: DownDatabase by lazy {
        Room.databaseBuilder(
            context.applicationContext,
            DownDatabase::class.java,
            "down_stack.db"
        ).build()
    }

    suspend fun putPref(key: String, value: String) {
        val prefKey = stringPreferencesKey(key)
        context.downDataStore.edit { prefs -> prefs[prefKey] = value }
    }

    suspend fun getPref(key: String): String? {
        val prefKey = stringPreferencesKey(key)
        return context.downDataStore.data.map { it[prefKey] }.first()
    }

    fun getAppScopedDir(namespace: String): File {
        val dir = File(context.filesDir, "down_apps/$namespace")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun openDocumentTree(treeUri: Uri): DocumentFile? =
        DocumentFile.fromTreeUri(context, treeUri)
}
