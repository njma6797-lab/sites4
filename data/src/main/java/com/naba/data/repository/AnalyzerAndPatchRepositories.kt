package com.naba.data.repository

import android.content.Context
import android.net.Uri
import com.naba.data.apk.RealApkAnalyzer
import com.naba.data.apk.RealApkBuilder
import com.naba.data.local.*
import com.naba.domain.model.*
import com.naba.domain.repository.ApkCustomizerRepository
import com.naba.domain.repository.AppAnalyzerRepository
import com.naba.domain.repository.PatchRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class AppAnalyzerRepositoryImpl(
  private val analyzer: RealApkAnalyzer,
  private val dao: NabaDao
) : AppAnalyzerRepository {

  override suspend fun getInstalledApps(includeSystem: Boolean): List<InstalledAppInfo> =
    withContext(Dispatchers.IO) { analyzer.getInstalledApps(includeSystem) }

  override suspend fun analyzeInstalledApp(packageName: String): Result<ApkAnalysisReport> =
    withContext(Dispatchers.IO) {
      runCatching {
        val report = analyzer.analyzeInstalledApp(packageName)
        dao.insertReport(report.toEntity())
        dao.insertOperation(
          OperationLogEntity(
            category = "ANALYZER",
            title = "Analyzed ${report.appName}",
            details = "${report.packageName} v${report.versionName} • Billing=${report.billingReport.hasPlayBilling}",
            isSuccess = true,
            timestamp = System.currentTimeMillis()
          )
        )
        report
      }.onFailure { err ->
        dao.insertOperation(
          OperationLogEntity(
            category = "ANALYZER",
            title = "Analysis failed: $packageName",
            details = err.message ?: "Unknown error",
            isSuccess = false,
            timestamp = System.currentTimeMillis()
          )
        )
      }
    }

  override suspend fun analyzeApkUri(uriString: String): Result<ApkAnalysisReport> =
    withContext(Dispatchers.IO) {
      runCatching {
        val report = analyzer.analyzeApkUri(Uri.parse(uriString))
        dao.insertReport(report.toEntity())
        dao.insertOperation(
          OperationLogEntity(
            category = "ANALYZER",
            title = "Imported APK: ${report.appName}",
            details = "${report.packageName} • ${(report.fileSizeBytes / 1024)} KB",
            isSuccess = true,
            timestamp = System.currentTimeMillis()
          )
        )
        report
      }
    }

  override fun observeAnalyzedReports(): Flow<List<ApkAnalysisReport>> =
    dao.observeAnalyzedReports().map { list -> list.map { it.toDomain() } }

  override suspend fun getLatestReport(packageName: String): ApkAnalysisReport? =
    withContext(Dispatchers.IO) { dao.getReportByPackage(packageName)?.toDomain() }

  override suspend fun simulateBillingPurchase(
    packageName: String,
    productId: String,
    productType: String,
    outcome: BillingSimulationOutcome
  ): LicenseTestResult = withContext(Dispatchers.IO) {
    val token = "TEST_SIM_${UUID.randomUUID().toString().take(12).uppercase()}"
    val diag = when (outcome) {
      BillingSimulationOutcome.PURCHASED ->
        "SIMULATED TEST ONLY: License Tester purchase approved ($productType). Remember to call acknowledgePurchase() or consumeAsync() in developer code."
      BillingSimulationOutcome.DECLINED ->
        "SIMULATED TEST ONLY: Test payment card declined (BILLING_RESPONSE_RESULT_ERROR). Verify retry UI."
      BillingSimulationOutcome.CANCELED ->
        "SIMULATED TEST ONLY: User canceled BillingFlowParams sheet (USER_CANCELED = 1)."
      BillingSimulationOutcome.EXPIRED ->
        "SIMULATED TEST ONLY: Test subscription window elapsed; backend should revoke entitlement on RTDN SUBSCRIPTION_EXPIRED."
      BillingSimulationOutcome.PENDING ->
        "SIMULATED TEST ONLY: Pending transaction state; do not unlock entitlement until state == PURCHASED."
      BillingSimulationOutcome.ITEM_UNAVAILABLE ->
        "SIMULATED TEST ONLY: SKU '$productId' unavailable on Play Console track or test account not opted in."
      BillingSimulationOutcome.DEVELOPER_ERROR ->
        "SIMULATED TEST ONLY: Certificate or packageId mismatch with Play Console."
    }

    val entity = LicenseTestEntity(
      packageName = packageName,
      productId = productId,
      productType = productType,
      outcomeName = outcome.name,
      testToken = token,
      timestamp = System.currentTimeMillis(),
      diagnosticMessage = diag
    )
    dao.insertLicenseTest(entity)
    dao.insertOperation(
      OperationLogEntity(
        category = "BILLING_LAB",
        title = "Test Simulation: ${outcome.name}",
        details = "$packageName • $productId ($productType)",
        isSuccess = outcome == BillingSimulationOutcome.PURCHASED,
        timestamp = System.currentTimeMillis()
      )
    )
    entity.toDomain()
  }

  override fun observeLicenseTests(): Flow<List<LicenseTestResult>> =
    dao.observeLicenseTests().map { list -> list.map { it.toDomain() } }
}

