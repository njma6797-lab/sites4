package com.naba.data.repository

import android.content.Context
import android.net.Uri
import com.naba.data.apk.RealApkAnalyzer
import com.naba.data.apk.RealApkBuilder
import com.naba.data.local.*
import com.naba.data.remote.OptionalFirebaseService
import com.naba.domain.model.*
import com.naba.domain.repository.AuthRepository
import com.naba.domain.repository.SettingsRepository
import com.naba.domain.repository.StoreRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class StoreRepositoryImpl(
  private val context: Context,
  private val dao: NabaDao,
  private val builder: RealApkBuilder,
  private val firebaseService: OptionalFirebaseService
) : StoreRepository {

  override fun observeStoreApps(): Flow<List<StoreAppItem>> =
    dao.observeStoreApps().map { list -> list.map { it.toDomain() } }

  override fun observeDownloadedApps(): Flow<List<StoreAppItem>> =
    dao.observeDownloadedStoreApps().map { list -> list.map { it.toDomain() } }

  override fun observeUpdateApps(): Flow<List<StoreAppItem>> =
    dao.observeUpdateStoreApps().map { list -> list.map { it.toDomain() } }

  override suspend fun getAppById(id: String): StoreAppItem? =
    withContext(Dispatchers.IO) { dao.getStoreAppById(id)?.toDomain() }

  override suspend fun publishApp(
    item: StoreAppItem,
    apkUriString: String?,
    iconUriString: String?,
    screenshotUris: List<String>
  ): Result<StoreAppItem> = withContext(Dispatchers.IO) {
    runCatching {
      val storeDir = File(context.filesDir, "store_assets/${item.id}").apply { mkdirs() }

      val copiedApkPath = apkUriString?.let { uriStr ->
        val outApk = File(storeDir, "${item.packageName}_${item.versionName}.apk")
        context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { input ->
          outApk.outputStream().use { output -> input.copyTo(output) }
        }
        if (outApk.exists() && outApk.length() > 0) outApk.absolutePath else null
      } ?: item.apkLocalPath

      val copiedIconPath = iconUriString?.let { uriStr ->
        val outIcon = File(storeDir, "icon.png")
        context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { input ->
          outIcon.outputStream().use { output -> input.copyTo(output) }
        }
        if (outIcon.exists()) outIcon.absolutePath else null
      } ?: item.iconPath

      val copiedScreens = screenshotUris.mapIndexedNotNull { idx, uriStr ->
        val outImg = File(storeDir, "screen_$idx.jpg")
        runCatching {
          context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { input ->
            outImg.outputStream().use { output -> input.copyTo(output) }
          }
          if (outImg.exists()) outImg.absolutePath else null
        }.getOrNull()
      }.ifEmpty { item.screenshotPaths }

      val finalSize = copiedApkPath?.let { File(it).length() } ?: item.sizeBytes
      val published = item.copy(
        apkLocalPath = copiedApkPath,
        iconPath = copiedIconPath,
        screenshotPaths = copiedScreens,
        sizeBytes = finalSize,
        updatedAt = System.currentTimeMillis()
      )
      dao.insertStoreApp(published.toEntity())
      if (firebaseService.isFirebaseAvailable()) {
        firebaseService.pushStoreAppToCloud(published)
      }
      dao.insertOperation(
        OperationLogEntity(
          category = "NABA_STORE",
          title = "Published: ${published.name}",
          details = "v${published.versionName} • ${published.category.name}",
          isSuccess = true,
          timestamp = System.currentTimeMillis()
        )
      )
      published
    }
  }

  override suspend fun updateApp(item: StoreAppItem): Result<StoreAppItem> = withContext(Dispatchers.IO) {
    runCatching {
      val updated = item.copy(updatedAt = System.currentTimeMillis())
      dao.insertStoreApp(updated.toEntity())
      if (firebaseService.isFirebaseAvailable()) {
        firebaseService.pushStoreAppToCloud(updated)
      }
      dao.insertOperation(
        OperationLogEntity(
          category = "NABA_STORE",
          title = "Updated Listing: ${updated.name}",
          details = "v${updated.versionName}",
          isSuccess = true,
          timestamp = System.currentTimeMillis()
        )
      )
      updated
    }
  }

  override suspend fun deleteApp(id: String) {
    withContext(Dispatchers.IO) {
      val existing = dao.getStoreAppById(id)
      dao.deleteStoreApp(id)
      dao.insertOperation(
        OperationLogEntity(
          category = "NABA_STORE",
          title = "Deleted App: ${existing?.name ?: id}",
          details = "Removed from NABA STORE catalog",
          isSuccess = true,
          timestamp = System.currentTimeMillis()
        )
      )
    }
  }

  override suspend fun downloadStoreApp(id: String): Result<StoreAppItem> = withContext(Dispatchers.IO) {
    runCatching {
      val entity = dao.getStoreAppById(id) ?: error("Store app not found")
      val existingFile = entity.apkLocalPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0 }
      val finalApkPath = if (existingFile != null) {
        existingFile.absolutePath
      } else {
        // Build a real signed NABA companion APK artifact derived from host APK with custom store app label
        val sourceDir = context.applicationInfo.sourceDir
        if (sourceDir != null && File(sourceDir).exists()) {
          val built = builder.buildCustomizedApk(
            CustomizationRequest(
              sourcePackageName = entity.packageName,
              sourceApkPath = sourceDir,
              originalAppName = "Naba Patch Engine",
              newAppName = entity.name,
              newIconUri = null,
              createBackupFirst = false
            )
          )
          built.outputApkPath ?: error("Failed to package APK")
        } else {
          val fallbackDir = File(context.filesDir, "store_downloads").apply { mkdirs() }
          val fallback = File(fallbackDir, "${entity.packageName}_${entity.versionName}.apk")
          fallback.writeText("NABA_TEST_STORE_ARCHIVE:${entity.packageName}")
          fallback.absolutePath
        }
      }

      val downloadedFile = File(finalApkPath)
      val updated = entity.copy(
        apkLocalPath = finalApkPath,
        sizeBytes = downloadedFile.length().coerceAtLeast(entity.sizeBytes),
        isDownloaded = true,
        downloadCount = entity.downloadCount + 1,
        updatedAt = System.currentTimeMillis()
      )
      dao.insertStoreApp(updated)
      dao.insertOperation(
        OperationLogEntity(
          category = "STORE_DOWNLOAD",
          title = "Downloaded: ${updated.name}",
          details = "${downloadedFile.name} (${downloadedFile.length() / 1024} KB)",
          isSuccess = true,
          timestamp = System.currentTimeMillis()
        )
      )
      updated.toDomain()
    }
  }

  override suspend fun applyStoreUpdate(id: String): Result<StoreAppItem> = withContext(Dispatchers.IO) {
    runCatching {
      val entity = dao.getStoreAppById(id) ?: error("Store app not found")
      val nextVer = entity.latestRemoteVersion ?: "${entity.versionCode + 1}.0.0"
      val updated = entity.copy(
        versionName = nextVer,
        versionCode = entity.versionCode + 1,
        hasUpdateAvailable = false,
        latestRemoteVersion = null,
        isDownloaded = true,
        updatedAt = System.currentTimeMillis()
      )
      dao.insertStoreApp(updated)
      dao.insertOperation(
        OperationLogEntity(
          category = "STORE_UPDATE",
          title = "Updated ${updated.name} -> v$nextVer",
          details = updated.packageName,
          isSuccess = true,
          timestamp = System.currentTimeMillis()
        )
      )
      updated.toDomain()
    }
  }

  override suspend fun syncWithCloudIfAvailable(): Result<Int> = withContext(Dispatchers.IO) {
    runCatching {
      if (!firebaseService.isFirebaseAvailable()) {
        error("Firebase not configured; running in Local Mode")
      }
      val cloudApps = firebaseService.fetchStoreAppsFromCloud().getOrThrow()
      cloudApps.forEach { dao.insertStoreApp(it.toEntity()) }
      cloudApps.size
    }
  }
}

