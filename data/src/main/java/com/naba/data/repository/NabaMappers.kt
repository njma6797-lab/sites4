package com.naba.data.repository

import com.naba.data.local.*
import com.naba.domain.model.*

internal const val SEP = "\u001F"

fun AnalyzedReportEntity.toDomain(): ApkAnalysisReport {
  val billingArts = if (billingArtifactsJoined.isBlank()) emptyList() else billingArtifactsJoined.split(SEP)
  val licArts = if (licenseArtifactsJoined.isBlank()) emptyList() else licenseArtifactsJoined.split(SEP)
  val prodTypes = if (productTypesJoined.isBlank()) emptyList() else productTypesJoined.split(SEP)
  val archs = if (architecturesJoined.isBlank()) emptyList() else architecturesJoined.split(SEP)
  val perms = if (permissionsJoined.isBlank()) emptyList() else permissionsJoined.split(SEP)
  val icons = if (iconEntriesJoined.isBlank()) emptyList() else iconEntriesJoined.split(SEP)
  val compat = CompatibilityLevel.entries.firstOrNull { it.name == compatibilityName }
    ?: CompatibilityLevel.COMPATIBLE

  return ApkAnalysisReport(
    id = id,
    packageName = packageName,
    appName = appName,
    versionName = versionName,
    versionCode = versionCode,
    sourcePath = sourcePath,
    fileSizeBytes = fileSizeBytes,
    minSdk = minSdk,
    targetSdk = targetSdk,
    architectures = archs,
    permissions = perms,
    resourceCount = resourceCount,
    iconEntries = icons,
    hasAdaptiveIcon = hasAdaptiveIcon,
    isSplitApk = isSplitApk,
    signatureInfo = SignatureInfo(
      sha256 = sigSha256,
      sha1 = sigSha1,
      md5 = sigMd5,
      subject = sigSubject,
      issuer = sigIssuer,
      hasV1Signature = hasV1Sig,
      hasV2OrV3Signature = hasV2OrV3Sig,
      isDebugSigned = isDebugSigned
    ),
    billingReport = BillingAnalysisReport(
      hasPlayBilling = hasPlayBilling,
      billingArtifactsFound = billingArts,
      detectedBillingVersionHint = billingVersionHint,
      hasLicenseVerification = hasLicenseVerification,
      licenseArtifactsFound = licArts,
      detectedProductTypes = prodTypes,
      hasSubscriptionIndicators = hasSubscriptionIndicators,
      verificationFlowSummary = verificationFlowSummary,
      commonLicenseErrors = defaultLicenseDiagnostics(),
      clientServerMismatchNotes = if (hasPlayBilling) {
        "Client PurchaseState must be validated against Play Developer API purchaseToken on developer server."
      } else {
        "No Play Billing integration detected in this APK."
      },
      testEnvironmentChecklist = listOf(
        "Use Play Console License Testers list for QA accounts.",
        "Test PURCHASED, PENDING, CANCELED, and EXPIRED flows.",
        "Match applicationId & signing certificate with Internal Testing track."
      )
    ),
    modificationCompatibility = compat,
    compatibilityNotes = compatibilityNotes,
    analyzedAt = analyzedAt
  )
}

fun ApkAnalysisReport.toEntity(): AnalyzedReportEntity = AnalyzedReportEntity(
  packageName = packageName,
  id = id,
  appName = appName,
  versionName = versionName,
  versionCode = versionCode,
  sourcePath = sourcePath,
  fileSizeBytes = fileSizeBytes,
  minSdk = minSdk,
  targetSdk = targetSdk,
  architecturesJoined = architectures.joinToString(SEP),
  permissionsJoined = permissions.joinToString(SEP),
  resourceCount = resourceCount,
  iconEntriesJoined = iconEntries.joinToString(SEP),
  hasAdaptiveIcon = hasAdaptiveIcon,
  isSplitApk = isSplitApk,
  sigSha256 = signatureInfo.sha256,
  sigSha1 = signatureInfo.sha1,
  sigMd5 = signatureInfo.md5,
  sigSubject = signatureInfo.subject,
  sigIssuer = signatureInfo.issuer,
  hasV1Sig = signatureInfo.hasV1Signature,
  hasV2OrV3Sig = signatureInfo.hasV2OrV3Signature,
  isDebugSigned = signatureInfo.isDebugSigned,
  hasPlayBilling = billingReport.hasPlayBilling,
  billingArtifactsJoined = billingReport.billingArtifactsFound.joinToString(SEP),
  billingVersionHint = billingReport.detectedBillingVersionHint,
  hasLicenseVerification = billingReport.hasLicenseVerification,
  licenseArtifactsJoined = billingReport.licenseArtifactsFound.joinToString(SEP),
  productTypesJoined = billingReport.detectedProductTypes.joinToString(SEP),
  hasSubscriptionIndicators = billingReport.hasSubscriptionIndicators,
  verificationFlowSummary = billingReport.verificationFlowSummary,
  compatibilityName = modificationCompatibility.name,
  compatibilityNotes = compatibilityNotes,
  analyzedAt = analyzedAt
)