class PatchRepositoryImpl(
  private val context: Context,
  private val dao: NabaDao,
  private val builder: RealApkBuilder,
  private val settingsStore: AppSettingsDataStore
) : PatchRepository {

  override fun observePatches(): Flow<List<PatchDefinition>> =
    dao.observePatches().map { list -> list.map { it.toDomain() } }

  override fun observePatchPacks(): Flow<List<PatchPack>> =
    dao.observePatchPacks().map { list -> list.map { it.toDomain() } }

  override fun observePatchHistory(): Flow<List<PatchHistoryItem>> =
    dao.observePatchHistory().map { list -> list.map { it.toDomain() } }

  override fun observeBackups(): Flow<List<BackupEntry>> =
    dao.observeBackups().map { list -> list.map { it.toDomain() } }

  override suspend fun checkCompatibility(
    report: ApkAnalysisReport,
    patch: PatchDefinition
  ): PatchCompatibilityResult {
    if (!patch.isDownloaded) {
      return PatchCompatibilityResult(
        patch = patch,
        level = CompatibilityLevel.INCOMPATIBLE,
        reasonEn = "Patch pack '${patch.packId}' is not downloaded yet.",
        reasonAr = "حزمة الباتش '${patch.packId}' غير منزلة بعد."
      )
    }
    if (report.isSplitApk) {
      return PatchCompatibilityResult(
        patch = patch,
        level = CompatibilityLevel.PARTIAL_SPLIT_APK,
        reasonEn = "Split APK detected; only base metadata inspection is safe unless unified APK is imported.",
        reasonAr = "التطبيق يستخدم Split APKs؛ يتطلب ملف APK موحد لتعديل الموارد."
      )
    }
    if (report.modificationCompatibility == CompatibilityLevel.INCOMPATIBLE) {
      return PatchCompatibilityResult(
        patch = patch,
        level = CompatibilityLevel.INCOMPATIBLE,
        reasonEn = "System-protected package cannot be patched.",
        reasonAr = "حزمة نظام محمية لا يمكن تعديلها."
      )
    }
    if (patch.requiresDeveloperOwnership && report.billingReport.hasLicenseVerification) {
      return PatchCompatibilityResult(
        patch = patch,
        level = CompatibilityLevel.PROTECTED_SIGNATURE,
        reasonEn = "Authorized for developer-owned test builds only; never bypasses third-party licensing.",
        reasonAr = "مخصص فقط لنسخ الاختبار المملوكة للمطور؛ لا يتجاوز تراخيص الغير."
      )
    }
    return PatchCompatibilityResult(
      patch = patch,
      level = CompatibilityLevel.COMPATIBLE,
      reasonEn = "Compatible with ${report.appName} (minSdk ${report.minSdk}).",
      reasonAr = "متوافق مع ${report.appName} (SDK ${report.minSdk})."
    )
  }

  override suspend fun scanCompatiblePatches(report: ApkAnalysisReport): List<PatchCompatibilityResult> {
    val patches = dao.observePatches().first().map { it.toDomain() }
    return patches.map { checkCompatibility(report, it) }
  }

  override suspend fun applyAuthorizedPatch(
    report: ApkAnalysisReport,
    patch: PatchDefinition,
    customValue: String?
  ): Result<BuildApkResult> = withContext(Dispatchers.IO) {
    runCatching {
      val compat = checkCompatibility(report, patch)
      require(compat.level != CompatibilityLevel.INCOMPATIBLE) { compat.reasonEn }

      val autoBackup = settingsStore.settingsFlow.first().autoBackupBeforePatch
      var backupId: String? = null
      if (autoBackup) {
        val bk = createBackup(
          packageName = report.packageName,
          appName = report.appName,
          versionName = report.versionName,
          sourceApkPath = report.sourcePath
        ).getOrNull()
        backupId = bk?.id
      }

      val effectiveLabel = when (patch.type) {
        PatchType.RENAME_APP -> customValue?.takeIf { it.isNotBlank() } ?: "${report.appName} [NABA]"
        PatchType.OWNED_UI_CUSTOMIZATION -> customValue?.takeIf { it.isNotBlank() } ?: "${report.appName} Custom"
        else -> report.appName
      }

      val buildRes = builder.buildCustomizedApk(
        CustomizationRequest(
          sourcePackageName = report.packageName,
          sourceApkPath = report.sourcePath,
          originalAppName = report.appName,
          newAppName = effectiveLabel,
          newIconUri = null,
          createBackupFirst = false
        )
      )

      dao.insertExportedApk(
        ExportedApkEntity(
          outputApkPath = buildRes.outputApkPath.orEmpty(),
          packageName = buildRes.packageName,
          appName = buildRes.appName,
          fileSizeBytes = buildRes.fileSizeBytes,
          v1Signed = buildRes.v1Signed,
          v2Signed = buildRes.v2Signed,
          signatureVerified = buildRes.signatureVerified,
          installableCheckPassed = buildRes.installableCheckPassed,
          hasSignatureConflict = buildRes.hasSignatureConflictWithInstalled,
          signatureSha256 = buildRes.signatureSha256,
          message = buildRes.message,
          createdAt = System.currentTimeMillis()
        )
      )

      dao.insertPatchHistory(
        PatchHistoryEntity(
          packageName = report.packageName,
          appName = report.appName,
          patchId = patch.id,
          patchTitle = patch.titleEn,
          patchTypeName = patch.type.name,
          outputApkPath = buildRes.outputApkPath,
          backupId = backupId,
          success = buildRes.success,
          details = "${patch.titleEn} -> ${buildRes.message}",
          timestamp = System.currentTimeMillis()
        )
      )

      dao.insertOperation(
        OperationLogEntity(
          category = "PATCH_ENGINE",
          title = "Patch Applied: ${patch.titleEn}",
          details = "${report.appName} -> ${buildRes.outputApkPath?.substringAfterLast('/')}",
          isSuccess = buildRes.success,
          timestamp = System.currentTimeMillis()
        )
      )

      buildRes
    }
  }

  override suspend fun createBackup(
    packageName: String,
    appName: String,
    versionName: String,
    sourceApkPath: String
  ): Result<BackupEntry> = withContext(Dispatchers.IO) {
    runCatching {
      val src = File(sourceApkPath)
      require(src.exists() && src.canRead()) { "Source APK unreadable for backup" }
      val backupDir = File(context.filesDir, "backups").apply { mkdirs() }
      val id = "bk_${packageName}_${System.currentTimeMillis()}"
      val dest = File(backupDir, "$id.apk")
      src.copyTo(dest, overwrite = true)

      val sha = java.security.MessageDigest.getInstance("SHA-256")
        .digest(dest.readBytes().take(65536).toByteArray())
        .joinToString("") { "%02x".format(it) }

      val entry = BackupEntity(
        id = id,
        packageName = packageName,
        appName = appName,
        versionName = versionName,
        backupFilePath = dest.absolutePath,
        originalSha256 = sha,
        sizeBytes = dest.length(),
        createdAt = System.currentTimeMillis()
      )
      dao.insertBackup(entry)
      dao.insertOperation(
        OperationLogEntity(
          category = "BACKUP",
          title = "Backup Created: $appName",
          details = "${dest.name} (${dest.length() / 1024} KB)",
          isSuccess = true,
          timestamp = System.currentTimeMillis()
        )
      )
      entry.toDomain()
    }
  }

  override suspend fun restoreBackup(backupId: String): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val backup = dao.getBackupById(backupId) ?: error("Backup not found")
      val file = File(backup.backupFilePath)
      require(file.exists()) { "Backup APK file missing on disk" }
      val restoredDir = File(context.filesDir, "restored_apks").apply { mkdirs() }
      val out = File(restoredDir, "${backup.packageName}_restored.apk")
      file.copyTo(out, overwrite = true)

      dao.insertOperation(
        OperationLogEntity(
          category = "RESTORE",
          title = "Restored Backup: ${backup.appName}",
          details = "Ready at ${out.name}",
          isSuccess = true,
          timestamp = System.currentTimeMillis()
        )
      )
      out.absolutePath
    }
  }

  override suspend fun deleteBackup(backupId: String) {
    withContext(Dispatchers.IO) {
      val bk = dao.getBackupById(backupId)
      if (bk != null) File(bk.backupFilePath).delete()
      dao.deleteBackupById(backupId)
    }
  }

  override suspend fun downloadOrTogglePatchPack(packId: String): Result<PatchPack> =
    withContext(Dispatchers.IO) {
      runCatching {
        val packs = dao.observePatchPacks().first()
        val target = packs.firstOrNull { it.id == packId } ?: error("Patch pack not found")
        val nextState = !target.isInstalled
        dao.updatePackInstalled(packId, nextState)
        dao.updatePatchesDownloadedForPack(packId, nextState)
        dao.insertOperation(
          OperationLogEntity(
            category = "PATCH_PACK",
            title = if (nextState) "Installed ${target.nameEn}" else "Removed ${target.nameEn}",
            details = "v${target.version} • ${target.patchCount} patches",
            isSuccess = true,
            timestamp = System.currentTimeMillis()
          )
        )
        target.copy(isInstalled = nextState).toDomain()
      }
    }

  override suspend fun togglePatchEnabled(patchId: String, enabled: Boolean) {
    withContext(Dispatchers.IO) {
      dao.updatePatchEnabled(patchId, enabled)
    }
  }
}

