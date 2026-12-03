package com.naba.domain.model

enum class AppLanguage(val code: String, val isRtl: Boolean) {
  ARABIC("ar", true),
  ENGLISH("en", false)
}

enum class EngineStatus {
  READY,
  SCANNING,
  BUILDING,
  LOCAL_MODE,
  CLOUD_SYNCED
}

enum class PatchType {
  RENAME_APP,
  CHANGE_ICON,
  VISUAL_RESOURCES,
  OWNED_UI_CUSTOMIZATION,
  APP_SETTINGS,
  TEST_CONFIGURATION,
  COMPATIBILITY_FIX
}

enum class CompatibilityLevel {
  COMPATIBLE,
  PARTIAL_SPLIT_APK,
  PROTECTED_SIGNATURE,
  INCOMPATIBLE
}

enum class BillingSimulationOutcome {
  PURCHASED,
  DECLINED,
  CANCELED,
  EXPIRED,
  PENDING,
  ITEM_UNAVAILABLE,
  DEVELOPER_ERROR
}

enum class StoreCategory {
  ALL,
  GAMES,
  APPS,
  CUSTOMIZED,
  TOP_DOWNLOADS,
  LATEST
}

enum class UserRole {
  USER,
  OWNER
}

data class InstalledAppInfo(
  val packageName: String,
  val appName: String,
  val versionName: String,
  val versionCode: Long,
  val sourceApkPath: String,
  val isSystemApp: Boolean,
  val isSplitApk: Boolean,
  val apkSizeBytes: Long,
  val minSdk: Int,
  val targetSdk: Int
)

data class SignatureInfo(
  val sha256: String,
  val sha1: String,
  val md5: String,
  val subject: String,
  val issuer: String,
  val hasV1Signature: Boolean,
  val hasV2OrV3Signature: Boolean,
  val isDebugSigned: Boolean
)

data class BillingAnalysisReport(
  val hasPlayBilling: Boolean,
  val billingArtifactsFound: List<String>,
  val detectedBillingVersionHint: String?,
  val hasLicenseVerification: Boolean,
  val licenseArtifactsFound: List<String>,
  val detectedProductTypes: List<String>,
  val hasSubscriptionIndicators: Boolean,
  val verificationFlowSummary: String,
  val commonLicenseErrors: List<LicenseErrorDiagnostic>,
  val clientServerMismatchNotes: String,
  val testEnvironmentChecklist: List<String>
)

data class LicenseErrorDiagnostic(
  val code: String,
  val title: String,
  val cause: String,
  val resolution: String
)

data class LicenseTestResult(
  val id: Long = 0L,
  val packageName: String,
  val productId: String,
  val productType: String,
  val outcome: BillingSimulationOutcome,
  val testToken: String,
  val isSimulatedTest: Boolean = true,
  val timestamp: Long = System.currentTimeMillis(),
  val diagnosticMessage: String
)

data class ApkAnalysisReport(
  val id: String,
  val packageName: String,
  val appName: String,
  val versionName: String,
  val versionCode: Long,
  val sourcePath: String,
  val fileSizeBytes: Long,
  val minSdk: Int,
  val targetSdk: Int,
  val architectures: List<String>,
  val permissions: List<String>,
  val resourceCount: Int,
  val iconEntries: List<String>,
  val hasAdaptiveIcon: Boolean,
  val isSplitApk: Boolean,
  val signatureInfo: SignatureInfo,
  val billingReport: BillingAnalysisReport,
  val modificationCompatibility: CompatibilityLevel,
  val compatibilityNotes: String,
  val analyzedAt: Long = System.currentTimeMillis()
)

data class PatchDefinition(
  val id: String,
  val titleEn: String,
  val titleAr: String,
  val descriptionEn: String,
  val descriptionAr: String,
  val type: PatchType,
  val targetMinSdk: Int = 24,
  val packId: String = "core-pack",
  val version: String = "1.0.0",
  val isDownloaded: Boolean = true,
  val isEnabled: Boolean = true,
  val requiresDeveloperOwnership: Boolean = false
)

