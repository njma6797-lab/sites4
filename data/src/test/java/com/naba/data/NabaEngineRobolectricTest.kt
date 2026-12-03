package com.naba.data

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.naba.data.apk.ApkV1V2Signer
import com.naba.data.apk.AxmlBinaryTool
import com.naba.data.apk.RealApkAnalyzer
import com.naba.data.apk.RealApkBuilder
import com.naba.data.di.NabaContainer
import com.naba.data.remote.OptionalFirebaseService
import com.naba.domain.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NabaEngineRobolectricTest {

  private fun createMinimalValidAxml(pkg: String, label: String): ByteArray {
    // Minimal valid Android Binary XML (ResXMLTree) containing StringPool, ResourceIds, <manifest>, <application android:label="...">
    val strings = listOf(
      "android",
      "http://schemas.android.com/apk/res/android",
      "package",
      "label",
      "manifest",
      "application",
      pkg,
      label
    )

    val spOut = ByteArrayOutputStream()
    val strData = ByteArrayOutputStream()
    val offsets = IntArray(strings.size)
    strings.forEachIndexed { idx, s ->
      offsets[idx] = strData.size()
      val bytes = s.toByteArray(Charsets.UTF_8)
      strData.write(s.length)
      strData.write(bytes.size)
      strData.write(bytes)
      strData.write(0)
    }
    while (strData.size() % 4 != 0) strData.write(0)

    val spHeaderSize = 28
    val stringsStart = spHeaderSize + strings.size * 4
    val spChunkSize = stringsStart + strData.size()
    spOut.write(ByteBuffer.allocate(spHeaderSize).order(ByteOrder.LITTLE_ENDIAN).apply {
      putShort(0x0001)
      putShort(spHeaderSize.toShort())
      putInt(spChunkSize)
      putInt(strings.size)
      putInt(0)
      putInt(0x0100) // UTF-8
      putInt(stringsStart)
      putInt(0)
    }.array())
    offsets.forEach {
      spOut.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(it).array())
    }
    spOut.write(strData.toByteArray())

    // Resource ID map (4 entries for indices 0..3; index 3 = android:label = 0x01010001)
    val resChunk = ByteBuffer.allocate(8 + 4 * 4).order(ByteOrder.LITTLE_ENDIAN).apply {
      putShort(0x0180)
      putShort(8)
      putInt(24)
      putInt(0)
      putInt(0)
      putInt(0)
      putInt(0x01010001)
    }.array()

    // <manifest package="..."> StartElement (16 byte node + 20 byte ext + 20 byte attr = 56 bytes)
    val manifestStart = ByteBuffer.allocate(56).order(ByteOrder.LITTLE_ENDIAN).apply {
      putShort(0x0102); putShort(16); putInt(56); putInt(1); putInt(-1)
      putInt(-1); putInt(4) // ns=-1, name="manifest"
      putShort(20); putShort(20); putShort(1); putShort(0); putShort(0); putShort(0)
      // attr: package
      putInt(-1); putInt(2); putInt(6); putShort(8); put(0); put(0x03); putInt(6)
    }.array()

    // <application android:label="..."> StartElement
    val appStart = ByteBuffer.allocate(56).order(ByteOrder.LITTLE_ENDIAN).apply {
      putShort(0x0102); putShort(16); putInt(56); putInt(2); putInt(-1)
      putInt(-1); putInt(5) // name="application"
      putShort(20); putShort(20); putShort(1); putShort(0); putShort(0); putShort(0)
      // attr: android:label
      putInt(1); putInt(3); putInt(7); putShort(8); put(0); put(0x03); putInt(7)
    }.array()

    val appEnd = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
      putShort(0x0103); putShort(16); putInt(24); putInt(2); putInt(-1); putInt(-1); putInt(5)
    }.array()

    val manifestEnd = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
      putShort(0x0103); putShort(16); putInt(24); putInt(3); putInt(-1); putInt(-1); putInt(4)
    }.array()

    val body = ByteArrayOutputStream().apply {
      write(spOut.toByteArray())
      write(resChunk)
      write(manifestStart)
      write(appStart)
      write(appEnd)
      write(manifestEnd)
    }.toByteArray()

    val header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).apply {
      putShort(0x0003)
      putShort(8)
      putInt(8 + body.size)
    }.array()

    return header + body
  }

  private fun createSampleSignedApk(context: Context, name: String, pkg: String, label: String): File {
    val dir = File(context.cacheDir, "test_apks").apply { mkdirs() }
    val outFile = File(dir, name)
    val axml = createMinimalValidAxml(pkg, label)
    val fakeDex = "dex\n035\u0000com/android/billingclient/api/BillingClient\u0000QueryProductDetailsParams\u0000INAPP\u0000SUBS\u0000".toByteArray(Charsets.ISO_8859_1)
    val iconPng = ByteArrayOutputStream().also {
      Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    val (priv, cert) = ApkV1V2Signer.loadOrCreateSigningIdentity(File(context.cacheDir, "test_ks"))
    ApkV1V2Signer.buildAndSignApk(
      entries = mapOf(
        "AndroidManifest.xml" to (axml to false),
        "classes.dex" to (fakeDex to false),
        "res/mipmap-xxhdpi-v4/ic_launcher.png" to (iconPng to true),
        "lib/arm64-v8a/libsample.so" to (byteArrayOf(1, 2, 3, 4) to true)
      ),
      outputFile = outFile,
      privateKey = priv,
      certificate = cert
    )
    return outFile
  }

  @Test
  fun `apk signing produces valid v1 and v2 signature blocks`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val apk = createSampleSignedApk(context, "signed_test.apk", "com.test.sample", "Original Game")
    assertTrue(apk.exists() && apk.length() > 100)

    ZipFile(apk).use { zip ->
      assertNotNull(zip.getEntry("META-INF/MANIFEST.MF"))
      assertNotNull(zip.getEntry("META-INF/NABA.SF"))
      assertNotNull(zip.getEntry("META-INF/NABA.RSA"))
    }
    assertTrue(String(apk.readBytes(), Charsets.ISO_8859_1).contains("APK Sig Block 42"))
  }

  @Test
  fun `apk analyzer reads package, architectures, icons, and billing artifacts`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val apk = createSampleSignedApk(context, "analyze_test.apk", "com.test.billing", "Billing Sample")
    val analyzer = RealApkAnalyzer(context)
    val report = analyzer.analyzeApkFile(apk)

    assertEquals("com.test.billing", report.packageName)
    assertEquals("Billing Sample", report.appName)
    assertTrue(report.architectures.contains("arm64-v8a"))
    assertTrue(report.iconEntries.any { it.contains("ic_launcher.png") })
    assertTrue(report.signatureInfo.hasV1Signature)
    assertTrue(report.signatureInfo.hasV2OrV3Signature)
    assertTrue(report.billingReport.hasPlayBilling)
    assertFalse(report.billingReport.hasLicenseVerification)
  }

  @Test
  fun `name and icon customization rewrites AXML label and icon entries in exported APK`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val srcApk = createSampleSignedApk(context, "src_custom.apk", "com.test.game", "Original Game")

    // Save custom bitmap to file URI
    val iconFile = File(context.cacheDir, "custom_icon.png")
    iconFile.outputStream().use {
      Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }

    val builder = RealApkBuilder(context)
    val result = builder.buildCustomizedApk(
      CustomizationRequest(
        sourcePackageName = "com.test.game",
        sourceApkPath = srcApk.absolutePath,
        originalAppName = "Original Game",
        newAppName = "NABA GAMING",
        newIconUri = iconFile.toURI().toString(),
        createBackupFirst = false
      )
    )

    assertTrue(result.success)
    assertTrue(result.v1Signed)
    assertTrue(result.v2Signed)
    val outApk = File(result.outputApkPath!!)
    assertTrue(outApk.exists())

    // Verify AXML label inside exported APK actually changed to NABA GAMING
    ZipFile(outApk).use { zip ->
      val axmlBytes = zip.getInputStream(zip.getEntry("AndroidManifest.xml")).readBytes()
      val meta = AxmlBinaryTool.parseMetadata(axmlBytes)
      assertEquals("NABA GAMING", meta.applicationLabel)
    }
  }

  @Test
  fun `patch compatibility, firebase local mode, and store repository work offline`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val firebaseSvc = OptionalFirebaseService(context)
    assertFalse(firebaseSvc.isFirebaseAvailable())
    assertNull(firebaseSvc.getGoogleWebClientId())

    val container = NabaContainer(context)
    container.seedInitialDataIfEmpty()

    val patches = container.patchRepository.observePatches().first()
    assertTrue(patches.isNotEmpty())

    val apk = createSampleSignedApk(context, "compat_test.apk", "com.test.compat", "Compat App")
    val report = RealApkAnalyzer(context).analyzeApkFile(apk)
    val compatList = container.patchRepository.scanCompatiblePatches(report)
    assertTrue(compatList.any { it.level == CompatibilityLevel.COMPATIBLE })

    // Store repository CRUD & download in Local Mode
    val apps = container.storeRepository.observeStoreApps().first()
    assertTrue(apps.isNotEmpty())
    val firstId = apps.first().id
    val dlResult = container.storeRepository.downloadStoreApp(firstId)
    assertTrue(dlResult.isSuccess)
    assertTrue(dlResult.getOrThrow().isDownloaded)
  }
}
