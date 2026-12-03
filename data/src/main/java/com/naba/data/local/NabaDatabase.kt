package com.naba.data.local

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface NabaDao {
  @Query("SELECT * FROM analyzed_reports ORDER BY analyzedAt DESC")
  fun observeAnalyzedReports(): Flow<List<AnalyzedReportEntity>>

  @Query("SELECT * FROM analyzed_reports WHERE packageName = :pkg LIMIT 1")
  suspend fun getReportByPackage(pkg: String): AnalyzedReportEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertReport(entity: AnalyzedReportEntity)

  @Query("SELECT * FROM patch_definitions ORDER BY id ASC")
  fun observePatches(): Flow<List<PatchDefinitionEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPatches(items: List<PatchDefinitionEntity>)

  @Query("UPDATE patch_definitions SET isEnabled = :enabled WHERE id = :patchId")
  suspend fun updatePatchEnabled(patchId: String, enabled: Boolean)

  @Query("UPDATE patch_definitions SET isDownloaded = :downloaded WHERE packId = :packId")
  suspend fun updatePatchesDownloadedForPack(packId: String, downloaded: Boolean)

  @Query("SELECT * FROM patch_packs ORDER BY id ASC")
  fun observePatchPacks(): Flow<List<PatchPackEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPatchPacks(items: List<PatchPackEntity>)

  @Query("UPDATE patch_packs SET isInstalled = :installed WHERE id = :packId")
  suspend fun updatePackInstalled(packId: String, installed: Boolean)

  @Query("SELECT * FROM patch_history ORDER BY timestamp DESC")
  fun observePatchHistory(): Flow<List<PatchHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPatchHistory(item: PatchHistoryEntity)

  @Query("SELECT * FROM backups ORDER BY createdAt DESC")
  fun observeBackups(): Flow<List<BackupEntity>>

  @Query("SELECT * FROM backups WHERE id = :id LIMIT 1")
  suspend fun getBackupById(id: String): BackupEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBackup(backup: BackupEntity)

  @Query("DELETE FROM backups WHERE id = :id")
  suspend fun deleteBackupById(id: String)

  @Query("SELECT * FROM store_apps ORDER BY updatedAt DESC")
  fun observeStoreApps(): Flow<List<StoreAppEntity>>

  @Query("SELECT * FROM store_apps WHERE isDownloaded = 1 ORDER BY updatedAt DESC")
  fun observeDownloadedStoreApps(): Flow<List<StoreAppEntity>>

  @Query("SELECT * FROM store_apps WHERE hasUpdateAvailable = 1 ORDER BY updatedAt DESC")
  fun observeUpdateStoreApps(): Flow<List<StoreAppEntity>>

  @Query("SELECT * FROM store_apps WHERE id = :id LIMIT 1")
  suspend fun getStoreAppById(id: String): StoreAppEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertStoreApps(items: List<StoreAppEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertStoreApp(item: StoreAppEntity)

  @Query("DELETE FROM store_apps WHERE id = :id")
  suspend fun deleteStoreApp(id: String)

  @Query("SELECT * FROM operation_logs ORDER BY timestamp DESC LIMIT 100")
  fun observeOperations(): Flow<List<OperationLogEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertOperation(log: OperationLogEntity)

  @Query("SELECT * FROM license_tests ORDER BY timestamp DESC LIMIT 100")
  fun observeLicenseTests(): Flow<List<LicenseTestEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertLicenseTest(item: LicenseTestEntity)

  @Query("SELECT * FROM store_users ORDER BY createdAt ASC")
  fun observeUsers(): Flow<List<StoreUserEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertUser(user: StoreUserEntity)

  @Query("UPDATE store_users SET roleName = :roleName WHERE uid = :uid")
  suspend fun updateUserRole(uid: String, roleName: String)

  @Query("SELECT * FROM exported_apks ORDER BY createdAt DESC")
  fun observeExportedApks(): Flow<List<ExportedApkEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertExportedApk(entity: ExportedApkEntity)
}

@Database(
  entities = [
    AnalyzedReportEntity::class,
    PatchDefinitionEntity::class,
    PatchPackEntity::class,
    PatchHistoryEntity::class,
    BackupEntity::class,
    StoreAppEntity::class,
    OperationLogEntity::class,
    LicenseTestEntity::class,
    StoreUserEntity::class,
    ExportedApkEntity::class
  ],
  version = 1,
  exportSchema = false
)
abstract class NabaDatabase : RoomDatabase() {
  abstract fun dao(): NabaDao

  companion object {
    @Volatile
    private var INSTANCE: NabaDatabase? = null

    fun getInstance(context: Context): NabaDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          NabaDatabase::class.java,
          "naba_patch_engine.db"
        ).fallbackToDestructiveMigration(true).build().also { INSTANCE = it }
      }
    }
  }
}
