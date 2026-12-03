package com.naba.data.apk

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class SigningResult(
  val v1Signed: Boolean,
  val v2Signed: Boolean,
  val sha256Fingerprint: String,
  val subject: String
)

/**
 * Signs an unsigned APK ZIP map with both:
 * 1) APK Signature Scheme v1 (META-INF/MANIFEST.MF, NABA.SF, NABA.RSA PKCS#7)
 * 2) APK Signature Scheme v2 (APK Sig Block 42 inserted before Central Directory with patched EOCD)
 */
object ApkV1V2Signer {

  private const val APK_SIG_BLOCK_V2_ID = 0x7109871a
  private const val APK_SIG_MAGIC_LO = 0x20676953204b5041L // "APK Sig "
  private const val APK_SIG_MAGIC_HI = 0x3234206b636f6c42L // "Block 42"
  private const val V2_SIG_RSA_PKCS1_SHA256 = 0x0103
  private const val V2_CONTENT_DIGEST_CHUNKED_SHA256 = 0x0103
  private const val CHUNK_SIZE = 1024 * 1024

  fun loadOrCreateSigningIdentity(keystoreDir: File): Pair<PrivateKey, X509Certificate> {
    keystoreDir.mkdirs()
    val ksFile = File(keystoreDir, "naba_signing.p12")
    val pass = "naba-engine-2026".toCharArray()
    val alias = "naba_release"

    if (ksFile.exists()) {
      runCatching {
        val ks = KeyStore.getInstance("PKCS12")
        ksFile.inputStream().use { ks.load(it, pass) }
        val key = ks.getKey(alias, pass) as? PrivateKey
        val cert = ks.getCertificate(alias) as? X509Certificate
        if (key != null && cert != null) return key to cert
      }
    }

    val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
    val kp = kpg.generateKeyPair()
    val cert = Asn1DerBuilder.createSelfSignedX509(
      commonName = "NABA PATCH ENGINE",
      organization = "NABA LABS",
      publicKey = kp.public,
      privateKey = kp.private
    )
    runCatching {
      val ks = KeyStore.getInstance("PKCS12")
      ks.load(null, null)
      ks.setKeyEntry(alias, kp.private, pass, arrayOf(cert))
      ksFile.outputStream().use { ks.store(it, pass) }
    }
    return kp.private to cert
  }

  fun buildAndSignApk(
    entries: Map<String, Pair<ByteArray, Boolean>>, // path -> (bytes, shouldStoreUncompressed)
    outputFile: File,
    privateKey: PrivateKey,
    certificate: X509Certificate
  ): SigningResult {
    outputFile.parentFile?.mkdirs()

    val cleanEntries = entries
      .filterKeys { !it.startsWith("META-INF/", ignoreCase = true) }
      .toSortedMap()

    // 1. Build MANIFEST.MF and NABA.SF
    val manifestSb = StringBuilder()
    manifestSb.append("Manifest-Version: 1.0\r\n")
    manifestSb.append("Created-By: NABA PATCH ENGINE 1.0\r\n\r\n")

    val sfEntriesSb = StringBuilder()
    val md = MessageDigest.getInstance("SHA-256")
    val b64 = Base64.getEncoder()

    cleanEntries.forEach { (name, pair) ->
      val digest = b64.encodeToString(md.digest(pair.first))
      val section = "Name: $name\r\nSHA-256-Digest: $digest\r\n\r\n"
      manifestSb.append(section)
      val sectionHash = b64.encodeToString(md.digest(section.toByteArray(Charsets.UTF_8)))
      sfEntriesSb.append("Name: $name\r\nSHA-256-Digest: $sectionHash\r\n\r\n")
    }

    val manifestBytes = manifestSb.toString().toByteArray(Charsets.UTF_8)
    val manifestDigest = b64.encodeToString(md.digest(manifestBytes))
    val sfContent = buildString {
      append("Signature-Version: 1.0\r\n")
      append("Created-By: NABA PATCH ENGINE 1.0\r\n")
      append("SHA-256-Digest-Manifest: $manifestDigest\r\n\r\n")
      append(sfEntriesSb)
    }
    val sfBytes = sfContent.toByteArray(Charsets.UTF_8)
    val rsaBytes = Asn1DerBuilder.createPkcs7SignedData(sfBytes, certificate, privateKey)

    // 2. Write v1-signed ZIP
    ZipOutputStream(outputFile.outputStream().buffered()).use { zos ->
      zos.setLevel(Deflater.DEFAULT_COMPRESSION)
      cleanEntries.forEach { (name, pair) ->
        writeZipEntry(zos, name, pair.first, storeUncompressed = pair.second)
      }
      writeZipEntry(zos, "META-INF/MANIFEST.MF", manifestBytes, storeUncompressed = false)
      writeZipEntry(zos, "META-INF/NABA.SF", sfBytes, storeUncompressed = false)
      writeZipEntry(zos, "META-INF/NABA.RSA", rsaBytes, storeUncompressed = false)
    }

    // 3. Append APK Signature Scheme v2 block before Central Directory
    val v2Success = runCatching {
      appendApkV2SigningBlock(outputFile, privateKey, certificate)
    }.isSuccess

    val sha256Hex = MessageDigest.getInstance("SHA-256")
      .digest(certificate.encoded)
      .joinToString(":") { "%02X".format(it) }

    return SigningResult(
      v1Signed = true,
      v2Signed = v2Success,
      sha256Fingerprint = sha256Hex,
      subject = certificate.subjectX500Principal.name
    )
  }

