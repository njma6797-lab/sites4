package com.naba.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "analyzed_reports")
data class AnalyzedReportEntity(
  @PrimaryKey val packageName: String,
  val id: String,
  val appName: String,
  val versionName: String,
  val versionCode: Long,
  val sourcePath: String,
  val fileSizeBytes: Long,
  val minSdk: Int,
  val targetSdk: Int,
  val architecturesJoined: String,
  val permissionsJoined: String,
  val resourceCount: Int,
  val iconEntriesJoined: String,
  val hasAdaptiveIcon: Boolean,
  val isSplitApk: Boolean,
  val sigSha256: String,
  val sigSha1: String,
  val sigMd5: String,
  val sigSubject: String,
  val sigIssuer: String,
  val hasV1Sig: Boolean,
  val hasV2OrV3Sig: Boolean,
  val isDebugSigned: Boolean,
  val hasPlayBilling: Boolean,
  val billingArtifactsJoined: String,
  val billingVersionHint: String?,
  val hasLicenseVerification: Boolean,
  val licenseArtifactsJoined: String,
  val productTypesJoined: String,
  val hasSubscriptionIndicators: Boolean,
  val verificationFlowSummary: String,
  val compatibilityName: String,
  val compatibilityNotes: String,
  val analyzedAt: Long
)

@Entity(tableName = "patch_definitions")
data class PatchDefinitionEntity(
  @PrimaryKey val id: String,
  val titleEn: String,
  val titleAr: String,
  val descriptionEn: String,
  val descriptionAr: String,
  val typeName: String,
  val targetMinSdk: Int,
  val packId: String,
  val version: String,
  val isDownloaded: Boolean,
  val isEnabled: Boolean,
  val requiresDeveloperOwnership: Boolean
)

@Entity(tableName = "patch_packs")
data class PatchPackEntity(
  @PrimaryKey val id: String,
  val nameEn: String,
  val nameAr: String,
  val version: String,
  val patchCount: Int,
  val sizeKb: Int,
  val isInstalled: Boolean,
  val changelog: String
)

@Entity(tableName = "patch_history")
data class PatchHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val packageName: String,
  val appName: String,
  val patchId: String,
  val patchTitle: String,
  val patchTypeName: String,
  val outputApkPath: String?,
  val backupId: String?,
  val success: Boolean,
  val details: String,
  val timestamp: Long
)

@Entity(tableName = "backups")
data class BackupEntity(
  @PrimaryKey val id: String,
  val packageName: String,
  val appName: String,
  val versionName: String,
  val backupFilePath: String,
  val originalSha256: String,
  val sizeBytes: Long,
  val createdAt: Long
)

@Entity(tableName = "store_apps")
data class StoreAppEntity(
  @PrimaryKey val id: String,
  val name: String,
  val packageName: String,
  val developerName: String,
  val versionName: String,
  val versionCode: Long,
  val sizeBytes: Long,
  val categoryName: String,
  val isCustomized: Boolean,
  val description: String,
  val changelog: String,
  val downloadCount: Int,
  val rating: Float,
  val apkLocalPath: String?,
  val iconPath: String?,
  val screenshotPathsJoined: String,
  val isDownloaded: Boolean,
  val hasUpdateAvailable: Boolean,
  val latestRemoteVersion: String?,
  val updatedAt: Long
)

@Entity(tableName = "operation_logs")
data class OperationLogEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val category: String,
  val title: String,
  val details: String,
  val isSuccess: Boolean,
  val timestamp: Long
)

@Entity(tableName = "license_tests")
data class LicenseTestEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val packageName: String,
  val productId: String,
  val productType: String,
  val outcomeName: String,
  val testToken: String,
  val timestamp: Long,
  val diagnosticMessage: String
)

@Entity(tableName = "store_users")
data class StoreUserEntity(
  @PrimaryKey val uid: String,
  val displayName: String,
  val email: String,
  val roleName: String,
  val isCloudAuthenticated: Boolean,
  val createdAt: Long
)

@Entity(tableName = "exported_apks")
data class ExportedApkEntity(
  @PrimaryKey val outputApkPath: String,
  val packageName: String,
  val appName: String,
  val fileSizeBytes: Long,
  val v1Signed: Boolean,
  val v2Signed: Boolean,
  val signatureVerified: Boolean,
  val installableCheckPassed: Boolean,
  val hasSignatureConflict: Boolean,
  val signatureSha256: String,
  val message: String,
  val createdAt: Long
)