data class PatchPack(
  val id: String,
  val nameEn: String,
  val nameAr: String,
  val version: String,
  val patchCount: Int,
  val sizeKb: Int,
  val isInstalled: Boolean,
  val changelog: String
)

data class PatchCompatibilityResult(
  val patch: PatchDefinition,
  val level: CompatibilityLevel,
  val reasonEn: String,
  val reasonAr: String
)

data class PatchHistoryItem(
  val id: Long = 0L,
  val packageName: String,
  val appName: String,
  val patchId: String,
  val patchTitle: String,
  val patchType: PatchType,
  val outputApkPath: String?,
  val backupId: String?,
  val success: Boolean,
  val details: String,
  val timestamp: Long = System.currentTimeMillis()
)

data class BackupEntry(
  val id: String,
  val packageName: String,
  val appName: String,
  val versionName: String,
  val backupFilePath: String,
  val originalSha256: String,
  val sizeBytes: Long,
  val createdAt: Long = System.currentTimeMillis()
)

data class CustomizationRequest(
  val sourcePackageName: String,
  val sourceApkPath: String,
  val originalAppName: String,
  val newAppName: String,
  val newIconUri: String?,
  val newPackageName: String? = null,
  val createBackupFirst: Boolean = true
)

data class BuildApkResult(
  val success: Boolean,
  val outputApkPath: String?,
  val packageName: String,
  val appName: String,
  val fileSizeBytes: Long,
  val v1Signed: Boolean,
  val v2Signed: Boolean,
  val signatureVerified: Boolean,
  val installableCheckPassed: Boolean,
  val hasSignatureConflictWithInstalled: Boolean,
  val signatureSha256: String,
  val message: String
)

data class StoreAppItem(
  val id: String,
  val name: String,
  val packageName: String,
  val developerName: String,
  val versionName: String,
  val versionCode: Long,
  val sizeBytes: Long,
  val category: StoreCategory,
  val isCustomized: Boolean,
  val description: String,
  val changelog: String,
  val downloadCount: Int,
  val rating: Float,
  val apkLocalPath: String?,
  val iconPath: String?,
  val screenshotPaths: List<String>,
  val isDownloaded: Boolean = false,
  val hasUpdateAvailable: Boolean = false,
  val latestRemoteVersion: String? = null,
  val updatedAt: Long = System.currentTimeMillis()
)

data class OperationLog(
  val id: Long = 0L,
  val category: String,
  val title: String,
  val details: String,
  val isSuccess: Boolean,
  val timestamp: Long = System.currentTimeMillis()
)

data class StoreUser(
  val uid: String,
  val displayName: String,
  val email: String,
  val role: UserRole,
  val isCloudAuthenticated: Boolean,
  val createdAt: Long = System.currentTimeMillis()
)

data class FirebaseModeStatus(
  val isFirebaseConfigured: Boolean,
  val isSignedIn: Boolean,
  val currentUser: StoreUser?,
  val hasGoogleClientId: Boolean
)

data class DashboardStats(
  val installedAppsCount: Int = 0,
  val analyzedAppsCount: Int = 0,
  val availablePatchesCount: Int = 0,
  val compatiblePatchesCount: Int = 0,
  val modifiedAppsCount: Int = 0,
  val exportedApksCount: Int = 0,
  val engineStatus: EngineStatus = EngineStatus.LOCAL_MODE,
  val recentOperations: List<OperationLog> = emptyList()
)

data class AppSettings(
  val language: AppLanguage = AppLanguage.ARABIC,
  val lightingIntensity: Float = 0.85f,
  val autoBackupBeforePatch: Boolean = true,
  val billingTestModeEnabled: Boolean = true,
  val activeStoreSections: Set<StoreCategory> = StoreCategory.entries.toSet()
)