  private fun writeZipEntry(
    zos: ZipOutputStream,
    name: String,
    data: ByteArray,
    storeUncompressed: Boolean
  ) {
    val entry = ZipEntry(name)
    if (storeUncompressed) {
      val crc = CRC32().apply { update(data) }
      entry.method = ZipEntry.STORED
      entry.size = data.size.toLong()
      entry.compressedSize = data.size.toLong()
      entry.crc = crc.value
    } else {
      entry.method = ZipEntry.DEFLATED
    }
    zos.putNextEntry(entry)
    zos.write(data)
    zos.closeEntry()
  }

  private fun appendApkV2SigningBlock(
    apkFile: File,
    privateKey: PrivateKey,
    certificate: X509Certificate
  ) {
    val raw = apkFile.readBytes()
    val eocdOffset = findEocdOffset(raw)
    require(eocdOffset >= 0) { "Invalid ZIP EOCD" }

    val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
    val cdSize = buf.getInt(eocdOffset + 12).toLong() and 0xFFFFFFFFL
    val cdOffset = buf.getInt(eocdOffset + 16).toLong() and 0xFFFFFFFFL

    val entriesSection = raw.copyOfRange(0, cdOffset.toInt())
    val cdSection = raw.copyOfRange(cdOffset.toInt(), (cdOffset + cdSize).toInt())
    val eocdSection = raw.copyOfRange(eocdOffset, raw.size)

    // For APK v2 digest, EOCD's centralDirOffset stays temporarily at cdOffset during hashing?
    // Per APK v2 spec, Section 4 (EOCD) is hashed with its centralDirOffset equal to cdOffset (before inserting SigBlock)
    val contentDigest = computeV2ChunkedSha256(entriesSection, cdSection, eocdSection)

    val signedData = buildLengthPrefixedBytes {
      // digests: sequence of (sigAlgId, digestBytes)
      writeLengthPrefixed {
        writeInt(V2_CONTENT_DIGEST_CHUNKED_SHA256)
        writeLengthPrefixedBytes(contentDigest)
      }
      // certificates: sequence of X.509 DER
      writeLengthPrefixed {
        writeLengthPrefixedBytes(certificate.encoded)
      }
      // additional attributes: empty
      writeInt(0)
    }

    val sigBytes = Signature.getInstance("SHA256withRSA").apply {
      initSign(privateKey)
      update(signedData)
    }.sign()

    val signerBytes = buildLengthPrefixedBytes {
      writeLengthPrefixedBytes(signedData)
      // signatures: sequence of (sigAlgId, signatureBytes)
      writeLengthPrefixed {
        writeInt(V2_SIG_RSA_PKCS1_SHA256)
        writeLengthPrefixedBytes(sigBytes)
      }
      writeLengthPrefixedBytes(certificate.publicKey.encoded)
    }

    val v2SchemeValue = buildLengthPrefixedBytes {
      writeLengthPrefixedBytes(signerBytes)
    }

    // ID-value pair: uint64 pairSize + uint32 id + value
    val pairPayloadSize = 4 + v2SchemeValue.size
    val pairOut = ByteArrayOutputStream()
    ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).apply {
      putLong(pairPayloadSize.toLong())
      putInt(APK_SIG_BLOCK_V2_ID)
    }.also { pairOut.write(it.array()) }
    pairOut.write(v2SchemeValue)
    val pairBytes = pairOut.toByteArray()