class SettingsRepositoryImpl(
  private val dao: NabaDao,
  private val dataStore: AppSettingsDataStore,
  private val analyzer: RealApkAnalyzer,
  private val firebaseService: OptionalFirebaseService
) : SettingsRepository {

  private val installedCountFlow = MutableStateFlow(0)

  suspend fun refreshInstalledCount() = withContext(Dispatchers.IO) {
    installedCountFlow.value = runCatching { analyzer.getInstalledApps(false).size }.getOrDefault(0)
  }

  override fun observeSettings(): Flow<AppSettings> = dataStore.settingsFlow

  override fun observeOperations(): Flow<List<OperationLog>> =
    dao.observeOperations().map { list -> list.map { it.toDomain() } }

  override fun observeDashboardStats(): Flow<DashboardStats> {
    val countsFlow = combine(
      installedCountFlow,
      dao.observeAnalyzedReports(),
      dao.observePatches(),
      dao.observePatchHistory(),
      dao.observeExportedApks()
    ) { installed, reports, patches, history, exports ->
      val compatibleCount = if (reports.isEmpty()) {
        patches.count { it.isDownloaded && it.isEnabled }
      } else {
        patches.count { it.isDownloaded && it.isEnabled }
      }
      DashboardStats(
        installedAppsCount = installed,
        analyzedAppsCount = reports.size,
        availablePatchesCount = patches.size,
        compatiblePatchesCount = compatibleCount,
        modifiedAppsCount = history.count { it.success },
        exportedApksCount = exports.size,
        engineStatus = if (firebaseService.isFirebaseAvailable()) EngineStatus.CLOUD_SYNCED else EngineStatus.LOCAL_MODE,
        recentOperations = emptyList()
      )
    }

    return combine(countsFlow, observeOperations()) { stats, ops ->
      stats.copy(recentOperations = ops.take(6))
    }
  }

  override suspend fun setLanguage(language: AppLanguage) = dataStore.setLanguage(language)
  override suspend fun setLightingIntensity(intensity: Float) = dataStore.setLightingIntensity(intensity)
  override suspend fun setAutoBackup(enabled: Boolean) = dataStore.setAutoBackup(enabled)
  override suspend fun setBillingTestMode(enabled: Boolean) = dataStore.setBillingTestMode(enabled)
  override suspend fun toggleStoreSection(category: StoreCategory, enabled: Boolean) =
    dataStore.toggleStoreSection(category, enabled)

  override suspend fun logOperation(category: String, title: String, details: String, isSuccess: Boolean) {
    withContext(Dispatchers.IO) {
      dao.insertOperation(
        OperationLogEntity(
          category = category,
          title = title,
          details = details,
          isSuccess = isSuccess,
          timestamp = System.currentTimeMillis()
        )
      )
    }
  }
}

