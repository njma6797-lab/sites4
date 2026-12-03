package com.naba.domain.repository

import com.naba.domain.model.*
import kotlinx.coroutines.flow.Flow

interface AppAnalyzerRepository {
  suspend fun getInstalledApps(includeSystem: Boolean = false): List<InstalledAppInfo>
  suspend fun analyzeInstalledApp(packageName: String): Result<ApkAnalysisReport>
  suspend fun analyzeApkUri(uriString: String): Result<ApkAnalysisReport>
  fun observeAnalyzedReports(): Flow<List<ApkAnalysisReport>>
  suspend fun getLatestReport(packageName: String): ApkAnalysisReport?
  suspend fun simulateBillingPurchase(
    packageName: String,
    productId: String,
    productType: String,
    outcome: BillingSimulationOutcome
  ): LicenseTestResult
  fun observeLicenseTests(): Flow<List<LicenseTestResult>>
}

interface PatchRepository {
  fun observePatches(): Flow<List<PatchDefinition>>
  fun observePatchPacks(): Flow<List<PatchPack>>
  fun observePatchHistory(): Flow<List<PatchHistoryItem>>
  fun observeBackups(): Flow<List<BackupEntry>>
  suspend fun checkCompatibility(
    report: ApkAnalysisReport,
    patch: PatchDefinition
  ): PatchCompatibilityResult
  suspend fun scanCompatiblePatches(report: ApkAnalysisReport): List<PatchCompatibilityResult>
  suspend fun applyAuthorizedPatch(
    report: ApkAnalysisReport,
    patch: PatchDefinition,
    customValue: String? = null
  ): Result<BuildApkResult>
  suspend fun createBackup(packageName: String, appName: String, versionName: String, sourceApkPath: String): Result<BackupEntry>
  suspend fun restoreBackup(backupId: String): Result<String>
  suspend fun deleteBackup(backupId: String)
  suspend fun downloadOrTogglePatchPack(packId: String): Result<PatchPack>
  suspend fun togglePatchEnabled(patchId: String, enabled: Boolean)
}

interface ApkCustomizerRepository {
  suspend fun buildCustomizedApk(request: CustomizationRequest): Result<BuildApkResult>
  fun observeExportedApks(): Flow<List<BuildApkResult>>
}

interface StoreRepository {
  fun observeStoreApps(): Flow<List<StoreAppItem>>
  fun observeDownloadedApps(): Flow<List<StoreAppItem>>
  fun observeUpdateApps(): Flow<List<StoreAppItem>>
  suspend fun getAppById(id: String): StoreAppItem?
  suspend fun publishApp(item: StoreAppItem, apkUriString: String?, iconUriString: String?, screenshotUris: List<String>): Result<StoreAppItem>
  suspend fun updateApp(item: StoreAppItem): Result<StoreAppItem>
  suspend fun deleteApp(id: String)
  suspend fun downloadStoreApp(id: String): Result<StoreAppItem>
  suspend fun applyStoreUpdate(id: String): Result<StoreAppItem>
  suspend fun syncWithCloudIfAvailable(): Result<Int>
}

interface SettingsRepository {
  fun observeSettings(): Flow<AppSettings>
  fun observeOperations(): Flow<List<OperationLog>>
  fun observeDashboardStats(): Flow<DashboardStats>
  suspend fun setLanguage(language: AppLanguage)
  suspend fun setLightingIntensity(intensity: Float)
  suspend fun setAutoBackup(enabled: Boolean)
  suspend fun setBillingTestMode(enabled: Boolean)
  suspend fun toggleStoreSection(category: StoreCategory, enabled: Boolean)
  suspend fun logOperation(category: String, title: String, details: String, isSuccess: Boolean = true)
}

interface AuthRepository {
  fun observeFirebaseStatus(): Flow<FirebaseModeStatus>
  fun observeUsers(): Flow<List<StoreUser>>
  suspend fun signInWithEmail(email: String, password: String): Result<StoreUser>
  suspend fun signUpWithEmail(displayName: String, email: String, password: String): Result<StoreUser>
  suspend fun signInWithGoogleToken(idToken: String): Result<StoreUser>
  suspend fun unlockOwnerLocalSession(passcode: String): Result<StoreUser>
  suspend fun signOut()
  suspend fun updateUserRole(uid: String, role: UserRole)
  fun getGoogleWebClientId(): String?
}
