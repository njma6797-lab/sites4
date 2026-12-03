package com.naba.data.apk

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.naba.domain.model.*
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile

class RealApkAnalyzer(private val context: Context) {

  fun getInstalledApps(includeSystem: Boolean = false): List<InstalledAppInfo> {
    val pm = context.packageManager
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = pm.queryIntentActivities(launcherIntent, 0)
    val seenPackages = HashSet<String>()
    val result = mutableListOf<InstalledAppInfo>()

    for (info in resolved) {
      val appInfo = info.activityInfo?.applicationInfo ?: continue
      val pkg = appInfo.packageName ?: continue
      if (!seenPackages.add(pkg)) continue
      val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
      if (!includeSystem && isSystem) continue

      val pkgInfo = runCatching {
        pm.getPackageInfo(pkg, 0)
      }.getOrNull() ?: continue

      val srcFile = File(appInfo.sourceDir)
      val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        pkgInfo.longVersionCode
      } else {
        @Suppress("DEPRECATION")
        pkgInfo.versionCode.toLong()
      }
      val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else 24

      result.add(
        InstalledAppInfo(
          packageName = pkg,
          appName = pm.getApplicationLabel(appInfo).toString(),
          versionName = pkgInfo.versionName ?: "1.0",
          versionCode = verCode,
          sourceApkPath = appInfo.sourceDir,
          isSystemApp = isSystem,
          isSplitApk = !appInfo.splitSourceDirs.isNullOrEmpty(),
          apkSizeBytes = if (srcFile.exists()) srcFile.length() else 0L,
          minSdk = minSdk,
          targetSdk = appInfo.targetSdkVersion
        )
      )
    }
    return result.sortedBy { it.appName.lowercase() }
  }

  fun analyzeInstalledApp(packageName: String): ApkAnalysisReport {
    val pm = context.packageManager
    val appInfo = pm.getApplicationInfo(packageName, 0)
    val isSplit = !appInfo.splitSourceDirs.isNullOrEmpty()
    val srcFile = File(appInfo.sourceDir)
    require(srcFile.exists() && srcFile.canRead()) {
      "Cannot read source APK for $packageName"
    }
    return analyzeApkFile(srcFile, isSplitHint = isSplit)
  }

  fun analyzeApkUri(uri: Uri): ApkAnalysisReport {
    val cacheDir = File(context.cacheDir, "imported_apks").apply { mkdirs() }
    val target = File(cacheDir, "import_${System.currentTimeMillis()}.apk")
    context.contentResolver.openInputStream(uri)?.use { input ->
      target.outputStream().use { output -> input.copyTo(output) }
    } ?: error("Unable to open APK stream from URI")
    return analyzeApkFile(target, isSplitHint = false)
  }

  fun analyzeApkFile(apkFile: File, isSplitHint: Boolean = false): ApkAnalysisReport {
    require(apkFile.exists()) { "APK file not found: ${apkFile.absolutePath}" }
    val pm = context.packageManager
    val flags = PackageManager.GET_PERMISSIONS or
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES
      else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES

    val archiveInfo: PackageInfo? = runCatching {
      pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
    }.getOrNull()

    var axmlMeta = AxmlMetadata()
    val archSet = linkedSetOf<String>()
    val iconEntries = mutableListOf<String>()
    var resourceCount = 0
    var hasAdaptiveIconXml = false
    var hasV1MetaInf = false

    val dexBillingArtifacts = linkedSetOf<String>()
    val dexLicenseArtifacts = linkedSetOf<String>()
    val productTypeHints = linkedSetOf<String>()
    var billingVersionHint: String? = null
    var hasSubsHint = false

    ZipFile(apkFile).use { zip ->
      val entries = zip.entries()
      while (entries.hasMoreElements()) {
        val entry = entries.nextElement()
        val name = entry.name
        when {
          name == "AndroidManifest.xml" -> {
            val bytes = zip.getInputStream(entry).readBytes()
            axmlMeta = AxmlBinaryTool.parseMetadata(bytes)
          }
          name.startsWith("lib/") -> {
            val segs = name.split('/')
            if (segs.size >= 2 && segs[1].isNotBlank()) archSet.add(segs[1])
          }
          name.startsWith("res/") -> {
            resourceCount++
            if (name.contains("ic_launcher") || name.contains("app_icon")) {
              iconEntries.add(name)
            }
            if (name.startsWith("res/mipmap-anydpi") && name.endsWith(".xml")) {
              hasAdaptiveIconXml = true
            }
          }
          name.startsWith("META-INF/") &&
            (name.endsWith(".RSA") || name.endsWith(".DSA") || name.endsWith(".EC")) -> {
            hasV1MetaInf = true
          }
          name.startsWith("classes") && name.endsWith(".dex") -> {
            val dexBytes = zip.getInputStream(entry).readBytes()
            scanDexForBillingAndLicense(
              dexBytes = dexBytes,
              billingOut = dexBillingArtifacts,
              licenseOut = dexLicenseArtifacts,
              productTypesOut = productTypeHints,
              onVersionHint = { if (billingVersionHint == null) billingVersionHint = it },
              onSubs = { hasSubsHint = true }
            )
          }
        }
      }
    }

    val hasV2Block = detectApkV2SigBlock(apkFile)
    val certInfo = extractSignatureInfo(archiveInfo, hasV1MetaInf, hasV2Block)

    val resolvedPkg = archiveInfo?.packageName ?: axmlMeta.packageName ?: "unknown.package"
    val resolvedLabel = archiveInfo?.applicationInfo?.let {
      it.sourceDir = apkFile.absolutePath
      it.publicSourceDir = apkFile.absolutePath
      runCatching { it.loadLabel(pm).toString() }.getOrNull()
    }?.takeIf { it.isNotBlank() && it != resolvedPkg } ?: axmlMeta.applicationLabel ?: resolvedPkg

    val resolvedVerName = archiveInfo?.versionName ?: axmlMeta.versionName ?: "1.0"
    val resolvedVerCode = if (archiveInfo != null) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) archiveInfo.longVersionCode
      else @Suppress("DEPRECATION") archiveInfo.versionCode.toLong()
    } else (axmlMeta.versionCode ?: 1L)

    val permissions = (archiveInfo?.requestedPermissions?.toList().orEmpty() + axmlMeta.permissions).distinct()
    val hasBillingPerm = permissions.any { it.contains("BILLING", ignoreCase = true) }
    val hasCheckLicensePerm = permissions.any { it.contains("CHECK_LICENSE", ignoreCase = true) }

    if (hasBillingPerm) dexBillingArtifacts.add("Permission: com.android.vending.BILLING")
    if (hasCheckLicensePerm) dexLicenseArtifacts.add("Permission: com.android.vending.CHECK_LICENSE")

    val hasPlayBilling = dexBillingArtifacts.isNotEmpty()
    val hasLicenseCheck = dexLicenseArtifacts.isNotEmpty()

    val billingReport = buildBillingAnalysisReport(
      hasPlayBilling = hasPlayBilling,
      billingArtifacts = dexBillingArtifacts.toList(),
      versionHint = billingVersionHint,
      hasLicense = hasLicenseCheck,
      licenseArtifacts = dexLicenseArtifacts.toList(),
      productTypes = productTypeHints.toList(),
      hasSubs = hasSubsHint
    )

    val compatibility = when {
      isSplitHint -> CompatibilityLevel.PARTIAL_SPLIT_APK
      hasLicenseCheck -> CompatibilityLevel.PROTECTED_SIGNATURE
      resolvedPkg == "android" || resolvedPkg.startsWith("com.android.system") ->
        CompatibilityLevel.INCOMPATIBLE
      else -> CompatibilityLevel.COMPATIBLE
    }

    val compatNote = when (compatibility) {
      CompatibilityLevel.COMPATIBLE ->
        "Standalone APK ready for authorized branding, icon/label customization, and test builds."
      CompatibilityLevel.PARTIAL_SPLIT_APK ->
        "App uses Split APKs (App Bundle). Base APK metadata can be inspected, while full resource patching requires a unified APK."
      CompatibilityLevel.PROTECTED_SIGNATURE ->
        "License or signature verification artifacts detected. Only non-invasive inspection and developer test-lab simulation are permitted."
      CompatibilityLevel.INCOMPATIBLE ->
        "Protected OS package cannot be modified."
    }

    return ApkAnalysisReport(
      id = UUID.randomUUID().toString(),
      packageName = resolvedPkg,
      appName = resolvedLabel,
      versionName = resolvedVerName,
      versionCode = resolvedVerCode,
      sourcePath = apkFile.absolutePath,
      fileSizeBytes = apkFile.length(),
      minSdk = axmlMeta.minSdk,
      targetSdk = archiveInfo?.applicationInfo?.targetSdkVersion ?: axmlMeta.targetSdk,
      architectures = if (archSet.isEmpty()) listOf("noarch (pure DEX)") else archSet.toList(),
      permissions = permissions,
      resourceCount = resourceCount,
      iconEntries = iconEntries.take(25),
      hasAdaptiveIcon = hasAdaptiveIconXml,
      isSplitApk = isSplitHint,
      signatureInfo = certInfo,
      billingReport = billingReport,
      modificationCompatibility = compatibility,
      compatibilityNotes = compatNote
    )
  }

  private fun scanDexForBillingAndLicense(
    dexBytes: ByteArray,
    billingOut: MutableSet<String>,
    licenseOut: MutableSet<String>,
    productTypesOut: MutableSet<String>,
    onVersionHint: (String) -> Unit,
    onSubs: () -> Unit
  ) {
    // Fast ASCII byte-sequence search inside DEX string/type tables (reports only genuine byte matches)
    val text = String(dexBytes, Charsets.ISO_8859_1)

    val billingMarkers = listOf(
      "com/android/billingclient/api/BillingClient" to "Play BillingClient API",
      "com/android/billingclient/api/BillingFlowParams" to "BillingFlowParams",
      "com/android/billingclient/api/QueryProductDetailsParams" to "Billing v5+ QueryProductDetailsParams",
      "com/android/billingclient/api/SkuDetailsParams" to "Legacy Billing SkuDetailsParams (v3/v4)",
      "com/android/billingclient/api/AcknowledgePurchaseParams" to "AcknowledgePurchaseParams",
      "com/android/billingclient/api/ConsumeParams" to "ConsumeParams",
      "com/android/vending/billing/IInAppBillingService" to "AIDL IInAppBillingService"
    )

    billingMarkers.forEach { (needle, label) ->
      if (text.contains(needle)) {
        billingOut.add(label)
        if (needle.contains("QueryProductDetailsParams")) onVersionHint("Play Billing Library 5.x - 7.x")
        else if (needle.contains("SkuDetailsParams")) onVersionHint("Play Billing Library 3.x - 4.x")
      }
    }

    if (billingOut.isNotEmpty()) {
      if (text.contains("\"inapp\"") || text.contains("ProductType.INAPP") || text.contains("INAPP")) {
        productTypesOut.add("INAPP (One-time / Consumable)")
      }
      if (text.contains("\"subs\"") || text.contains("ProductType.SUBS") || text.contains("Subscription")) {
        productTypesOut.add("SUBS (Auto-renewing Subscription)")
        onSubs()
      }
    }

    val licenseMarkers = listOf(
      "com/google/android/vending/licensing/LicenseChecker" to "LVL LicenseChecker",
      "com/google/android/vending/licensing/ServerManagedPolicy" to "LVL ServerManagedPolicy",
      "com/google/android/vending/licensing/StrictPolicy" to "LVL StrictPolicy",
      "com/google/android/play/core/integrity" to "Play Integrity API"
    )
    licenseMarkers.forEach { (needle, label) ->
      if (text.contains(needle)) licenseOut.add(label)
    }
  }

  private fun detectApkV2SigBlock(apkFile: File): Boolean {
    if (apkFile.length() < 64) return false
    val tailSize = minOf(apkFile.length(), 128 * 1024L).toInt()
    val tail = ByteArray(tailSize)
    apkFile.inputStream().use { input ->
      val skip = apkFile.length() - tailSize
      if (skip > 0) input.skip(skip)
      input.read(tail)
    }
    return String(tail, Charsets.ISO_8859_1).contains("APK Sig Block 42")
  }

  private fun extractSignatureInfo(
    archiveInfo: PackageInfo?,
    hasV1: Boolean,
    hasV2Block: Boolean
  ): SignatureInfo {
    val certBytes: ByteArray? = runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        archiveInfo?.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
      } else {
        @Suppress("DEPRECATION")
        archiveInfo?.signatures?.firstOrNull()?.toByteArray()
      }
    }.getOrNull()

    if (certBytes == null) {
      return SignatureInfo(
        sha256 = "Unavailable (parse via v2/v3 or inspect on device)",
        sha1 = "N/A",
        md5 = "N/A",
        subject = "Unknown",
        issuer = "Unknown",
        hasV1Signature = hasV1,
        hasV2OrV3Signature = hasV2Block,
        isDebugSigned = false
      )
    }

    val sha256 = hashHex(certBytes, "SHA-256")
    val sha1 = hashHex(certBytes, "SHA-1")
    val md5 = hashHex(certBytes, "MD5")

    val x509 = runCatching {
      java.security.cert.CertificateFactory.getInstance("X.509")
        .generateCertificate(certBytes.inputStream()) as? java.security.cert.X509Certificate
    }.getOrNull()

    val subject = x509?.subjectX500Principal?.name ?: "X.509 Certificate"
    val issuer = x509?.issuerX500Principal?.name ?: subject
    val isDebug = subject.contains("Android Debug", ignoreCase = true)

    return SignatureInfo(
      sha256 = sha256,
      sha1 = sha1,
      md5 = md5,
      subject = subject,
      issuer = issuer,
      hasV1Signature = hasV1,
      hasV2OrV3Signature = hasV2Block,
      isDebugSigned = isDebug
    )
  }

  private fun hashHex(bytes: ByteArray, alg: String): String =
    MessageDigest.getInstance(alg).digest(bytes).joinToString(":") { "%02X".format(it) }

  private fun buildBillingAnalysisReport(
    hasPlayBilling: Boolean,
    billingArtifacts: List<String>,
    versionHint: String?,
    hasLicense: Boolean,
    licenseArtifacts: List<String>,
    productTypes: List<String>,
    hasSubs: Boolean
  ): BillingAnalysisReport {
    val flowSummary = if (hasPlayBilling) {
      "1) App connects via BillingClient.startConnection() -> 2) Queries ProductDetails (INAPP/SUBS) -> 3) Launches BillingFlowParams -> 4) Receives PurchasesUpdatedListener -> 5) Verifies purchaseToken on developer backend via Google Play Developer API -> 6) Calls acknowledgePurchase() / consumeAsync() within 3 days."
    } else {
      "No Google Play BillingClient or AIDL IInAppBillingService classes were detected in this APK's DEX bytecode or manifest."
    }

    val diagnostics = listOf(
      LicenseErrorDiagnostic(
        code = "BILLING_RESPONSE_RESULT_DEVELOPER_ERROR (5)",
        title = "Developer / Signature Configuration Error",
        cause = "Package name, signing certificate SHA-1/SHA-256, or Play Console track does not match uploaded bundle.",
        resolution = "Sign test build with matching Play upload/test key and upload at least one closed/internal test release."
      ),
      LicenseErrorDiagnostic(
        code = "ERROR_NOT_MARKET_MANAGED (3)",
        title = "LVL Not Managed by Play Store",
        cause = "App package is not published on Play Console or tester account is not added to License Testers.",
        resolution = "Add tester Gmail under Play Console -> Setup -> License testing and use matching versionCode."
      ),
      LicenseErrorDiagnostic(
        code = "ITEM_UNAVAILABLE (4)",
        title = "Product ID Not Active",
        cause = "Requested SKU/productId is inactive, misconfigured, or user country is excluded.",
        resolution = "Verify product status is Active in Play Console Monetization and tester account has accepted opt-in link."
      ),
      LicenseErrorDiagnostic(
        code = "PENDING_PURCHASE / UNACKNOWLEDGED",
        title = "Client-Server Entitlement Drift",
        cause = "Client receives PURCHASED locally before backend verifies purchaseToken or before acknowledgePurchase() completes.",
        resolution = "Keep server-side Play Developer API purchases.products/subscriptions.get as source of truth and auto-refund test orders after 3 days if unacknowledged."
      )
    )

    val mismatchNotes = if (hasPlayBilling) {
      "Client-side Purchase.PurchaseState == PURCHASED reflects local Play Store cache; authoritative entitlement requires backend verification of purchaseToken + orderId + expiryTimeMillis against Google Play Developer API."
    } else {
      "No client-server billing state detected in this APK."
    }

    val checklist = listOf(
      "Add developer/QA Google accounts to Play Console -> License Testing.",
      "Select 'Slow test card, approves after a few minutes' or 'Test card, always declines' in Play Billing Sheet.",
      "Confirm testing build uses same applicationId & signing fingerprint as Internal Testing track.",
      "Verify backend handles PURCHASED, PENDING, CANCELED, and EXPIRED webhook RTDN notifications."
    )

    return BillingAnalysisReport(
      hasPlayBilling = hasPlayBilling,
      billingArtifactsFound = billingArtifacts,
      detectedBillingVersionHint = versionHint,
      hasLicenseVerification = hasLicense,
      licenseArtifactsFound = licenseArtifacts,
      detectedProductTypes = productTypes,
      hasSubscriptionIndicators = hasSubs,
      verificationFlowSummary = flowSummary,
      commonLicenseErrors = diagnostics,
      clientServerMismatchNotes = mismatchNotes,
      testEnvironmentChecklist = checklist
    )
  }
}