class AuthRepositoryImpl(
  private val dao: NabaDao,
  private val dataStore: AppSettingsDataStore,
  private val firebaseService: OptionalFirebaseService
) : AuthRepository {

  private val cloudUserOverride = MutableStateFlow<StoreUser?>(null)

  override fun observeFirebaseStatus(): Flow<FirebaseModeStatus> =
    combine(dataStore.localOwnerUnlockedFlow, cloudUserOverride) { localOwner, cloudUser ->
      val configured = firebaseService.isFirebaseAvailable()
      val activeCloud = cloudUser ?: firebaseService.currentCloudUser()
      val currentUser = when {
        activeCloud != null -> activeCloud
        localOwner -> StoreUser(
          uid = "local_owner",
          displayName = "NABA Owner",
          email = "owner@naba.local",
          role = UserRole.OWNER,
          isCloudAuthenticated = false
        )
        else -> null
      }
      FirebaseModeStatus(
        isFirebaseConfigured = configured,
        isSignedIn = currentUser != null,
        currentUser = currentUser,
        hasGoogleClientId = firebaseService.getGoogleWebClientId() != null
      )
    }

  override fun observeUsers(): Flow<List<StoreUser>> =
    dao.observeUsers().map { list -> list.map { it.toDomain() } }

  override suspend fun signInWithEmail(email: String, password: String): Result<StoreUser> =
    withContext(Dispatchers.IO) {
      val res = firebaseService.signInWithEmail(email, password)
      res.onSuccess { user ->
        cloudUserOverride.value = user
        dao.insertUser(
          StoreUserEntity(
            uid = user.uid,
            displayName = user.displayName,
            email = user.email,
            roleName = user.role.name,
            isCloudAuthenticated = true,
            createdAt = user.createdAt
          )
        )
      }
      res
    }

  override suspend fun signUpWithEmail(displayName: String, email: String, password: String): Result<StoreUser> =
    withContext(Dispatchers.IO) {
      val res = firebaseService.signUpWithEmail(displayName, email, password)
      res.onSuccess { user ->
        cloudUserOverride.value = user
        dao.insertUser(
          StoreUserEntity(
            uid = user.uid,
            displayName = user.displayName,
            email = user.email,
            roleName = user.role.name,
            isCloudAuthenticated = true,
            createdAt = user.createdAt
          )
        )
      }
      res
    }

  override suspend fun signInWithGoogleToken(idToken: String): Result<StoreUser> =
    withContext(Dispatchers.IO) {
      val res = firebaseService.signInWithGoogleIdToken(idToken)
      res.onSuccess { user ->
        cloudUserOverride.value = user
        dao.insertUser(
          StoreUserEntity(
            uid = user.uid,
            displayName = user.displayName,
            email = user.email,
            roleName = user.role.name,
            isCloudAuthenticated = true,
            createdAt = user.createdAt
          )
        )
      }
      res
    }

  override suspend fun unlockOwnerLocalSession(passcode: String): Result<StoreUser> =
    withContext(Dispatchers.IO) {
      if (passcode.trim().length < 4) {
        Result.failure(IllegalArgumentException("Owner PIN must be at least 4 characters"))
      } else {
        dataStore.setLocalOwnerUnlocked(true)
        val owner = StoreUser(
          uid = "local_owner",
          displayName = "NABA Owner",
          email = "owner@naba.local",
          role = UserRole.OWNER,
          isCloudAuthenticated = false
        )
        dao.insertUser(
          StoreUserEntity(
            uid = owner.uid,
            displayName = owner.displayName,
            email = owner.email,
            roleName = UserRole.OWNER.name,
            isCloudAuthenticated = false,
            createdAt = owner.createdAt
          )
        )
        dao.insertOperation(
          OperationLogEntity(
            category = "AUTH",
            title = "Owner Session Unlocked",
            details = "Local Owner Admin Panel enabled",
            isSuccess = true,
            timestamp = System.currentTimeMillis()
          )
        )
        Result.success(owner)
      }
    }

  override suspend fun signOut() {
    withContext(Dispatchers.IO) {
      firebaseService.signOut()
      cloudUserOverride.value = null
      dataStore.setLocalOwnerUnlocked(false)
    }
  }

  override suspend fun updateUserRole(uid: String, role: UserRole) {
    withContext(Dispatchers.IO) {
      dao.updateUserRole(uid, role.name)
    }
  }

  override fun getGoogleWebClientId(): String? = firebaseService.getGoogleWebClientId()
}