class ApkCustomizerRepositoryImpl(
  private val builder: RealApkBuilder,
  private val patchRepo: PatchRepository,
  private val dao: NabaDao
) : ApkCustomizerRepository {

  override suspend fun buildCustomizedApk(request: CustomizationRequest): Result<BuildApkResult> =
    withContext(Dispatchers.IO) {
      runCatching {
        var backupId: String? = null
        if (request.createBackupFirst) {
          backupId = patchRepo.createBackup(
            packageName = request.sourcePackageName,
            appName = request.originalAppName,
            versionName = "backup",
            sourceApkPath = request.sourceApkPath
          ).getOrNull()?.id
        }

        val res = builder.buildCustomizedApk(request)
        if (res.outputApkPath != null) {
          dao.insertExportedApk(
            ExportedApkEntity(
              outputApkPath = res.outputApkPath!!,
              packageName = res.packageName,
              appName = res.appName,
              fileSizeBytes = res.fileSizeBytes,
              v1Signed = res.v1Signed,
              v2Signed = res.v2Signed,
              signatureVerified = res.signatureVerified,
              installableCheckPassed = res.installableCheckPassed,
              hasSignatureConflict = res.hasSignatureConflictWithInstalled,
              signatureSha256 = res.signatureSha256,
              message = res.message,
              createdAt = System.currentTimeMillis()
            )
          )
        }

        dao.insertPatchHistory(
          PatchHistoryEntity(
            packageName = request.sourcePackageName,
            appName = request.originalAppName,
            patchId = "studio_custom_build",
            patchTitle = "Studio Rename & Icon (${request.newAppName})",
            patchTypeName = PatchType.CHANGE_ICON.name,
            outputApkPath = res.outputApkPath,
            backupId = backupId,
            success = res.success,
            details = res.message,
            timestamp = System.currentTimeMillis()
          )
        )

        dao.insertOperation(
          OperationLogEntity(
            category = "STUDIO_BUILD",
            title = "Built ${res.appName}",
            details = "${res.packageName} • ${(res.fileSizeBytes / 1024)} KB • v2=${res.v2Signed}",
            isSuccess = res.success,
            timestamp = System.currentTimeMillis()
          )
        )
        res
      }
    }

  override fun observeExportedApks(): Flow<List<BuildApkResult>> =
    dao.observeExportedApks().map { list -> list.map { it.toDomain() } }
}
