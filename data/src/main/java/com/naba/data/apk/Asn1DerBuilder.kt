package com.naba.data.apk

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure-Kotlin ASN.1 DER builder for valid X.509 v3 certificates and PKCS#7 SignedData blocks
 * (no internal sun.security.* APIs, compatible with Android API 24+ and JVM Robolectric).
 */
object Asn1DerBuilder {

  private val OID_RSA_ENCRYPTION = intArrayOf(1, 2, 840, 113549, 1, 1, 1)
  private val OID_SHA256_WITH_RSA = intArrayOf(1, 2, 840, 113549, 1, 1, 11)
  private val OID_SHA256 = intArrayOf(2, 16, 840, 1, 101, 3, 4, 2, 1)
  private val OID_PKCS7_DATA = intArrayOf(1, 2, 840, 113549, 1, 7, 1)
  private val OID_PKCS7_SIGNED_DATA = intArrayOf(1, 2, 840, 113549, 1, 7, 2)
  private val OID_CN = intArrayOf(2, 5, 4, 3)
  private val OID_O = intArrayOf(2, 5, 4, 10)

  fun createSelfSignedX509(
    commonName: String,
    organization: String,
    publicKey: PublicKey,
    privateKey: PrivateKey,
    serialNumber: BigInteger = BigInteger.valueOf(System.currentTimeMillis())
  ): X509Certificate {
    val nameDer = encodeName(commonName, organization)
    val now = Date()
    val later = Date(now.time + 3650L * 24L * 3600L * 1000L)

    val tbs = sequence(
      contextTag(0, integer(BigInteger.valueOf(2))), // v3
      integer(serialNumber),
      sha256WithRsaAlgId(),
      nameDer,
      sequence(utcTime(now), utcTime(later)),
      nameDer,
      publicKey.encoded
    )

    val sig = Signature.getInstance("SHA256withRSA").apply {
      initSign(privateKey)
      update(tbs)
    }.sign()

    val certDer = sequence(
      tbs,
      sha256WithRsaAlgId(),
      bitString(sig)
    )

    return CertificateFactory.getInstance("X.509")
      .generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
  }

  fun createPkcs7SignedData(
    sfBytes: ByteArray,
    cert: X509Certificate,
    privateKey: PrivateKey
  ): ByteArray {
    val signatureBytes = Signature.getInstance("SHA256withRSA").apply {
      initSign(privateKey)
      update(sfBytes)
    }.sign()

    val issuerDer = cert.issuerX500Principal.encoded
    val serialDer = integer(cert.serialNumber)

    val signerInfo = sequence(
      integer(BigInteger.ONE), // version 1
      sequence(issuerDer, serialDer), // IssuerAndSerialNumber
      sha256AlgId(), // digestAlgorithm
      rsaAlgId(), // digestEncryptionAlgorithm
      octetString(signatureBytes) // encryptedDigest
    )

    val signedData = sequence(
      integer(BigInteger.ONE), // version 1
      set(sha256AlgId()), // digestAlgorithms
      sequence(oid(OID_PKCS7_DATA)), // encapContentInfo (detached)
      contextTag(0, cert.encoded), // certificates [0] IMPLICIT
      set(signerInfo) // signerInfos
    )

    return sequence(
      oid(OID_PKCS7_SIGNED_DATA),
      contextTag(0, signedData)
    )
  }

  private fun encodeName(cn: String, org: String): ByteArray {
    val rdnOrg = set(sequence(oid(OID_O), utf8String(org)))
    val rdnCn = set(sequence(oid(OID_CN), utf8String(cn)))
    return sequence(rdnOrg, rdnCn)
  }

  private fun sha256WithRsaAlgId(): ByteArray = sequence(oid(OID_SHA256_WITH_RSA), nullDer())
  private fun rsaAlgId(): ByteArray = sequence(oid(OID_RSA_ENCRYPTION), nullDer())
  private fun sha256AlgId(): ByteArray = sequence(oid(OID_SHA256), nullDer())

  private fun tlv(tag: Int, content: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(tag)
    val len = content.size
    if (len < 128) {
      out.write(len)
    } else {
      val lenBytes = mutableListOf<Int>()
      var rem = len
      while (rem > 0) {
        lenBytes.add(0, rem and 0xFF)
        rem = rem ushr 8
      }
      out.write(0x80 or lenBytes.size)
      lenBytes.forEach { out.write(it) }
    }
    out.write(content)
    return out.toByteArray()
  }

  private fun sequence(vararg parts: ByteArray): ByteArray {
    val buf = ByteArrayOutputStream()
    parts.forEach { buf.write(it) }
    return tlv(0x30, buf.toByteArray())
  }

  private fun set(vararg parts: ByteArray): ByteArray {
    val buf = ByteArrayOutputStream()
    parts.forEach { buf.write(it) }
    return tlv(0x31, buf.toByteArray())
  }

  private fun contextTag(tagNumber: Int, content: ByteArray): ByteArray =
    tlv(0xA0 or (tagNumber and 0x1F), content)

  private fun integer(value: BigInteger): ByteArray = tlv(0x02, value.toByteArray())

  private fun bitString(bytes: ByteArray): ByteArray {
    val padded = ByteArray(bytes.size + 1)
    System.arraycopy(bytes, 0, padded, 1, bytes.size)
    return tlv(0x03, padded)
  }

  private fun octetString(bytes: ByteArray): ByteArray = tlv(0x04, bytes)
  private fun nullDer(): ByteArray = byteArrayOf(0x05, 0x00)
  private fun utf8String(s: String): ByteArray = tlv(0x0C, s.toByteArray(Charsets.UTF_8))

  private fun utcTime(date: Date): ByteArray {
    val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
      timeZone = TimeZone.getTimeZone("UTC")
    }
    return tlv(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
  }

  private fun oid(parts: IntArray): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(parts[0] * 40 + parts[1])
    for (i in 2 until parts.size) {
      var v = parts[i]
      val stack = mutableListOf<Int>()
      stack.add(v and 0x7F)
      v = v ushr 7
      while (v > 0) {
        stack.add((v and 0x7F) or 0x80)
        v = v ushr 7
      }
      for (j in stack.size - 1 downTo 0) out.write(stack[j])
    }
    return tlv(0x06, out.toByteArray())
  }
}