    // APK Signing Block: uint64 size1 + pairs + uint64 size2 + 16-byte magic
    // Total size of block = 8 + pairs.size + 8 + 16; size1 == size2 == pairs.size + 8 + 16
    val innerBlockSize = pairBytes.size.toLong() + 24L
    val sigBlockOut = ByteArrayOutputStream()
    ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(innerBlockSize).also {
      sigBlockOut.write(it.array())
    }
    sigBlockOut.write(pairBytes)
    ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
      putLong(innerBlockSize)
      putLong(APK_SIG_MAGIC_LO)
      putLong(APK_SIG_MAGIC_HI)
    }.also { sigBlockOut.write(it.array()) }

    val sigBlock = sigBlockOut.toByteArray()
    val newCdOffset = cdOffset + sigBlock.size
    val patchedEocd = eocdSection.copyOf()
    ByteBuffer.wrap(patchedEocd).order(ByteOrder.LITTLE_ENDIAN).putInt(16, newCdOffset.toInt())

    RandomAccessFile(apkFile, "rw").use { raf ->
      raf.setLength(0L)
      raf.write(entriesSection)
      raf.write(sigBlock)
      raf.write(cdSection)
      raf.write(patchedEocd)
    }
  }

  private fun computeV2ChunkedSha256(
    sec1: ByteArray,
    sec3: ByteArray,
    sec4: ByteArray
  ): ByteArray {
    val chunkDigests = mutableListOf<ByteArray>()
    fun digestSection(sec: ByteArray) {
      var off = 0
      if (sec.isEmpty()) {
        chunkDigests.add(hashChunk(ByteArray(0)))
        return
      }
      while (off < sec.size) {
        val len = minOf(CHUNK_SIZE, sec.size - off)
        chunkDigests.add(hashChunk(sec.copyOfRange(off, off + len)))
        off += len
      }
    }
    digestSection(sec1)
    digestSection(sec3)
    digestSection(sec4)

    val topLevel = MessageDigest.getInstance("SHA-256")
    val header = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN)
    header.put(0x5A.toByte())
    header.putInt(chunkDigests.size)
    topLevel.update(header.array())
    chunkDigests.forEach { topLevel.update(it) }
    return topLevel.digest()
  }

  private fun hashChunk(chunk: ByteArray): ByteArray {
    val md = MessageDigest.getInstance("SHA-256")
    val prefix = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN)
    prefix.put(0xA5.toByte())
    prefix.putInt(chunk.size)
    md.update(prefix.array())
    md.update(chunk)
    return md.digest()
  }

  private fun findEocdOffset(raw: ByteArray): Int {
    val minOff = maxOf(0, raw.size - 65557)
    for (i in raw.size - 22 downTo minOff) {
      if (raw[i] == 0x50.toByte() && raw[i + 1] == 0x4B.toByte() &&
        raw[i + 2] == 0x05.toByte() && raw[i + 3] == 0x06.toByte()
      ) {
        return i
      }
    }
    return -1
  }

  private class LengthPrefixedStream {
    private val baos = ByteArrayOutputStream()
    fun writeInt(v: Int) {
      baos.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
    }
    fun writeLengthPrefixedBytes(bytes: ByteArray) {
      writeInt(bytes.size)
      baos.write(bytes)
    }
    fun writeLengthPrefixed(block: LengthPrefixedStream.() -> Unit) {
      val child = LengthPrefixedStream().apply(block).toByteArray()
      writeLengthPrefixedBytes(child)
    }
    fun toByteArray(): ByteArray = baos.toByteArray()
  }

  private fun buildLengthPrefixedBytes(block: LengthPrefixedStream.() -> Unit): ByteArray =
    LengthPrefixedStream().apply(block).toByteArray()
}
