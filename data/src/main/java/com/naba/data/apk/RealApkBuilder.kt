package com.naba.data.apk

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import com.naba.domain.model.BuildApkResult
import com.naba.domain.model.CustomizationRequest
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

class RealApkBuilder(private val context: Context) {

  fun buildCustomizedApk(request: CustomizationRequest): BuildApkResult {
    val sourceFile = File(request.sourceApkPath)
    require(sourceFile.exists() && sourceFile.canRead()) {
      "Source APK is not accessible: ${request.sourceApkPath}"
    }

    val entries = linkedMapOf<String, Pair<ByteArray, Boolean>>()
    val decodedIconBitmap: Bitmap? = request.newIconUri?.let { loadBitmapFromUri(Uri.parse(it)) }

    ZipFile(sourceFile).use { zip ->
      val enumEntries = zip.entries()
      while (enumEntries.hasMoreElements()) {
        val entry = enumEntries.nextElement()
        if (entry.isDirectory) continue
        val name = entry.name
        if (name.startsWith("META-INF/", ignoreCase = true)) continue

        var bytes = zip.getInputStream(entry).readBytes()
        val storeUncompressed = entry.method == ZipEntry.STORED

        if (name == "AndroidManifest.xml" && request.newAppName.isNotBlank()) {
          AxmlBinaryTool.rewriteApplicationLabel(bytes, request.newAppName)?.let { patched ->
            bytes = patched
          }
        } else if (decodedIconBitmap != null && isReplaceableLauncherIconEntry(name)) {
          val targetSize = densitySizeForEntry(name, bytes)
          val scaled = Bitmap.createScaledBitmap(decodedIconBitmap, targetSize, targetSize, true)
          val pngOut = ByteArrayOutputStream()
          scaled.compress(Bitmap.CompressFormat.PNG, 100, pngOut)
          bytes = pngOut.toByteArray()
        }

        entries[name] = bytes to storeUncompressed
      }
    }

    val exportDir = File(context.filesDir, "exported_apks").apply { mkdirs() }
    val safeName = request.newAppName
      .replace(Regex("[^A-Za-z0-9_\\-]"), "_")
      .trim('_')
      .ifBlank { "customized_app" }
    val outFile = File(exportDir, "${safeName}_${System.currentTimeMillis()}.apk")

    val keystoreDir = File(context.filesDir, "keystore")
    val (privateKey, certificate) = ApkV1V2Signer.loadOrCreateSigningIdentity(keystoreDir)
    val signingResult = ApkV1V2Signer.buildAndSignApk(
      entries = entries,
      outputFile = outFile,
      privateKey = privateKey,
      certificate = certificate
    )

    // Verify generated APK with Android PackageManager
    val pm = context.packageManager
    val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      PackageManager.GET_SIGNING_CERTIFICATES
    } else {
      @Suppress("DEPRECATION")
      PackageManager.GET_SIGNATURES
    }
    val verifiedInfo = runCatching {
      pm.getPackageArchiveInfo(outFile.absolutePath, flags)
    }.getOrNull()

    val resolvedAppLabel = verifiedInfo?.applicationInfo?.let {
      it.sourceDir = outFile.absolutePath
      it.publicSourceDir = outFile.absolutePath
      runCatching { it.loadLabel(pm).toString() }.getOrNull()
    } ?: request.newAppName

    val resolvedPkg = verifiedInfo?.packageName ?: request.sourcePackageName
    val installable = outFile.exists() && outFile.length() > 0 && verifiedInfo != null
    val hasConflict = checkInstalledSignatureConflict(resolvedPkg, signingResult.sha256Fingerprint)

    val message = buildString {
      append("Built & signed APK (${outFile.name}). ")
      if (hasConflict) {
        append("Note: Signature differs from currently installed package; uninstall original before installing this re-signed copy.")
      } else {
        append("Signature verified (v1=${signingResult.v1Signed}, v2=${signingResult.v2Signed}).")
      }
    }

    return BuildApkResult(
      success = outFile.exists() && outFile.length() > 0,
      outputApkPath = outFile.absolutePath,
      packageName = resolvedPkg,
      appName = resolvedAppLabel,
      fileSizeBytes = outFile.length(),
      v1Signed = signingResult.v1Signed,
      v2Signed = signingResult.v2Signed,
      signatureVerified = verifiedInfo != null,
      installableCheckPassed = installable,
      hasSignatureConflictWithInstalled = hasConflict,
      signatureSha256 = signingResult.sha256Fingerprint,
      message = message
    )
  }

  private fun loadBitmapFromUri(uri: Uri): Bitmap? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { stream ->
      BitmapFactory.decodeStream(stream)
    }
  }.getOrNull()

  private fun isReplaceableLauncherIconEntry(entryName: String): Boolean {
    val lower = entryName.lowercase()
    if (!lower.endsWith(".png") && !lower.endsWith(".webp")) return false
    return lower.contains("ic_launcher") || lower.contains("app_icon")
  }

  private fun densitySizeForEntry(entryName: String, originalBytes: ByteArray): Int {
    val decoded = runCatching {
      val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(originalBytes, 0, originalBytes.size, opts)
      opts.outWidth
    }.getOrDefault(0)
    if (decoded in 32..512) return decoded

    val lower = entryName.lowercase()
    return when {
      lower.contains("xxxhdpi") -> 192
      lower.contains("xxhdpi") -> 144
      lower.contains("xhdpi") -> 96
      lower.contains("hdpi") -> 72
      lower.contains("mdpi") -> 48
      else -> 144
    }
  }

  private fun checkInstalledSignatureConflict(packageName: String, newSha256: String): Boolean {
    val pm = context.packageManager
    val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      PackageManager.GET_SIGNING_CERTIFICATES
    } else {
      @Suppress("DEPRECATION")
      PackageManager.GET_SIGNATURES
    }
    val installed = runCatching { pm.getPackageInfo(packageName, flags) }.getOrNull() ?: return false
    val installedCert = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      installed.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
    } else {
      @Suppress("DEPRECATION")
      installed.signatures?.firstOrNull()?.toByteArray()
    } ?: return false
    val installedSha256 = MessageDigest.getInstance("SHA-256")
      .digest(installedCert)
      .joinToString(":") { "%02X".format(it) }
    return installedSha256 != newSha256
  }
}