fun PatchDefinitionEntity.toDomain(): PatchDefinition = PatchDefinition(
  id = id,
  titleEn = titleEn,
  titleAr = titleAr,
  descriptionEn = descriptionEn,
  descriptionAr = descriptionAr,
  type = PatchType.entries.firstOrNull { it.name == typeName } ?: PatchType.COMPATIBILITY_FIX,
  targetMinSdk = targetMinSdk,
  packId = packId,
  version = version,
  isDownloaded = isDownloaded,
  isEnabled = isEnabled,
  requiresDeveloperOwnership = requiresDeveloperOwnership
)

fun PatchPackEntity.toDomain(): PatchPack = PatchPack(
  id = id,
  nameEn = nameEn,
  nameAr = nameAr,
  version = version,
  patchCount = patchCount,
  sizeKb = sizeKb,
  isInstalled = isInstalled,
  changelog = changelog
)

fun PatchHistoryEntity.toDomain(): PatchHistoryItem = PatchHistoryItem(
  id = id,
  packageName = packageName,
  appName = appName,
  patchId = patchId,
  patchTitle = patchTitle,
  patchType = PatchType.entries.firstOrNull { it.name == patchTypeName } ?: PatchType.COMPATIBILITY_FIX,
  outputApkPath = outputApkPath,
  backupId = backupId,
  success = success,
  details = details,
  timestamp = timestamp
)

fun BackupEntity.toDomain(): BackupEntry = BackupEntry(
  id = id,
  packageName = packageName,
  appName = appName,
  versionName = versionName,
  backupFilePath = backupFilePath,
  originalSha256 = originalSha256,
  sizeBytes = sizeBytes,
  createdAt = createdAt
)

fun StoreAppEntity.toDomain(): StoreAppItem = StoreAppItem(
  id = id,
  name = name,
  packageName = packageName,
  developerName = developerName,
  versionName = versionName,
  versionCode = versionCode,
  sizeBytes = sizeBytes,
  category = StoreCategory.entries.firstOrNull { it.name == categoryName } ?: StoreCategory.APPS,
  isCustomized = isCustomized,
  description = description,
  changelog = changelog,
  downloadCount = downloadCount,
  rating = rating,
  apkLocalPath = apkLocalPath,
  iconPath = iconPath,
  screenshotPaths = if (screenshotPathsJoined.isBlank()) emptyList() else screenshotPathsJoined.split(SEP),
  isDownloaded = isDownloaded,
  hasUpdateAvailable = hasUpdateAvailable,
  latestRemoteVersion = latestRemoteVersion,
  updatedAt = updatedAt
)

fun StoreAppItem.toEntity(): StoreAppEntity = StoreAppEntity(
  id = id,
  name = name,
  packageName = packageName,
  developerName = developerName,
  versionName = versionName,
  versionCode = versionCode,
  sizeBytes = sizeBytes,
  categoryName = category.name,
  isCustomized = isCustomized,
  description = description,
  changelog = changelog,
  downloadCount = downloadCount,
  rating = rating,
  apkLocalPath = apkLocalPath,
  iconPath = iconPath,
  screenshotPathsJoined = screenshotPaths.joinToString(SEP),
  isDownloaded = isDownloaded,
  hasUpdateAvailable = hasUpdateAvailable,
  latestRemoteVersion = latestRemoteVersion,
  updatedAt = updatedAt
)

fun OperationLogEntity.toDomain(): OperationLog = OperationLog(
  id = id,
  category = category,
  title = title,
  details = details,
  isSuccess = isSuccess,
  timestamp = timestamp
)

fun LicenseTestEntity.toDomain(): LicenseTestResult = LicenseTestResult(
  id = id,
  packageName = packageName,
  productId = productId,
  productType = productType,
  outcome = BillingSimulationOutcome.entries.firstOrNull { it.name == outcomeName }
    ?: BillingSimulationOutcome.PURCHASED,
  testToken = testToken,
  isSimulatedTest = true,
  timestamp = timestamp,
  diagnosticMessage = diagnosticMessage
)

fun StoreUserEntity.toDomain(): StoreUser = StoreUser(
  uid = uid,
  displayName = displayName,
  email = email,
  role = UserRole.entries.firstOrNull { it.name == roleName } ?: UserRole.USER,
  isCloudAuthenticated = isCloudAuthenticated,
  createdAt = createdAt
)

fun ExportedApkEntity.toDomain(): BuildApkResult = BuildApkResult(
  success = true,
  outputApkPath = outputApkPath,
  packageName = packageName,
  appName = appName,
  fileSizeBytes = fileSizeBytes,
  v1Signed = v1Signed,
  v2Signed = v2Signed,
  signatureVerified = signatureVerified,
  installableCheckPassed = installableCheckPassed,
  hasSignatureConflictWithInstalled = hasSignatureConflict,
  signatureSha256 = signatureSha256,
  message = message
)

internal fun defaultLicenseDiagnostics(): List<LicenseErrorDiagnostic> = listOf(
  LicenseErrorDiagnostic(
    code = "DEVELOPER_ERROR (5)",
    title = "Developer / Certificate Mismatch",
    cause = "Package name or signing key does not match Play Console release.",
    resolution = "Align signing certificate SHA-256 and applicationId with Play Console."
  ),
  LicenseErrorDiagnostic(
    code = "ERROR_NOT_MARKET_MANAGED (3)",
    title = "Unregistered Package",
    cause = "App is not published on Play Console or tester account missing.",
    resolution = "Add tester Gmail under Play Console License Testing."
  )
)
